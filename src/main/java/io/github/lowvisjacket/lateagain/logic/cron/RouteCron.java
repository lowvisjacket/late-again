package io.github.lowvisjacket.lateagain.logic.cron;

import io.github.lowvisjacket.lateagain.logic.util.TransitConstants;
import io.github.lowvisjacket.lateagain.config.TransitAgencies;
import io.github.lowvisjacket.lateagain.config.TransitAgencies.Agency;
import io.github.lowvisjacket.lateagain.data.entity.*;
import io.github.lowvisjacket.lateagain.data.repository.DirectionRepository;
import io.github.lowvisjacket.lateagain.data.repository.RouteRepository;
import io.github.lowvisjacket.lateagain.data.repository.StopRepository;
import io.github.lowvisjacket.lateagain.logic.gtfs.GTFSZipReader;
import io.github.lowvisjacket.lateagain.logic.gtfs.TripIndex;
import io.github.lowvisjacket.lateagain.logic.service.GtfsFeedClient;
import io.github.lowvisjacket.lateagain.logic.service.MetroAPIService;
import io.github.lowvisjacket.lateagain.logic.service.ShapeStoreService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.DateTimeException;
import java.time.ZoneId;
import java.util.*;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Loads each agency's reference data at start-up and every night: routes, directions, stops, shapes,
 * and the trip -> route lookup. Then switches that agency's vehicle polling on.
 * <p>
 * Metro's routes and direction names come from its NexTrip API. Other agencies have no such API, so their
 * routes come from routes.txt and their direction names are made from where the trips end ("To Downtown").
 * Their realtime feeds also leave out how late each trip is, so their timetables (stop_times.txt) are kept
 * in {@link TripIndex} for the parser to work it out.
 */
@Slf4j
@Service
@ConditionalOnProperty(name = "lateagain.ingest.enabled", havingValue = "true", matchIfMissing = true)
public class RouteCron {

    private final TransitAgencies agencies;
    private final MetroAPIService metroAPIService;
    private final GtfsFeedClient feedClient;
    private final RouteRepository routeRepository;
    private final DirectionRepository directionRepository;
    private final StopRepository stopRepository;
    private final ShapeStoreService shapeStoreService;
    private final TripIndex tripIndex;
    private final VehicleCron vehicleCron;

    public RouteCron(TransitAgencies agencies, MetroAPIService metroAPIService, GtfsFeedClient feedClient,
                     RouteRepository routeRepository, DirectionRepository directionRepository,
                     StopRepository stopRepository, ShapeStoreService shapeStoreService, TripIndex tripIndex,
                     VehicleCron vehicleCron) {
        this.agencies = agencies;
        this.metroAPIService = metroAPIService;
        this.feedClient = feedClient;
        this.routeRepository = routeRepository;
        this.directionRepository = directionRepository;
        this.stopRepository = stopRepository;
        this.shapeStoreService = shapeStoreService;
        this.tripIndex = tripIndex;
        this.vehicleCron = vehicleCron;
    }

    @Scheduled(cron = "0 0 3 * * *")
    @EventListener(ApplicationReadyEvent.class)
    public void loadAll() {
        for (Agency agency : agencies.agencies()) {
            try {
                load(agency);
            } catch (Exception ex) {
                log.warn("Static data load failed for {}", agency.id(), ex);   // the other agencies still load
            }
        }
    }

    private void load(Agency agency) throws IOException {
        if (agency.nextripRoutes()) {
            metroAPIService.getRoutes();
            // routes are in, so locations can link to them: switch vehicle polling on
            vehicleCron.start(agency.id());
        }

        StaticFeed feed = new StaticFeed(agency);
        Map<String, Consumer<Map<String, String>>> handlers = new HashMap<>(Map.of(
                "stops.txt", feed::stop,
                "shapes.txt", feed::shapePoint,
                "trips.txt", feed::trip));
        if (!agency.nextripRoutes()) {
            handlers.put("routes.txt", feed::route);
            handlers.put("stop_times.txt", feed::stopTime);   // direction names and timetables: only when NexTrip can't
            handlers.put("agency.txt", feed::agency);
        }
        GTFSZipReader.read(feedClient.getStaticGtfs(agency.staticGtfsUrl()), handlers);

        if (!agency.nextripRoutes()) {
            routeRepository.saveAll(feed.routes);
            directionRepository.saveAll(feed.directions());
        }
        stopRepository.saveAll(feed.stops);
        shapeStoreService.replaceAll(agency.id(), feed.shapePoints, feed.links);
        if (agency.nextripRoutes()) tripIndex.replace(agency.id(), feed.trips);   // Metro's feed states its delays
        else tripIndex.replace(agency.id(), feed.trips, feed.stopTimes, feed.zone);
        log.info("Loaded {}: {} routes, {} stops, {} trips, {} timetables", agency.id(),
                feed.routes.isEmpty() ? "NexTrip" : feed.routes.size(), feed.stops.size(), feed.trips.size(),
                feed.stopTimes.size());

        vehicleCron.start(agency.id());
        vehicleCron.poll(agency);
    }

    /** What one static GTFS zip holds, gathered row by row. Every id gets the agency's prefix. */
    private static final class StaticFeed {
        final Agency agency;
        final List<Route> routes = new ArrayList<>();
        final List<Stop> stops = new ArrayList<>();
        final List<ShapePoint> shapePoints = new ArrayList<>();
        final List<RouteShape> links = new ArrayList<>();
        final Set<RouteShapeId> seenLinks = new HashSet<>();
        final Map<String, TripIndex.Trip> trips = new HashMap<>();
        final Map<String, String> stopNames = new HashMap<>();
        /** trip id -> its last stop so far, as {stop_sequence, stop_id} */
        final Map<String, Object[]> lastStopOfTrip = new HashMap<>();
        /** trip id -> its timetable */
        final Map<String, List<TripIndex.ScheduledStop>> stopTimes = new HashMap<>();
        /** the timetable's time zone, from agency.txt. Every agency in one GTFS zip must share it. */
        ZoneId zone = ZoneId.of(TransitConstants.TIME_ZONE);

        StaticFeed(Agency agency) {
            this.agency = agency;
        }

        void route(Map<String, String> row) {
            String shortName = row.get("route_short_name");
            String label = shortName == null || shortName.isBlank() ? row.get("route_long_name") : shortName;
            routes.add(Route.builder()
                    .id(agency.prefixed(row.get("route_id")))
                    .routeLabel(label == null || label.isBlank() ? row.get("route_id") : label.trim())
                    .feed(agency.id())
                    .build());
        }

        void stop(Map<String, String> row) {
            String id = agency.prefixed(row.get("stop_id"));
            stops.add(Stop.builder()
                    .stopId(id)
                    .latitude(Double.parseDouble(row.get("stop_lat")))
                    .longitude(Double.parseDouble(row.get("stop_lon")))
                    .description(row.get("stop_name"))
                    .feed(agency.id())
                    .build());
            stopNames.put(id, row.get("stop_name"));
        }

        void shapePoint(Map<String, String> row) {
            String distance = row.get("shape_dist_traveled");
            shapePoints.add(ShapePoint.builder()
                    .id(new ShapePointId(agency.prefixed(row.get("shape_id")), Integer.parseInt(row.get("shape_pt_sequence"))))
                    .latitude(Double.valueOf(row.get("shape_pt_lat")))
                    .longitude(Double.valueOf(row.get("shape_pt_lon")))
                    .distanceTraveled(distance != null && !distance.isBlank() ? Double.valueOf(distance) : null)
                    .build());
        }

        void trip(Map<String, String> row) {
            String routeId = agency.prefixed(row.get("route_id"));
            String dir = row.get("direction_id");
            Integer directionId = dir == null || dir.isBlank() ? null : Integer.valueOf(dir);
            trips.put(agency.prefixed(row.get("trip_id")), new TripIndex.Trip(routeId, directionId));

            String shapeId = row.get("shape_id");
            if (shapeId == null || shapeId.isBlank()) return;           // some trips have no shape
            RouteShapeId id = new RouteShapeId(routeId, agency.prefixed(shapeId));
            if (seenLinks.add(id)) {                                    // one row per route + shape, not per trip
                links.add(RouteShape.builder().id(id).directionId(directionId).build());
            }
        }

        void stopTime(Map<String, String> row) {
            int sequence = Integer.parseInt(row.get("stop_sequence"));
            String tripId = agency.prefixed(row.get("trip_id"));
            String stopId = agency.prefixed(row.get("stop_id"));
            lastStopOfTrip.merge(tripId, new Object[]{sequence, stopId},
                    (old, now) -> (int) now[0] > (int) old[0] ? now : old);
            stopTimes.computeIfAbsent(tripId, k -> new ArrayList<>()).add(new TripIndex.ScheduledStop(
                    sequence, stopId, secondsOfDay(row.get("arrival_time")), secondsOfDay(row.get("departure_time"))));
        }

        void agency(Map<String, String> row) {
            String name = row.get("agency_timezone");
            if (name == null || name.isBlank()) return;
            try {
                zone = ZoneId.of(name.trim());
            } catch (DateTimeException ex) {
                log.warn("Unknown time zone {} in {}'s agency.txt, keeping {}", name, agency.id(), zone);
            }
        }

        /**
         * A name for each direction of each route: "To" + the stop most of its trips end at.
         * Read after the whole zip, because the files come in any order.
         */
        List<Direction> directions() {
            Map<DirectionId, Map<String, Long>> endings = new HashMap<>();
            lastStopOfTrip.forEach((tripId, last) -> {
                TripIndex.Trip trip = trips.get(tripId);
                String name = stopNames.get((String) last[1]);
                if (trip == null || trip.directionId() == null || name == null || name.isBlank()) return;
                endings.computeIfAbsent(new DirectionId(trip.routeId(), trip.directionId()), k -> new HashMap<>())
                        .merge(name, 1L, Long::sum);
            });
            return endings.entrySet().stream()
                    .map(e -> Direction.builder()
                            .id(e.getKey())
                            .directionName("To " + tidy(Collections.max(e.getValue().entrySet(),
                                    Map.Entry.comparingByValue()).getKey()))
                            .build())
                    .toList();
        }
    }

    /** "25:10:00" -> 90600 seconds after the service day starts. Null when blank (the schedule left it out). */
    static Integer secondsOfDay(String time) {
        if (time == null || time.isBlank()) return null;
        String[] parts = time.trim().split(":");
        return Integer.parseInt(parts[0]) * 3600 + Integer.parseInt(parts[1]) * 60 + Integer.parseInt(parts[2]);
    }

    /** Compass abbreviations that stay in capitals when a stop name is tidied. */
    private static final Set<String> KEEP_UPPER = Set.of("N", "S", "E", "W", "NE", "NW", "SE", "SW", "TC");

    /** "3RD AVE SE AND 6 1/2 ST SE" -> "3rd Ave SE and 6 1/2 St SE". Names already in mixed case are left alone. */
    static String tidy(String name) {
        String trimmed = name.trim();
        if (!trimmed.equals(trimmed.toUpperCase(Locale.ROOT))) return trimmed;
        return Arrays.stream(trimmed.split("\\s+"))
                .map(word -> KEEP_UPPER.contains(word) ? word
                        : word.equals("AND") || word.equals("OF") || word.equals("AT") ? word.toLowerCase(Locale.ROOT)
                        : word.charAt(0) + word.substring(1).toLowerCase(Locale.ROOT))
                .collect(Collectors.joining(" "));
    }
}
