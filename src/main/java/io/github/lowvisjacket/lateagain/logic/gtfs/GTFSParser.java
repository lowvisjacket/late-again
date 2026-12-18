package io.github.lowvisjacket.lateagain.logic.gtfs;

import com.google.transit.realtime.GtfsRealtime.*;
import io.github.lowvisjacket.lateagain.config.TransitAgencies.Agency;
import io.github.lowvisjacket.lateagain.data.entity.*;
import io.github.lowvisjacket.lateagain.data.repository.*;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import io.github.lowvisjacket.lateagain.logic.util.TransitConstants;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

@Slf4j
@Service
public class GTFSParser {

    /** Delay history is sampled at most this often (seconds of feed time). Keeps route_delay from growing too fast. */
    static final long SAMPLE_INTERVAL_SECONDS = 60;

    /** A worked-out delay bigger than this means we matched the wrong day or trip, so it is not used. */
    static final int MAX_WORKED_OUT_DELAY_SECONDS = 3 * 3600;

    private final VehicleRepository vehicleRepository;
    private final LocationRepository locationRepository;
    private final DirectionRepository directionRepository;
    private final RouteRepository routeRepository;
    private final AlertMessageRepository alertMessageRepository;
    private final DelayStore delayStore;
    private final RouteDelayRepository routeDelayRepository;
    private final TripIndex tripIndex;

    /** Per agency: feed time (epoch seconds) of the last delay sample we saved. Throttles the history writes. */
    private final Map<String, Long> lastSampleEpoch = new ConcurrentHashMap<>();
    public GTFSParser(VehicleRepository vehicleRepository,
                      LocationRepository locationRepository,
                      DirectionRepository directionRepository,
                      RouteRepository routeRepository,
                      AlertMessageRepository alertMessageRepository, DelayStore delayStore,
                      RouteDelayRepository routeDelayRepository, TripIndex tripIndex) {
        this.vehicleRepository = vehicleRepository;
        this.locationRepository = locationRepository;
        this.directionRepository = directionRepository;
        this.routeRepository = routeRepository;
        this.alertMessageRepository = alertMessageRepository;
        this.delayStore = delayStore;
        this.routeDelayRepository = routeDelayRepository;
        this.tripIndex = tripIndex;
    }

    /*
     * How a GTFS-realtime feed is laid out (FeedMessage -> FeedEntity -> ...):
     *
     * FeedMessage
     *   A whole feed snapshot. Holds a header plus a list of FeedEntity.
     *
     * FeedEntity  (what the loop below iterates over)
     *   One item in the feed. It has a feed-unique `id` and then ONE of these
     *   optional payloads, so always check hasX() before reading getX():
     *     - trip_update -> TripUpdate      (predicted/delayed stop times for a trip)
     *     - vehicle     -> VehiclePosition (where a vehicle is right now)
     *     - alert       -> Alert           (service disruption text)
     *   Protobuf getters never return null: calling getVehicle() on an entity with no
     *   vehicle gives an empty default object (empty strings, 0), not an error. That is
     *   why the hasX() checks matter.
     *
     * TripUpdate
     *   .getTrip()    -> TripDescriptor    (trip_id, route_id, direction_id, ...)
     *   .getVehicle() -> VehicleDescriptor (the vehicle serving the trip, optional)
     *   .getStopTimeUpdateList()           (per-stop arrival/departure predictions)
     *
     * VehiclePosition
     *   .getTrip()     -> TripDescriptor
     *   .getVehicle()  -> VehicleDescriptor
     *   .getPosition() -> Position (latitude, longitude, bearing, odometer, speed)
     *   .getTimestamp()                    (epoch seconds of the report)
     *
     * VehicleDescriptor  (this is what maps to our Vehicle entity)
     *   .getId()           feed-assigned vehicle id, e.g. "1101"  -> Vehicle.id
     *   .getLabel()        human-readable label
     *   .getLicensePlate() the plate, if the agency provides it    -> Vehicle.licensePlate
     *   Every field is optional, so an empty id means "not provided".
     */
    public void parse(InputStream inputStream, Agency agency) throws IOException {
       FeedMessage message = FeedMessage.parseFrom(inputStream);

       for (FeedEntity entity: message.getEntityList()) {
           if (entity.hasTripUpdate() && entity.getTripUpdate().hasVehicle()) {
               ensureVehicle(entity.getTripUpdate().getVehicle(), agency);
           }
           if (entity.hasAlert()) {
               saveAlert(entity.getAlert());
           }
           if (entity.hasVehicle()) {
               saveLocation(entity.getVehicle(), message.getHeader().getTimestamp(), agency);
           }
       }

       updateDelays(message, agency);
    }

    /**
     * Route and direction of a trip, both already prefixed. The feed's own values win; when it leaves them out
     * (Rochester sends only the trip id) they come from the agency's static schedule. Either part may be null.
     */
    private TripIndex.Trip routeOf(TripDescriptor trip, Agency agency) {
        String tripId = trip.hasTripId() ? agency.prefixed(trip.getTripId()) : null;
        TripIndex.Trip scheduled = tripIndex.get(agency.id(), tripId);
        String routeId = trip.hasRouteId() ? agency.prefixed(trip.getRouteId())
                : scheduled == null ? null : scheduled.routeId();
        Integer directionId = trip.hasDirectionId() ? Integer.valueOf(trip.getDirectionId())
                : scheduled == null ? null : scheduled.directionId();
        return new TripIndex.Trip(routeId, directionId);
    }

    /** The delay found for a trip: seconds (positive = late, negative = early) and the stop it was measured at. */
    private record NextStopDelay(int seconds, String stopId) {}

    /**
     * Rebuilds the delay of every running trip from a trip-update feed and swaps it into the DelayStore.
     * Does nothing if the feed had no trip updates at all, so a bad or empty poll never wipes the old delays.
     * About once a minute it also saves the delays as history rows (see {@link #saveDelaySamples}).
     */
    private void updateDelays(FeedMessage feed, Agency agency) {
        Map<String, Integer> delays = new HashMap<>();
        List<RouteDelay> samples = new ArrayList<>();
        boolean sawTripUpdate = false;
        Instant sampledAt = feed.getHeader().hasTimestamp()
                ? Instant.ofEpochSecond(feed.getHeader().getTimestamp()) : Instant.now();
        Set<String> vehiclePositionViews =
                locationRepository.findLatestPerVehicle(
                                sampledAt.getEpochSecond() - TransitConstants.LIVE_SECONDS,
                                agency.id(),
                                null
                        )
                        .stream()
                        .map(VehiclePositionView::getTripId)
                        .collect(Collectors.toSet());

        for (FeedEntity entity : feed.getEntityList()) {
            if (!entity.hasTripUpdate()) continue;
            sawTripUpdate = true;

            TripUpdate update = entity.getTripUpdate();
            TripDescriptor trip = update.getTrip();
            if (!trip.hasTripId()) continue;
            String tripId = agency.prefixed(trip.getTripId());
            NextStopDelay next = nextStopDelay(update, agency, tripId);
            if (next == null) continue;

            delays.put(tripId, next.seconds());

            // history rows need a route to group by, so trips without one are not sampled
            TripIndex.Trip onRoute = routeOf(trip, agency);
            if (onRoute.routeId() != null && vehiclePositionViews.contains(tripId)) {
                samples.add(RouteDelay.builder()
                        .routeId(onRoute.routeId())
                        .tripId(tripId)
                        .directionId(onRoute.directionId())
                        .stopId(agency.prefixed(next.stopId()))
                        .delaySeconds(next.seconds())
                        .sampledAt(sampledAt)
                        .feed(agency.id())
                        .build());
            }
        }

        if (!sawTripUpdate) return;
        delayStore.replaceAll(agency.id(), delays);   // live view first: it must never depend on the history write
        saveDelaySamples(samples, sampledAt, agency.id());
    }

    /**
     * Saves one history row per trip, but only if at least SAMPLE_INTERVAL_SECONDS of feed time have passed since the
     * last save. A failed save is logged and retried on the next poll; it never breaks the live feed.
     */
    private void saveDelaySamples(List<RouteDelay> samples, Instant sampledAt, String feed) {
        long feedEpoch = sampledAt.getEpochSecond();
        if (samples.isEmpty() || feedEpoch - lastSampleEpoch.getOrDefault(feed, 0L) < SAMPLE_INTERVAL_SECONDS) return;

        try {
            routeDelayRepository.saveAll(samples);
            lastSampleEpoch.put(feed, feedEpoch);
        } catch (RuntimeException ex) {
            log.warn("Could not save {} delay samples", samples.size(), ex);
        }
    }

    /**
     * Delay at the trip's next stop (positive = late, negative = early), or null if there is no estimate.
     * Looks at the first stop update that actually has data: NO_DATA and SKIPPED ones are passed over. Uses the
     * departure, else the arrival. If that first real stop has no estimate, the answer is "no estimate" rather than
     * guessing from a later stop.
     * <p>
     * Most feeds (Metro's) state the delay. Some (Rochester's) only give the predicted clock time; then the delay is
     * that time minus the timetabled one, if we keep a timetable for the agency.
     */
    private NextStopDelay nextStopDelay(TripUpdate update, Agency agency, String tripId) {
        for (TripUpdate.StopTimeUpdate stop : update.getStopTimeUpdateList()) {
            TripUpdate.StopTimeUpdate.ScheduleRelationship relationship = stop.getScheduleRelationship();
            if (relationship == TripUpdate.StopTimeUpdate.ScheduleRelationship.NO_DATA
                    || relationship == TripUpdate.StopTimeUpdate.ScheduleRelationship.SKIPPED) continue;

            if (stop.hasDeparture() && stop.getDeparture().hasDelay()) {
                return new NextStopDelay(stop.getDeparture().getDelay(), stop.getStopId());
            }
            if (stop.hasArrival() && stop.getArrival().hasDelay()) {
                return new NextStopDelay(stop.getArrival().getDelay(), stop.getStopId());
            }
            Integer worked = workedOutDelay(stop, update.getTrip(), agency, tripId);
            return worked == null ? null : new NextStopDelay(worked, stop.getStopId());
        }
        return null;
    }

    private static final DateTimeFormatter START_DATE = DateTimeFormatter.BASIC_ISO_DATE;   // 20261207

    /**
     * Predicted time minus timetabled time at one stop, or null when either is missing. Departure is compared with
     * departure, else arrival with arrival.
     * <p>
     * Timetable times count from the start of a service day, so we need to know which day. The trip's start_date
     * says so when the feed sends it. Otherwise it is the day the prediction falls on, or the day before (a trip
     * that started before midnight): whichever gives the smaller delay.
     */
    private Integer workedOutDelay(TripUpdate.StopTimeUpdate stop, TripDescriptor trip, Agency agency, String tripId) {
        ZoneId zone = tripIndex.zone(agency.id());
        if (zone == null) return null;
        TripIndex.ScheduledStop scheduled = tripIndex.scheduledStop(agency.id(), tripId,
                stop.hasStopSequence() ? Integer.valueOf(stop.getStopSequence()) : null,
                agency.prefixed(stop.getStopId()));
        if (scheduled == null) return null;

        long predicted;
        Integer timetabled;
        if (stop.hasDeparture() && stop.getDeparture().hasTime() && scheduled.departure() != null) {
            predicted = stop.getDeparture().getTime();
            timetabled = scheduled.departure();
        } else if (stop.hasArrival() && stop.getArrival().hasTime() && scheduled.arrival() != null) {
            predicted = stop.getArrival().getTime();
            timetabled = scheduled.arrival();
        } else {
            return null;
        }

        List<LocalDate> days = new ArrayList<>();
        if (trip.hasStartDate()) {
            try {
                days.add(LocalDate.parse(trip.getStartDate(), START_DATE));
            } catch (RuntimeException ignored) {
                // a malformed date: fall back to guessing the day, below
            }
        }
        if (days.isEmpty()) {
            LocalDate predictedDay = Instant.ofEpochSecond(predicted).atZone(zone).toLocalDate();
            days.add(predictedDay);
            days.add(predictedDay.minusDays(1));
        }

        Long best = null;
        for (LocalDate day : days) {
            // GTFS times count from noon minus 12 hours, which is midnight except on the days the clocks change
            long dayStart = day.atTime(12, 0).atZone(zone).minusHours(12).toEpochSecond();
            long delay = predicted - (dayStart + timetabled);
            if (best == null || Math.abs(delay) < Math.abs(best)) best = delay;
        }
        return Math.abs(best) > MAX_WORKED_OUT_DELAY_SECONDS ? null : (int) (long) best;
    }

    /** Inserts the vehicle if we haven't seen it before. Returns its (prefixed) id, or null if the feed gave none. */
    private String ensureVehicle(VehicleDescriptor descriptor, Agency agency) {
        String vehicleId = agency.prefixed(descriptor.getId());
        if (vehicleId == null) return null;

        if (!vehicleRepository.existsById(vehicleId)) {
            Vehicle vehicle = new Vehicle();
            vehicle.setId(vehicleId);
            // licensePlate is NOT NULL: use the real plate, else the label, else the id.
            vehicle.setLicensePlate(!descriptor.getLicensePlate().isEmpty() ? descriptor.getLicensePlate()
                    : !descriptor.getLabel().isEmpty() ? descriptor.getLabel() : descriptor.getId());
            if (!descriptor.getLabel().isEmpty()) vehicle.setDescription(descriptor.getLabel());
            vehicleRepository.save(vehicle);
        }
        return vehicleId;
    }

    /** Saves one Location row (append-only) for a VehiclePosition. Skipped if it has no coordinates. */
    private void saveLocation(VehiclePosition position, long feedTimestamp, Agency agency) {
        if (!position.hasPosition()) return;

        Position pos = position.getPosition();
        TripDescriptor trip = position.getTrip();
        Location location = new Location();
        location.setFeed(agency.id());

        if (position.hasVehicle()) {
            String vehicleId = ensureVehicle(position.getVehicle(), agency);
            if (vehicleId != null) location.setVehicle(vehicleRepository.getReferenceById(vehicleId));
        }

        if (trip.hasTripId()) location.setTripId(agency.prefixed(trip.getTripId()));

        TripIndex.Trip onRoute = routeOf(trip, agency);
        if (onRoute.directionId() != null) {
            location.setDirectionId(onRoute.directionId());
            // text label (for example "Northbound") from the direction table, if we have it
            if (onRoute.routeId() != null) {
                directionRepository.findById(new DirectionId(onRoute.routeId(), onRoute.directionId()))
                        .ifPresent(d -> location.setDirection(d.getDirectionName()));
            }
        }

        if (onRoute.routeId() != null) {
            // null if the route isn't in our table yet (the FK would otherwise reject the row)
            Route route = routeRepository.findById(onRoute.routeId()).orElse(null);
            location.setRoute(route);
        }

        // epoch seconds; fall back to the feed header time if the vehicle gave none
        location.setLocationTime(position.hasTimestamp() ? position.getTimestamp() : feedTimestamp);

        // 0,0 is the feed's "no GPS fix" value (it lands in the Atlantic, off West Africa): store as unknown
        if (pos.getLatitude() != 0f || pos.getLongitude() != 0f) {
            location.setLatitude((double) pos.getLatitude());
            location.setLongitude((double) pos.getLongitude());
        }
        if (pos.hasBearing() && Float.isFinite(pos.getBearing())) {
            float bearing = (pos.getBearing() % 360 + 360) % 360;
            location.setBearing(bearing); // handles issues with values outside [0, 359.99]
        }
        if (pos.hasOdometer()) location.setOdometer(pos.getOdometer());
        if (pos.hasSpeed()) location.setSpeed(pos.getSpeed());
        // terminal: not part of GTFS-realtime, left null


        locationRepository.insertIfNotExists(location);
    }

    /**
     * Saves one Alert as an AlertMessage. Our table only has two columns, so:
     *  - alertText   = header_text and description_text, joined (whichever exist)
     *  - stopClosed  = effect is NO_SERVICE and the alert names at least one stop
     */
    public void saveAlert(Alert alert) {
        String header = translate(alert.getHeaderText());
        String description = translate(alert.getDescriptionText());
        String text = header.isEmpty() ? description
                : description.isEmpty() ? header
                : header + " - " + description;

        boolean affectsStop = alert.getInformedEntityList().stream().anyMatch(EntitySelector::hasStopId);
        boolean stopClosed = alert.getEffect() == Alert.Effect.NO_SERVICE && affectsStop;

        alertMessageRepository.save(AlertMessage.builder()
                .alertText(text.isEmpty() ? null : text)
                .stopClosed(stopClosed)
                .build());
    }

    /** A TranslatedString is a list of (text, language). Prefer English, else the first one, else "". */
    private static String translate(TranslatedString translated) {
        for (TranslatedString.Translation t : translated.getTranslationList()) {
            if (t.getLanguage().equalsIgnoreCase("en")) return t.getText();
        }
        return translated.getTranslationCount() > 0 ? translated.getTranslation(0).getText() : "";
    }
}
