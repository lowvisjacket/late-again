package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.endpoints.VehicleDto;
import io.github.lowvisjacket.lateagain.data.repository.LocationRepository;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * Live vehicle positions for the map: a snapshot query, plus Server-Sent Events that push a fresh
 * snapshot to every connected browser every few seconds.
 */
@Service
public class VehicleService {

    /** A vehicle counts as live if it reported within this many seconds. */
    static final long LIVE_SECONDS = 60;

    private record Subscriber(SseEmitter emitter, String feed, String routeId) {}

    private final LocationRepository locationRepository;
    private final DelayStore delayStore;
    private final List<Subscriber> subscribers = new CopyOnWriteArrayList<>();

    public VehicleService(LocationRepository locationRepository, DelayStore delayStore) {
        this.locationRepository = locationRepository;
        this.delayStore = delayStore;
    }

    /** Latest position of every live vehicle of one agency, optionally only for one route (routeId may be null). */
    public List<VehicleDto> getLive(String feed, String routeId) {
        long since = Instant.now().getEpochSecond() - LIVE_SECONDS;
        return locationRepository.findLatestPerVehicle(since, feed, routeId).stream()
                .map(v -> VehicleDto.from(v, delayStore.getDelay(v.getTripId())))
                .toList();
    }

    /** Opens a stream: sends the current snapshot at once, then a new one on every push. */
    public SseEmitter subscribe(String feed, String routeId) {
        SseEmitter emitter = new SseEmitter(0L); // 0 = no timeout; the browser reconnects if it drops
        Subscriber subscriber = new Subscriber(emitter, feed, routeId);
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

    /** Pushes a fresh snapshot to everyone connected. Does nothing (and queries nothing) if nobody is. */
    @Scheduled(fixedDelay = 5_000)
    public void push() {
        for (Subscriber s : subscribers) {
            try {
                s.emitter().send(SseEmitter.event().name("vehicles").data(getLive(s.feed(), s.routeId())));
            } catch (IOException | RuntimeException e) {
                subscribers.remove(s);
                s.emitter().completeWithError(e);
            }
        }
    }
}
