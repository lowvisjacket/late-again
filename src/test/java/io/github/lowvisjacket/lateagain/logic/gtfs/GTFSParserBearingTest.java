package io.github.lowvisjacket.lateagain.logic.gtfs;

import com.google.transit.realtime.GtfsRealtime.*;
import io.github.lowvisjacket.lateagain.config.TransitAgencies.Agency;
import io.github.lowvisjacket.lateagain.data.entity.Location;
import io.github.lowvisjacket.lateagain.data.repository.*;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Tests that GTFSParser stores a vehicle's bearing (heading) as degrees in [0, 360), and as unknown when the feed
 * gives none or gives a value that is not a number. Pure unit test, no database.
 */
class GTFSParserBearingTest {

    private final LocationRepository locations = mock(LocationRepository.class);
    private final GTFSParser parser = new GTFSParser(mock(VehicleRepository.class), locations,
            mock(DirectionRepository.class), mock(RouteRepository.class), mock(AlertMessageRepository.class),
            new DelayStore(mock(RouteDelayRepository.class)), mock(RouteDelayRepository.class), new TripIndex());

    private static final Agency METRO = new Agency("metro", "metro", "metro", "metro", "", false,
            null, null, null, null, 0, 0, 12);

    /** Parses one vehicle position carrying the given bearing, or none when {@code bearing} is null. */
    private Location parseWithBearing(Float bearing) throws IOException {
        Position.Builder position = Position.newBuilder().setLatitude(44.9f).setLongitude(-93.2f);
        if (bearing != null) position.setBearing(bearing);

        FeedMessage feed = FeedMessage.newBuilder()
                .setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(1_700_000_000L))
                .addEntity(FeedEntity.newBuilder().setId("v1").setVehicle(VehiclePosition.newBuilder()
                        .setTrip(TripDescriptor.newBuilder().setTripId("t"))
                        .setPosition(position)))
                .build();
        parser.parse(new ByteArrayInputStream(feed.toByteArray()), METRO);

        ArgumentCaptor<Location> saved = ArgumentCaptor.forClass(Location.class);
        verify(locations).insertIfNotExists(saved.capture());
        return saved.getValue();
    }

    @ParameterizedTest(name = "a bearing of {0} is kept as {1}")
    @CsvSource({"0, 0", "90, 90", "180.5, 180.5", "270, 270", "359.9, 359.9"})
    void aBearingInsideTheRangeIsKept(float fed, float stored) throws Exception {
        assertThat(parseWithBearing(fed).getBearing()).isCloseTo(stored, within(1e-3f));
    }

    @ParameterizedTest(name = "a bearing of {0} wraps round to {1}")
    @CsvSource({"360, 0", "370, 10", "720, 0", "725, 5", "-10, 350", "-90, 270", "-360, 0", "-725, 355"})
    void aBearingOutsideTheRangeWrapsRoundTheCompass(float fed, float stored) throws Exception {
        assertThat(parseWithBearing(fed).getBearing()).isCloseTo(stored, within(1e-3f));
    }

    @Test
    void aTinyNegativeBearingNeverRoundsUpToExactly360() throws Exception {
        // -0.0001 + 360 is not representable as a float, so it rounds to 360.0; the heading must still come out below 360
        Float stored = parseWithBearing(-0.0001f).getBearing();
        assertThat(stored).isGreaterThanOrEqualTo(0f).isLessThan(360f);
    }

    @ParameterizedTest(name = "a bearing of {0} is stored as unknown")
    @ValueSource(floats = {Float.NaN, Float.POSITIVE_INFINITY, Float.NEGATIVE_INFINITY})
    void aBearingThatIsNotAFiniteNumberIsStoredAsUnknown(float fed) throws Exception {
        assertThat(parseWithBearing(fed).getBearing()).isNull();
    }

    @Test
    void aReportWithNoBearingIsStoredAsUnknownNotNorth() throws Exception {
        assertThat(parseWithBearing(null).getBearing()).isNull();
    }

    @Test
    void theRestOfTheReportIsKeptWhenTheBearingIsBad() throws Exception {
        Location saved = parseWithBearing(Float.NaN);
        assertThat(saved.getTripId()).isEqualTo("t");
        assertThat(saved.getLatitude()).isEqualTo(44.9, within(1e-4));
    }
}
