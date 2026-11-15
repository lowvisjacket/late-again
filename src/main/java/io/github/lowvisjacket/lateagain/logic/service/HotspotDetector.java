package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.entity.Stop;
import io.github.lowvisjacket.lateagain.data.repository.StopRepository;
import io.github.lowvisjacket.lateagain.data.repository.VehiclePositionView;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Turns a snapshot of live vehicles into heatmap hits.
 * <ul>
 *   <li><b>Stall</b>: a vehicle in service that stays within {@link #STALL_RADIUS_M} of where it was
 *       for at least {@link #STALL_AFTER_SECONDS}, and is not at a stop. Each new GPS report while
 *       stalled adds the seconds since the previous report.</li>
 *   <li><b>Bunch</b>: two different trips of the same route and direction closer than
 *       {@link #BUNCH_DISTANCE_M}, both moving. Counted at the midpoint, once per new GPS report,
 *       so the weight does not depend on how often this runs. Vehicles standing still are left
 *       out, otherwise buses waiting together at a terminal would count as bunched.</li>
 * </ul>
 * Keeps per-vehicle state between calls, so call {@link #detect} from a single scheduler thread.
 */
@Component
public class HotspotDetector {

    static final double STALL_RADIUS_M = 30;
    static final long STALL_AFTER_SECONDS = 60;
    /** Longest gap between two reports that still counts as stalled time (a lost vehicle is not a stall). */
    static final long MAX_COUNTED_GAP_SECONDS = 120;
    static final double STOP_RADIUS_M = 50;
    static final double BUNCH_DISTANCE_M = 250;

    /** One grid cell's worth of evidence. */
    public record Hit(HotspotKind kind, double latitude, double longitude, double weight) {}

    private static final class Anchor {
        final double lat, lon;
        final long since;
        long lastReport;
        Boolean nearStop; // looked up once, only when the vehicle first looks stalled

        Anchor(double lat, double lon, long time) {
            this.lat = lat;
            this.lon = lon;
            this.since = time;
            this.lastReport = time;
        }
    }

    private final StopRepository stopRepository;
    private final Map<String, Anchor> anchors = new HashMap<>();
    /** Pairs that were bunched last time, with the newest GPS time already counted for them. */
    private Map<String, Long> bunchedPairs = new HashMap<>();

    public HotspotDetector(StopRepository stopRepository) {
        this.stopRepository = stopRepository;
    }

    public List<Hit> detect(List<VehiclePositionView> vehicles) {
        List<VehiclePositionView> usable = vehicles.stream()
                .filter(v -> v.getVehicleId() != null && v.getLatitude() != null
                        && v.getLongitude() != null && v.getTime() != null)
                .toList();
        List<Hit> hits = new ArrayList<>();
        detectStalls(usable, hits);
        detectBunching(usable, hits);
        return hits;
    }

    private void detectStalls(List<VehiclePositionView> vehicles, List<Hit> hits) {
        Set<String> seen = new HashSet<>();
        for (VehiclePositionView v : vehicles) {
            seen.add(v.getVehicleId());
            if (v.getTripId() == null) { // not on a trip: layover or deadhead, never a stall
                anchors.remove(v.getVehicleId());
                continue;
            }
            long time = v.getTime();
            double lat = v.getLatitude(), lon = v.getLongitude();
            Anchor a = anchors.get(v.getVehicleId());
            if (a == null || distanceMeters(a.lat, a.lon, lat, lon) > STALL_RADIUS_M) {
                anchors.put(v.getVehicleId(), new Anchor(lat, lon, time));
                continue;
            }
            if (time <= a.lastReport) continue; // same GPS fix as last time, nothing new to count
            long gap = time - a.lastReport;
            a.lastReport = time;
            if (time - a.since < STALL_AFTER_SECONDS) continue;
            if (a.nearStop == null) a.nearStop = isNearStop(a.lat, a.lon);
            if (a.nearStop) continue;
            hits.add(new Hit(HotspotKind.STALL, a.lat, a.lon, Math.min(gap, MAX_COUNTED_GAP_SECONDS)));
        }
        anchors.keySet().retainAll(seen);
    }

    private void detectBunching(List<VehiclePositionView> vehicles, List<Hit> hits) {
        Map<String, List<VehiclePositionView>> groups = new HashMap<>();
        for (VehiclePositionView v : vehicles) {
            if (v.getRouteId() == null || v.getDirectionId() == null || v.getTripId() == null) continue;
            groups.computeIfAbsent(v.getRouteId() + "|" + v.getDirectionId(), k -> new ArrayList<>()).add(v);
        }
        Map<String, Long> stillBunched = new HashMap<>();
        for (List<VehiclePositionView> group : groups.values()) {
            for (int i = 0; i < group.size(); i++) {
                for (int j = i + 1; j < group.size(); j++) {
                    VehiclePositionView a = group.get(i), b = group.get(j);
                    if (a.getTripId().equals(b.getTripId()) || a.getVehicleId().equals(b.getVehicleId())) continue;
                    if (isStanding(a.getVehicleId()) || isStanding(b.getVehicleId())) continue;
                    if (distanceMeters(a.getLatitude(), a.getLongitude(), b.getLatitude(), b.getLongitude())
                            <= BUNCH_DISTANCE_M) {
                        String pair = a.getVehicleId().compareTo(b.getVehicleId()) < 0
                                ? a.getVehicleId() + "|" + b.getVehicleId()
                                : b.getVehicleId() + "|" + a.getVehicleId();
                        long newest = Math.max(a.getTime(), b.getTime());
                        Long counted = bunchedPairs.get(pair);
                        stillBunched.put(pair, newest);
                        if (counted != null && newest <= counted) continue; // no new GPS report since last time
                        hits.add(new Hit(HotspotKind.BUNCH,
                                (a.getLatitude() + b.getLatitude()) / 2,
                                (a.getLongitude() + b.getLongitude()) / 2, 1));
                    }
                }
            }
        }
        bunchedPairs = stillBunched;
    }

    /** True once a vehicle has stayed in one place for {@link #STALL_AFTER_SECONDS}. Needs detectStalls to run first. */
    private boolean isStanding(String vehicleId) {
        Anchor a = anchors.get(vehicleId);
        return a != null && a.lastReport - a.since >= STALL_AFTER_SECONDS;
    }

    private boolean isNearStop(double lat, double lon) {
        double dLat = STOP_RADIUS_M / 111_320.0;
        double dLon = dLat / Math.cos(Math.toRadians(lat));
        for (Stop s : stopRepository.findByLatitudeBetweenAndLongitudeBetween(
                lat - dLat, lat + dLat, lon - dLon, lon + dLon)) {
            if (distanceMeters(lat, lon, s.getLatitude(), s.getLongitude()) <= STOP_RADIUS_M) return true;
        }
        return false;
    }

    /** Haversine distance in meters. */
    static double distanceMeters(double lat1, double lon1, double lat2, double lon2) {
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double h = Math.pow(Math.sin(dLat / 2), 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2)) * Math.pow(Math.sin(dLon / 2), 2);
        return 2 * 6_371_000 * Math.asin(Math.sqrt(h));
    }
}
