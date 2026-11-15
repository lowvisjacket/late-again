package io.github.lowvisjacket.lateagain.logic.service;

import org.springframework.stereotype.Component;

import java.util.HashMap;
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
}
