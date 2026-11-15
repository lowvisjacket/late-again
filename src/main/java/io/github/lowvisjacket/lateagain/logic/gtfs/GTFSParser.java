package io.github.lowvisjacket.lateagain.logic.gtfs;

import com.google.transit.realtime.GtfsRealtime.*;
import io.github.lowvisjacket.lateagain.data.entity.*;
import io.github.lowvisjacket.lateagain.data.repository.AlertMessageRepository;
import io.github.lowvisjacket.lateagain.data.repository.DirectionRepository;
import io.github.lowvisjacket.lateagain.data.repository.LocationRepository;
import io.github.lowvisjacket.lateagain.data.repository.RouteRepository;
import io.github.lowvisjacket.lateagain.data.repository.VehicleRepository;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

@Service
public class GTFSParser {

    private final VehicleRepository vehicleRepository;
    private final LocationRepository locationRepository;
    private final DirectionRepository directionRepository;
    private final RouteRepository routeRepository;
    private final AlertMessageRepository alertMessageRepository;
    private final DelayStore delayStore;

    public GTFSParser(VehicleRepository vehicleRepository,
                      LocationRepository locationRepository,
                      DirectionRepository directionRepository,
                      RouteRepository routeRepository,
                      AlertMessageRepository alertMessageRepository, DelayStore delayStore) {
        this.vehicleRepository = vehicleRepository;
        this.locationRepository = locationRepository;
        this.directionRepository = directionRepository;
        this.routeRepository = routeRepository;
        this.alertMessageRepository = alertMessageRepository;
        this.delayStore = delayStore;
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
    public void parse(InputStream inputStream) throws IOException {
       FeedMessage message = FeedMessage.parseFrom(inputStream);

       for (FeedEntity entity: message.getEntityList()) {
           if (entity.hasTripUpdate() && entity.getTripUpdate().hasVehicle()) {
               ensureVehicle(entity.getTripUpdate().getVehicle());
           }
           if (entity.hasAlert()) {
               saveAlert(entity.getAlert());
           }
           if (entity.hasVehicle()) {
               saveLocation(entity.getVehicle(), message.getHeader().getTimestamp());
           }
       }

       updateDelays(message);
    }

    /**
     * Rebuilds the delay of every running trip from a trip-update feed and swaps it into the DelayStore.
     * Does nothing if the feed had no trip updates at all, so a bad or empty poll never wipes the old delays.
     */
    private void updateDelays(FeedMessage feed) {
        Map<String, Integer> delays = new HashMap<>();
        boolean sawTripUpdate = false;

        for (FeedEntity entity : feed.getEntityList()) {
            if (!entity.hasTripUpdate()) continue;
            sawTripUpdate = true;

            TripUpdate update = entity.getTripUpdate();
            if (!update.getTrip().hasTripId()) continue;
            Integer delay = nextStopDelay(update);
            if (delay != null) delays.put(update.getTrip().getTripId(), delay);
        }

        if (sawTripUpdate) delayStore.replaceAll(delays);
    }

    /**
     * Delay in seconds at the trip's next stop (positive = late, negative = early), or null if there is no estimate.
     * Looks at the first stop update that actually has data: NO_DATA and SKIPPED ones are passed over. Uses the
     * departure delay, else the arrival delay. If that first real stop carries no delay value, the answer is
     * "no estimate" rather than guessing from a later stop.
     */
    private static Integer nextStopDelay(TripUpdate update) {
        for (TripUpdate.StopTimeUpdate stop : update.getStopTimeUpdateList()) {
            TripUpdate.StopTimeUpdate.ScheduleRelationship relationship = stop.getScheduleRelationship();
            if (relationship == TripUpdate.StopTimeUpdate.ScheduleRelationship.NO_DATA
                    || relationship == TripUpdate.StopTimeUpdate.ScheduleRelationship.SKIPPED) continue;

            if (stop.hasDeparture() && stop.getDeparture().hasDelay()) return stop.getDeparture().getDelay();
            if (stop.hasArrival() && stop.getArrival().hasDelay()) return stop.getArrival().getDelay();
            return null;
        }
        return null;
    }

    /** Inserts the vehicle if we haven't seen it before. Returns its id, or null if the feed gave none. */
    private String ensureVehicle(VehicleDescriptor descriptor) {
        String vehicleId = descriptor.getId();
        if (vehicleId.isEmpty()) return null;

        if (!vehicleRepository.existsById(vehicleId)) {
            Vehicle vehicle = new Vehicle();
            vehicle.setId(vehicleId);
            // licensePlate is NOT NULL: use the real plate, else the label, else the id.
            vehicle.setLicensePlate(!descriptor.getLicensePlate().isEmpty() ? descriptor.getLicensePlate()
                    : !descriptor.getLabel().isEmpty() ? descriptor.getLabel() : vehicleId);
            if (!descriptor.getLabel().isEmpty()) vehicle.setDescription(descriptor.getLabel());
            vehicleRepository.save(vehicle);
        }
        return vehicleId;
    }

    /** Saves one Location row (append-only) for a VehiclePosition. Skipped if it has no coordinates. */
    private void saveLocation(VehiclePosition position, long feedTimestamp) {
        if (!position.hasPosition()) return;
        Position pos = position.getPosition();
        TripDescriptor trip = position.getTrip();

        Location location = new Location();

        if (position.hasVehicle()) {
            String vehicleId = ensureVehicle(position.getVehicle());
            if (vehicleId != null) location.setVehicle(vehicleRepository.getReferenceById(vehicleId));
        }

        if (trip.hasTripId()) location.setTripId(trip.getTripId());

        if (trip.hasDirectionId()) {
            location.setDirectionId(trip.getDirectionId());
            // text label (for example "Northbound") from the direction table, if we have it
            if (trip.hasRouteId()) {
                directionRepository.findById(new DirectionId(trip.getRouteId(), trip.getDirectionId()))
                        .ifPresent(d -> location.setDirection(d.getDirectionName()));
            }
        }

        if (trip.hasRouteId()) {
            // null if the route isn't in our table yet (the FK would otherwise reject the row)
            Route route = routeRepository.findById(trip.getRouteId()).orElse(null);
            location.setRoute(route);
        }

        // epoch seconds; fall back to the feed header time if the vehicle gave none
        location.setLocationTime(position.hasTimestamp() ? position.getTimestamp() : feedTimestamp);

        location.setLatitude((double) pos.getLatitude());
        location.setLongitude((double) pos.getLongitude());
        if (pos.hasBearing()) location.setBearing(pos.getBearing());
        if (pos.hasOdometer()) location.setOdometer(pos.getOdometer());
        if (pos.hasSpeed()) location.setSpeed(pos.getSpeed());
        // terminal: not part of GTFS-realtime, left null



        locationRepository.save(location);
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
