package io.github.lowvisjacket.lateagain.logic.gtfs;

import com.google.transit.realtime.GtfsRealtime.*;
import io.github.lowvisjacket.lateagain.TestcontainersConfiguration;
import io.github.lowvisjacket.lateagain.config.TransitAgencies.Agency;
import io.github.lowvisjacket.lateagain.data.repository.*;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.data.Offset.offset;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
class GTFSParserLocationDedupTest {

    private static final Agency METRO = new Agency("metro", "Metro", "Metro Transit", "", "",
            true, null, null, null, null, 0, 0, 12);

    @Autowired
    private LocationRepository locationRepository;
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private DirectionRepository directionRepository;
    @Autowired
    private RouteRepository routeRepository;
    @Autowired
    private AlertMessageRepository alertMessageRepository;
    @Autowired
    private RouteDelayRepository routeDelayRepository;

    private GTFSParser parser;

    @BeforeEach
    void setUp() {
        parser = new GTFSParser(
                vehicleRepository,
                locationRepository,
                directionRepository,
                routeRepository,
                alertMessageRepository,
                new DelayStore(routeDelayRepository),
                routeDelayRepository,
                new TripIndex());
    }

    @Test
    void repeatedPollWithSameVehicleTimestampDoesNotInsertAnotherLocation() throws Exception {
        parseVehicle("bus-1", 1_700_000_000L);
        parseVehicle("bus-1", 1_700_000_000L);

        assertThat(locationRepository.count()).isEqualTo(1);
        assertLocationStored("bus-1", 1_700_000_000L);
    }

    @Test
    void newTimestampForVehicleIsInsertedButRepeatedNewTimestampIsSkipped() throws Exception {
        parseVehicle("bus-1", 1_700_000_000L);
        parseVehicle("bus-1", 1_700_000_010L);
        parseVehicle("bus-1", 1_700_000_010L);

        assertThat(locationRepository.count()).isEqualTo(2);
        assertLocationStored("bus-1", 1_700_000_010L);
    }

    @Test
    void identicalTimestampsForDifferentVehiclesAreBothInserted() throws Exception {
        parseVehicle("bus-1", 1_700_000_000L);
        parseVehicle("bus-2", 1_700_000_000L);

        assertThat(locationRepository.count()).isEqualTo(2);
        assertLocationStored("bus-1", 1_700_000_000L);
        assertLocationStored("bus-2", 1_700_000_000L);
    }

    private void parseVehicle(String vehicleId, long locationTime) throws Exception {
        FeedMessage feed = FeedMessage.newBuilder()
                .setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(locationTime))
                .addEntity(FeedEntity.newBuilder().setId("entity-" + vehicleId).setVehicle(VehiclePosition.newBuilder()
                        .setTrip(TripDescriptor.newBuilder()
                                .setTripId("trip-" + vehicleId)
                                .setRouteId("route-" + vehicleId))
                        .setVehicle(VehicleDescriptor.newBuilder()
                                .setId(vehicleId)
                                .setLabel("Bus " + vehicleId)
                                .setLicensePlate("PLATE-" + vehicleId))
                        .setTimestamp(locationTime)
                        .setPosition(Position.newBuilder().setLatitude(44.9f).setLongitude(-93.2f))))
                .build();
        parser.parse(new ByteArrayInputStream(feed.toByteArray()), METRO);
    }

    private void assertLocationStored(String vehicleId, long locationTime) {
        assertThat(locationRepository.findAll())
                .filteredOn(location -> location.getVehicle() != null
                        && vehicleId.equals(location.getVehicle().getId())
                        && locationTime == location.getLocationTime())
                .singleElement()
                .satisfies(location -> {
                    assertThat(location.getId()).isNotNull();
                    assertThat(location.getVehicle()).isNotNull();
                    assertThat(location.getVehicle().getId()).isEqualTo(vehicleId);
                    assertThat(location.getTripId()).isEqualTo("trip-" + vehicleId);
                    assertThat(location.getLocationTime()).isEqualTo(locationTime);
                    assertThat(location.getLatitude()).isCloseTo(44.9, offset(0.0001));
                    assertThat(location.getLongitude()).isCloseTo(-93.2, offset(0.0001));
                    assertThat(location.getFeed()).isEqualTo("metro");
                });
    }
}
