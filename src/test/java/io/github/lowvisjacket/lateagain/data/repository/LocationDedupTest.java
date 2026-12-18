package io.github.lowvisjacket.lateagain.data.repository;

import com.google.transit.realtime.GtfsRealtime.*;
import io.github.lowvisjacket.lateagain.config.TransitAgencies.Agency;
import io.github.lowvisjacket.lateagain.data.entity.Location;
import io.github.lowvisjacket.lateagain.data.entity.Vehicle;
import io.github.lowvisjacket.lateagain.logic.gtfs.GTFSParser;
import io.github.lowvisjacket.lateagain.logic.gtfs.TripIndex;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.io.ByteArrayInputStream;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

/**
 * A vehicle's position is stored once per {@code location_time}. When a feed repeats a report (a poll that returns
 * the same data, or a feed that has frozen) the repeat must be skipped, not stored again.
 * <p>
 * Runs against real Postgres, because the skip is done by the database ({@code ON CONFLICT DO NOTHING}) and only
 * works if the schema really has a unique constraint to conflict with. A mocked repository cannot show that.
 */
class LocationDedupTest extends RepositoryTestBase {

    private static final long T0 = 1_700_000_000L;
    private static final Agency METRO = new Agency("metro", "Metro", "Metro Transit", "", "",
            true, null, null, null, null, 0, 0, 12);

    @Autowired private LocationRepository locations;

    private Vehicle bus1;
    private Vehicle bus2;

    @BeforeEach
    void vehicles() {
        bus1 = em.persist(vehicle("bus-1"));
        bus2 = em.persist(vehicle("bus-2"));
        em.flush();
    }

    private static Vehicle vehicle(String id) {
        return Vehicle.builder().id(id).licensePlate("PLATE-" + id).build();
    }

    private static Location report(Vehicle vehicle, long time, double latitude) {
        Location l = new Location();
        l.setVehicle(vehicle);
        l.setLocationTime(time);
        l.setLatitude(latitude);
        l.setLongitude(-93.2);
        l.setFeed("metro");
        return l;
    }

    private List<Location> stored() {
        em.clear();
        return locations.findAll();
    }

    // --- the repository on its own ---

    @Test
    void theSameVehicleAtTheSameTimeIsStoredOnce() {
        locations.insertIfNotExists(report(bus1, T0, 44.9));
        locations.insertIfNotExists(report(bus1, T0, 44.9));

        assertThat(stored()).hasSize(1);
    }

    @Test
    void theFirstReportWinsWhenALaterOneClaimsTheSameTime() {
        locations.insertIfNotExists(report(bus1, T0, 44.9));
        locations.insertIfNotExists(report(bus1, T0, 45.5));

        assertThat(stored()).singleElement()
                .satisfies(l -> assertThat(l.getLatitude()).isEqualTo(44.9, within(1e-6)));
    }

    @Test
    void aNewerReportFromTheSameVehicleIsStored() {
        locations.insertIfNotExists(report(bus1, T0, 44.9));
        locations.insertIfNotExists(report(bus1, T0 + 10, 44.91));

        assertThat(stored()).extracting(Location::getLocationTime).containsExactlyInAnyOrder(T0, T0 + 10);
    }

    @Test
    void anOlderReportFromTheSameVehicleIsStillStored() {
        // history can arrive out of order; only an exact repeat of (vehicle, time) is a duplicate
        locations.insertIfNotExists(report(bus1, T0 + 10, 44.91));
        locations.insertIfNotExists(report(bus1, T0, 44.9));

        assertThat(stored()).hasSize(2);
    }

    @Test
    void differentVehiclesAtTheSameTimeAreBothStored() {
        locations.insertIfNotExists(report(bus1, T0, 44.9));
        locations.insertIfNotExists(report(bus2, T0, 44.9));

        assertThat(stored()).extracting(l -> l.getVehicle().getId()).containsExactlyInAnyOrder("bus-1", "bus-2");
    }

    @Test
    void everyColumnOfTheReportIsWritten() {
        Location full = report(bus1, T0, 44.9);
        full.setTripId("trip-1");
        full.setDirectionId(1);
        full.setBearing(270f);
        full.setSpeed(12.5f);
        full.setOdometer(1234.5);
        locations.insertIfNotExists(full);

        assertThat(stored()).singleElement().satisfies(l -> {
            assertThat(l.getId()).isNotBlank();           // the database or the insert supplies an id
            assertThat(l.getTripId()).isEqualTo("trip-1");
            assertThat(l.getDirectionId()).isEqualTo(1);
            assertThat(l.getBearing()).isEqualTo(270f);
            assertThat(l.getSpeed()).isEqualTo(12.5f);
            assertThat(l.getOdometer()).isEqualTo(1234.5);
            assertThat(l.getFeed()).isEqualTo("metro");
        });
    }

    // --- through the parser, the way a real poll arrives ---

    @Autowired private VehicleRepository vehicleRepository;
    @Autowired private DirectionRepository directionRepository;
    @Autowired private RouteRepository routeRepository;
    @Autowired private AlertMessageRepository alertMessageRepository;
    @Autowired private RouteDelayRepository routeDelayRepository;

    private GTFSParser parser() {
        return new GTFSParser(vehicleRepository, locations, directionRepository, routeRepository,
                alertMessageRepository, new DelayStore(routeDelayRepository), routeDelayRepository, new TripIndex());
    }

    private void poll(String vehicleId, long reportTime, Float bearing) throws Exception {
        Position.Builder position = Position.newBuilder().setLatitude(44.9f).setLongitude(-93.2f);
        if (bearing != null) position.setBearing(bearing);
        FeedMessage feed = FeedMessage.newBuilder()
                .setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(reportTime))
                .addEntity(FeedEntity.newBuilder().setId("e-" + vehicleId).setVehicle(VehiclePosition.newBuilder()
                        .setTrip(TripDescriptor.newBuilder().setTripId("trip-" + vehicleId))
                        .setVehicle(VehicleDescriptor.newBuilder().setId(vehicleId).setLabel(vehicleId))
                        .setTimestamp(reportTime)
                        .setPosition(position)))
                .build();
        parser().parse(new ByteArrayInputStream(feed.toByteArray()), METRO);
    }

    @Test
    void aFrozenFeedPolledRepeatedlyAddsOneRow() throws Exception {
        for (int i = 0; i < 20; i++) poll("bus-9", T0, null);

        assertThat(stored()).hasSize(1);
    }

    @Test
    void aFeedThatMovesOnAddsARowPerNewReport() throws Exception {
        poll("bus-9", T0, null);
        poll("bus-9", T0, null);
        poll("bus-9", T0 + 10, null);
        poll("bus-9", T0 + 20, null);

        assertThat(stored()).extracting(Location::getLocationTime).containsExactlyInAnyOrder(T0, T0 + 10, T0 + 20);
    }

    @Test
    void aBearingOf360IsStoredAsZeroAndDoesNotRejectTheRow() throws Exception {
        // the database allows 0 to under 360, so this only works if the bearing is wrapped before the insert
        poll("bus-9", T0, 360f);

        assertThat(stored()).singleElement().satisfies(l -> assertThat(l.getBearing()).isEqualTo(0f));
    }
}
