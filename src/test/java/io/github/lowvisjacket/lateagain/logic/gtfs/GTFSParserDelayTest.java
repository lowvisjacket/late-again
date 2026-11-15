package io.github.lowvisjacket.lateagain.logic.gtfs;

import com.google.transit.realtime.GtfsRealtime.*;
import io.github.lowvisjacket.lateagain.data.repository.*;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Tests how GTFSParser turns trip-update feeds into delays in the DelayStore (pure unit test, no database). */
class GTFSParserDelayTest {

    private final LocationRepository locations = mock(LocationRepository.class);
    private final DelayStore delays = new DelayStore();
    private final GTFSParser parser = new GTFSParser(mock(VehicleRepository.class), locations,
            mock(DirectionRepository.class), mock(RouteRepository.class), mock(AlertMessageRepository.class), delays);

    // --- feed builders ---

    private static FeedMessage.Builder feed() {
        return FeedMessage.newBuilder().setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(1_700_000_000L));
    }

    private static InputStream stream(FeedMessage.Builder f) {
        return new ByteArrayInputStream(f.build().toByteArray());
    }

    private static TripUpdate.StopTimeUpdate.Builder stop(int seq, TripUpdate.StopTimeUpdate.ScheduleRelationship rel) {
        return TripUpdate.StopTimeUpdate.newBuilder().setStopSequence(seq).setScheduleRelationship(rel);
    }

    private static TripUpdate.StopTimeUpdate.Builder scheduled(int seq) {
        return stop(seq, TripUpdate.StopTimeUpdate.ScheduleRelationship.SCHEDULED);
    }

    private static TripUpdate.StopTimeEvent delay(int seconds) {
        return TripUpdate.StopTimeEvent.newBuilder().setDelay(seconds).build();
    }

    private static FeedEntity tripUpdate(String id, String tripId, TripUpdate.StopTimeUpdate.Builder... stops) {
        TripUpdate.Builder t = TripUpdate.newBuilder().setTrip(TripDescriptor.newBuilder().setTripId(tripId));
        for (TripUpdate.StopTimeUpdate.Builder s : stops) t.addStopTimeUpdate(s);
        return FeedEntity.newBuilder().setId(id).setTripUpdate(t).build();
    }

    private static FeedEntity vehiclePosition(String id, String tripId) {
        return FeedEntity.newBuilder().setId(id).setVehicle(VehiclePosition.newBuilder()
                .setTrip(TripDescriptor.newBuilder().setTripId(tripId))
                .setPosition(Position.newBuilder().setLatitude(44.9f).setLongitude(-93.2f))).build();
    }

    private void parse(FeedMessage.Builder vehicleFeed, FeedMessage.Builder tripUpdateFeed) throws Exception {
        parser.parse(stream(vehicleFeed));       // the cron parses each feed on its own
        parser.parse(stream(tripUpdateFeed));
    }

    // --- delay extraction ---

    @Test
    void usesTheDepartureDelayOfTheNextStop() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1", scheduled(5).setDeparture(delay(180)))));

        assertThat(delays.getDelay("t1")).isEqualTo(180);
    }

    @Test
    void fallsBackToArrivalDelayWhenThereIsNoDepartureDelay() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1", scheduled(5).setArrival(delay(-90)))));

        assertThat(delays.getDelay("t1")).isEqualTo(-90);
    }

    @Test
    void departureDelayWinsOverArrivalDelay() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1", scheduled(5).setArrival(delay(10)).setDeparture(delay(60)))));

        assertThat(delays.getDelay("t1")).isEqualTo(60);
    }

    @Test
    void zeroDelayIsStoredAsOnTimeNotMissing() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1", scheduled(5).setDeparture(delay(0)))));

        assertThat(delays.getDelay("t1")).isZero();
    }

    @Test
    void usesTheFirstStopUpdateNotALaterOne() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1",
                scheduled(5).setDeparture(delay(60)), scheduled(6).setDeparture(delay(600)))));

        assertThat(delays.getDelay("t1")).isEqualTo(60);
    }

    @Test
    void skipsNoDataAndSkippedStopsAndUsesTheNextRealOne() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1",
                stop(1, TripUpdate.StopTimeUpdate.ScheduleRelationship.NO_DATA),
                stop(2, TripUpdate.StopTimeUpdate.ScheduleRelationship.SKIPPED).setDeparture(delay(999)),
                scheduled(3).setDeparture(delay(120)))));

        assertThat(delays.getDelay("t1")).isEqualTo(120);
    }

    @Test
    void tripWithOnlyNoDataHasNoEstimate() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1",
                stop(1, TripUpdate.StopTimeUpdate.ScheduleRelationship.NO_DATA))));

        assertThat(delays.getDelay("t1")).isNull();
    }

    @Test
    void stopUpdateWithTimeButNoDelayHasNoEstimate() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1",
                scheduled(5).setDeparture(TripUpdate.StopTimeEvent.newBuilder().setTime(1_700_000_500L)))));

        assertThat(delays.getDelay("t1")).isNull();
    }

    @Test
    void tripUpdateWithNoStopUpdatesHasNoEstimate() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "t1")));

        assertThat(delays.getDelay("t1")).isNull();
    }

    // --- replacing the store ---

    @Test
    void eachTripUpdateFeedReplacesThePreviousDelays() throws Exception {
        parse(feed(), feed().addEntity(tripUpdate("1", "old", scheduled(1).setDeparture(delay(60)))));
        parse(feed(), feed().addEntity(tripUpdate("1", "new", scheduled(1).setDeparture(delay(30)))));

        assertThat(delays.getDelay("old")).isNull();
        assertThat(delays.getDelay("new")).isEqualTo(30);
    }

    @Test
    void aFeedWithNoTripUpdatesDoesNotWipeTheStore() throws Exception {
        delays.replaceAll(Map.of("keep", 45));

        parse(feed(), feed());   // empty trip-update feed

        assertThat(delays.getDelay("keep")).isEqualTo(45);
    }

    // --- vehicle positions must still work ---

    @Test
    void vehiclePositionsAreSavedEvenWhenTheStoreHasNoDelayForTheirTrip() throws Exception {
        parse(feed().addEntity(vehiclePosition("v1", "tripWithoutDelay")), feed());

        verify(locations).save(any());
    }

    @Test
    void savingVehiclePositionsDoesNotChangeTheStoredDelays() throws Exception {
        delays.replaceAll(Map.of("a", 60, "b", 120));

        parse(feed().addEntity(vehiclePosition("v1", "a")), feed());

        assertThat(delays.getDelay("a")).isEqualTo(60);
        assertThat(delays.getDelay("b")).isEqualTo(120);
    }
}
