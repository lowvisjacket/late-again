package io.github.lowvisjacket.lateagain.logic.gtfs;

import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Trip id -> route and direction, from each agency's static trips.txt. Kept in memory.
 * <p>
 * Some realtime feeds (Rochester's) send only a trip id, with no route_id or direction_id. This fills
 * those in. Ids here are already prefixed, so one map serves every agency. Each agency's map is
 * replaced whole when its static GTFS reloads, so trips dropped from the schedule disappear.
 */
@Component
public class TripIndex {

    public record Trip(String routeId, Integer directionId) {}

    private final Map<String, Map<String, Trip>> byFeed = new ConcurrentHashMap<>();

    public void replace(String feed, Map<String, Trip> trips) {
        byFeed.put(feed, Map.copyOf(trips));
    }

    /** The trip, or null if this agency's schedule does not list it (or is not loaded yet). */
    public Trip get(String feed, String tripId) {
        if (tripId == null) return null;
        Map<String, Trip> trips = byFeed.get(feed);
        return trips == null ? null : trips.get(tripId);
    }
}
