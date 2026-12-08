package io.github.lowvisjacket.lateagain.logic.gtfs;

import org.springframework.stereotype.Component;

import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What each agency's static schedule says about its trips, kept in memory:
 * <ul>
 *   <li>trip id -> route and direction, from trips.txt. Some realtime feeds (Rochester's) send only a trip id,
 *       with no route_id or direction_id; this fills those in.</li>
 *   <li>trip id -> its timetable, from stop_times.txt. Some realtime feeds (Rochester's again) give only the
 *       predicted clock time at each stop and never say how late that is; the timetable lets us work it out.
 *       Only kept for agencies that need it.</li>
 * </ul>
 * Ids here are already prefixed, so one map serves every agency. Each agency's data is replaced whole when its
 * static GTFS reloads, so trips dropped from the schedule disappear.
 */
@Component
public class TripIndex {

    public record Trip(String routeId, Integer directionId) {}

    /**
     * One stop of a trip's timetable. Times are seconds after the start of the service day, as in stop_times.txt
     * ("25:10:00" is 90600: ten past one the next morning). Null when the schedule left the time out.
     */
    public record ScheduledStop(int sequence, String stopId, Integer arrival, Integer departure) {}

    /** One agency's schedule. */
    private record Schedule(Map<String, Trip> trips, Map<String, List<ScheduledStop>> stopTimes, ZoneId zone) {}

    private final Map<String, Schedule> byFeed = new ConcurrentHashMap<>();

    /** Routes and directions only: for an agency whose realtime feed already says how late each trip is. */
    public void replace(String feed, Map<String, Trip> trips) {
        replace(feed, trips, Map.of(), null);
    }

    /** Routes, directions and timetables, with the time zone the timetable's clock times are in. */
    public void replace(String feed, Map<String, Trip> trips, Map<String, List<ScheduledStop>> stopTimes, ZoneId zone) {
        byFeed.put(feed, new Schedule(Map.copyOf(trips), Map.copyOf(stopTimes), zone));
    }

    /** The trip, or null if this agency's schedule does not list it (or is not loaded yet). */
    public Trip get(String feed, String tripId) {
        if (tripId == null) return null;
        Schedule schedule = byFeed.get(feed);
        return schedule == null ? null : schedule.trips().get(tripId);
    }

    /**
     * The timetabled stop of a trip, found by stop_sequence, or by stop id when the sequence is unknown.
     * Null if there is no timetable for the trip or no such stop on it.
     */
    public ScheduledStop scheduledStop(String feed, String tripId, Integer sequence, String stopId) {
        if (tripId == null) return null;
        Schedule schedule = byFeed.get(feed);
        List<ScheduledStop> stops = schedule == null ? null : schedule.stopTimes().get(tripId);
        if (stops == null) return null;
        for (ScheduledStop stop : stops) {
            if (sequence != null ? stop.sequence() == sequence : stop.stopId().equals(stopId)) return stop;
        }
        return null;
    }

    /** The time zone of an agency's timetable, or null if no timetable is kept for it. */
    public ZoneId zone(String feed) {
        Schedule schedule = byFeed.get(feed);
        return schedule == null ? null : schedule.zone();
    }
}
