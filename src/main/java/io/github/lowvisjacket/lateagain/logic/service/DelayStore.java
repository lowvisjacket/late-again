package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.endpoints.RouteReliabilityDto;
import io.github.lowvisjacket.lateagain.data.entity.RouteDelay;
import io.github.lowvisjacket.lateagain.data.repository.RouteDelayRepository;
import org.springframework.stereotype.Component;

import java.lang.module.FindException;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The latest known delay of each running trip, in memory.
 * <p>
 * The trip-update poller writes it and web threads read it, so the whole map is swapped in one step
 * (a volatile reference to an immutable map) instead of being edited in place. A swap also means trips
 * that finished simply disappear on the next poll, so nothing piles up. It starts empty after a restart
 * and refills on the next poll. No history is kept.
 */
@Component
public class DelayStore {

    private volatile Map<String, Integer> delayByTripId = Map.of();
    private final RouteDelayRepository routeDelayRepository;

    public DelayStore(RouteDelayRepository routeDelayRepository) {
        this.routeDelayRepository = routeDelayRepository;
    }

    /** Replaces everything with the given trip id -> delay in seconds (positive = late, negative = early). */
    public void replaceAll(Map<String, Integer> delays) {
        Map<String, Integer> copy = new HashMap<>();
        delays.forEach((tripId, delay) -> {
            if (tripId != null && delay != null) copy.put(tripId, delay);
        });
        this.delayByTripId = Map.copyOf(copy);
    }

    /** Delay in seconds for a trip, or null if we have no estimate for it. */
    public Integer getDelay(String tripId) {
        return tripId == null ? null : delayByTripId.get(tripId);
    }

    public List<RouteDelay> getAllRouteDelay() {
        List<RouteDelay> delays = routeDelayRepository.findAll();
        if (delays.isEmpty()) throw new FindException("Leaderboard is empty");
        return delays;
    }

    /** How far back the leaderboard looks. */
    public static final Duration LEADERBOARD_WINDOW = Duration.ofDays(7);

    /**
     * Per-route reliability over the last 7 days, one entry per route and filter combination.
     * An empty list (not an error) when nothing has been sampled yet.
     */
    public List<RouteReliabilityDto> getLeaderboard() {
        return routeDelayRepository.summariseSince(Instant.now().minus(LEADERBOARD_WINDOW)).stream()
                .map(RouteReliabilityDto::from)
                .toList();
    }
}
