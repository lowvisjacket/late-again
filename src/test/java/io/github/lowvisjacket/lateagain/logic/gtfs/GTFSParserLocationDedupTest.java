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
import org.springframework.jdbc.core.JdbcTemplate;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;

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
    @Autowired
    private JdbcTemplate jdbcTemplate;

    private GTFSParser parser;

    @BeforeEach
    void setUp() {
        jdbcTemplate.execute("""
                CREATE UNIQUE INDEX IF NOT EXISTS test_location_vehicle_time_unique
                ON location(vehicle_id, location_time)
                """);
        jdbcTemplate.execute("ALTER TABLE location ALTER COLUMN id SET DEFAULT gen_random_uuid()");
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
    }

    @Test
    void newTimestampForVehicleIsInsertedButRepeatedNewTimestampIsSkipped() throws Exception {
        parseVehicle("bus-1", 1_700_000_000L);
        parseVehicle("bus-1", 1_700_000_010L);
        parseVehicle("bus-1", 1_700_000_010L);

        assertThat(locationRepository.count()).isEqualTo(2);
    }

    @Test
    void identicalTimestampsForDifferentVehiclesAreBothInserted() throws Exception {
        parseVehicle("bus-1", 1_700_000_000L);
        parseVehicle("bus-2", 1_700_000_000L);

        assertThat(locationRepository.count()).isEqualTo(2);
    }

    private void parseVehicle(String vehicleId, long locationTime) throws Exception {
        FeedMessage feed = FeedMessage.newBuilder()
                .setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(locationTime))
                .addEntity(FeedEntity.newBuilder().setId(vehicleId).setVehicle(VehiclePosition.newBuilder()
                        .setVehicle(VehicleDescriptor.newBuilder().setId(vehicleId))
                        .setTimestamp(locationTime)
                        .setPosition(Position.newBuilder().setLatitude(44.9f).setLongitude(-93.2f))))
                .build();
        parser.parse(new ByteArrayInputStream(feed.toByteArray()), METRO);
    }
}
