package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.endpoints.VehicleDto;
import io.github.lowvisjacket.lateagain.data.repository.LocationRepository;
import io.github.lowvisjacket.lateagain.logic.util.TransitConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live vehicle positions for the map: a snapshot query, plus Server-Sent Events that push a fresh
 * snapshot to every connected browser every few seconds.
 * <p>
 * Streams are bounded on purpose: at most {@value TransitConstants#STREAM_MAX_SUBSCRIBERS} open at once and
 * {@value TransitConstants#STREAM_MAX_PER_CLIENT} per client, each with a finite timeout. Every push queries the
 * database once per distinct {@code (feed, routeId)} filter and fans the result out to all its subscribers, so the
 * database load is capped by the number of distinct filters, not by the number of connections.
 */
@Slf4j
@Service
public class VehicleService {

    private record Subscriber(SseEmitter emitter, String feed, String routeId, String clientKey) {}

    /** A distinct stream filter; subscribers sharing one get a single query per push. */
    private record Filter(String feed, String routeId) {
        static Filter of(Subscriber s) { return new Filter(s.feed(), s.routeId()); }
    }

    private final LocationRepository locationRepository;
    private final DelayStore delayStore;
    private final List<Subscriber> subscribers = new CopyOnWriteArrayList<>();

    public VehicleService(LocationRepository locationRepository, DelayStore delayStore) {
        this.locationRepository = locationRepository;
        this.delayStore = delayStore;
    }

    /** Latest position of every live vehicle of one agency, optionally only for one route (routeId may be null). */
    public List<VehicleDto> getLive(String feed, String routeId) {
        long since = Instant.now().getEpochSecond() - TransitConstants.LIVE_SECONDS;
        return locationRepository.findLatestPerVehicle(since, feed, routeId).stream()
                .map(v -> VehicleDto.from(v, delayStore.getDelay(v.getTripId())))
                .toList();
    }

    /**
     * Opens a stream: sends the current snapshot at once, then a new one on every push.
     * Refused with 503 if the global cap is reached, or 429 if this client already holds the most it may.
     */
    public SseEmitter subscribe(String feed, String routeId, String clientKey) {
        if (subscribers.size() >= TransitConstants.STREAM_MAX_SUBSCRIBERS) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "too many open streams; try again shortly");
        }
        long mine = subscribers.stream().filter(s -> Objects.equals(s.clientKey(), clientKey)).count();
        if (mine >= TransitConstants.STREAM_MAX_PER_CLIENT) {
            throw new ResponseStatusException(HttpStatus.TOO_MANY_REQUESTS, "too many open streams for this client");
        }

        SseEmitter emitter = new SseEmitter(TransitConstants.STREAM_TIMEOUT.toMillis());
        Subscriber subscriber = new Subscriber(emitter, feed, routeId, clientKey);
        Runnable remove = () -> subscribers.remove(subscriber);
        emitter.onCompletion(remove);
        emitter.onTimeout(remove);
        emitter.onError(e -> remove.run());

        try {
            emitter.send(SseEmitter.event().name("vehicles").data(getLive(feed, routeId)));
        } catch (IOException | RuntimeException e) {
            emitter.completeWithError(e);
            return emitter;
        }
        subscribers.add(subscriber);
        return emitter;
    }

    /**
     * Pushes a fresh snapshot to everyone connected. Does nothing (and queries nothing) if nobody is.
     * Queries the database once per distinct {@code (feed, routeId)} filter, not once per subscriber.
     */
    @Scheduled(fixedDelay = 5_000)
    public void push() {
        if (subscribers.isEmpty()) return;
        Map<Filter, List<VehicleDto>> snapshots = new LinkedHashMap<>();
        for (Subscriber s : subscribers) {
            List<VehicleDto> data;
            try {
                data = snapshots.computeIfAbsent(Filter.of(s), f -> getLive(f.feed(), f.routeId()));
            } catch (RuntimeException e) {
                log.warn("Vehicle snapshot query failed for {}", Filter.of(s), e);
                continue;   // keep the stream open; try again next tick
            }
            try {
                s.emitter().send(SseEmitter.event().name("vehicles").data(data));
            } catch (IOException | RuntimeException e) {
                subscribers.remove(s);
                s.emitter().completeWithError(e);
            }
        }
    }
}
