package io.github.lowvisjacket.lateagain.logic.gtfs;

import com.google.transit.realtime.GtfsRealtime.*;
import io.github.lowvisjacket.lateagain.data.entity.RouteDelay;
import io.github.lowvisjacket.lateagain.data.repository.*;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.io.InputStream;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/** Tests how GTFSParser turns trip-update feeds into delays in the DelayStore (pure unit test, no database). */
class GTFSParserDelayTest {

    private final LocationRepository locations = mock(LocationRepository.class);
    private final DelayStore delays = new DelayStore(mock(RouteDelayRepository.class));
    private final RouteDelayRepository history = mock(RouteDelayRepository.class);
    private final GTFSParser parser = new GTFSParser(mock(VehicleRepository.class), locations,
            mock(DirectionRepository.class), mock(RouteRepository.class), mock(AlertMessageRepository.class), delays,
            history);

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
    void zeroZeroPositionIsStoredAsUnknown() throws Exception {
        FeedEntity noFix = FeedEntity.newBuilder().setId("v1").setVehicle(VehiclePosition.newBuilder()
                .setTrip(TripDescriptor.newBuilder().setTripId("t"))
                .setPosition(Position.newBuilder().setLatitude(0f).setLongitude(0f))).build();
        parse(feed().addEntity(noFix), feed());

        ArgumentCaptor<io.github.lowvisjacket.lateagain.data.entity.Location> saved =
                ArgumentCaptor.forClass(io.github.lowvisjacket.lateagain.data.entity.Location.class);
        verify(locations).save(saved.capture());
        assertThat(saved.getValue().getLatitude()).isNull();
        assertThat(saved.getValue().getLongitude()).isNull();
        assertThat(saved.getValue().getTripId()).isEqualTo("t");   // the rest of the report is still kept
    }

    @Test
    void aRealPositionKeepsItsCoordinates() throws Exception {
        parse(feed().addEntity(vehiclePosition("v1", "t")), feed());

        ArgumentCaptor<io.github.lowvisjacket.lateagain.data.entity.Location> saved =
                ArgumentCaptor.forClass(io.github.lowvisjacket.lateagain.data.entity.Location.class);
        verify(locations).save(saved.capture());
        assertThat(saved.getValue().getLatitude()).isEqualTo(44.9, org.assertj.core.data.Offset.offset(1e-4));
    }

    @Test
    void savingVehiclePositionsDoesNotChangeTheStoredDelays() throws Exception {
        delays.replaceAll(Map.of("a", 60, "b", 120));

        parse(feed().addEntity(vehiclePosition("v1", "a")), feed());

        assertThat(delays.getDelay("a")).isEqualTo(60);
        assertThat(delays.getDelay("b")).isEqualTo(120);
    }

    // --- delay history (route_delay samples) ---

    private static FeedMessage.Builder feedAt(long timestamp) {
        return FeedMessage.newBuilder()
                .setHeader(FeedHeader.newBuilder().setGtfsRealtimeVersion("2.0").setTimestamp(timestamp));
    }

    private static FeedEntity routedTripUpdate(String id, String tripId, String routeId, int directionId,
                                               TripUpdate.StopTimeUpdate.Builder... stops) {
        TripUpdate.Builder t = TripUpdate.newBuilder().setTrip(TripDescriptor.newBuilder()
                .setTripId(tripId).setRouteId(routeId).setDirectionId(directionId));
        for (TripUpdate.StopTimeUpdate.Builder s : stops) t.addStopTimeUpdate(s);
        return FeedEntity.newBuilder().setId(id).setTripUpdate(t).build();
    }

    @SuppressWarnings("unchecked")
    private List<RouteDelay> savedSamples() {
        ArgumentCaptor<List<RouteDelay>> captor = ArgumentCaptor.forClass(List.class);
        verify(history).saveAll(captor.capture());
        return captor.getValue();
    }

    @Test
    void savesOneSamplePerTripWithRouteDirectionStopAndFeedTime() throws Exception {
        parser.parse(stream(feedAt(1_700_000_000L)
                .addEntity(routedTripUpdate("1", "t1", "10", 1, scheduled(5).setStopId("19337").setDeparture(delay(180))))
                .addEntity(routedTripUpdate("2", "t2", "5", 0, scheduled(2).setStopId("100").setArrival(delay(-60))))));

        assertThat(savedSamples()).hasSize(2).satisfiesExactlyInAnyOrder(
                a -> {
                    assertThat(a.getRouteId()).isEqualTo("10");
                    assertThat(a.getTripId()).isEqualTo("t1");
                    assertThat(a.getDirectionId()).isEqualTo(1);
                    assertThat(a.getStopId()).isEqualTo("19337");
                    assertThat(a.getDelaySeconds()).isEqualTo(180);
                    assertThat(a.getSampledAt()).isEqualTo(java.time.Instant.ofEpochSecond(1_700_000_000L));
                },
                b -> {
                    assertThat(b.getRouteId()).isEqualTo("5");
                    assertThat(b.getDelaySeconds()).isEqualTo(-60);
                });
    }

    @Test
    void doesNotSampleTripsWithNoEstimateOrNoRoute() throws Exception {
        parser.parse(stream(feedAt(1_700_000_000L)
                .addEntity(routedTripUpdate("1", "noData", "10", 0,
                        stop(1, TripUpdate.StopTimeUpdate.ScheduleRelationship.NO_DATA)))
                .addEntity(tripUpdate("2", "noRoute", scheduled(1).setDeparture(delay(60))))   // no route id
                .addEntity(routedTripUpdate("3", "ok", "10", 0, scheduled(1).setDeparture(delay(30))))));

        assertThat(savedSamples()).extracting(RouteDelay::getTripId).containsExactly("ok");
        assertThat(delays.getDelay("noRoute")).isEqualTo(60);   // still shown live, just not in the history
    }

    @Test
    void savesAtMostOncePerMinuteOfFeedTime() throws Exception {
        FeedEntity trip = routedTripUpdate("1", "t1", "10", 0, scheduled(1).setDeparture(delay(60)));

        parser.parse(stream(feedAt(1_700_000_000L).addEntity(trip)));   // saved
        parser.parse(stream(feedAt(1_700_000_010L).addEntity(trip)));   // +10 s: skipped
        parser.parse(stream(feedAt(1_700_000_059L).addEntity(trip)));   // +59 s: skipped
        verify(history, times(1)).saveAll(anyList());

        parser.parse(stream(feedAt(1_700_000_060L).addEntity(trip)));   // +60 s: saved again
        verify(history, times(2)).saveAll(anyList());
    }

    @Test
    void aFailedSaveDoesNotBreakTheLiveDelaysAndIsRetriedNextPoll() throws Exception {
        FeedEntity trip = routedTripUpdate("1", "t1", "10", 0, scheduled(1).setDeparture(delay(60)));
        doThrow(new RuntimeException("db down")).when(history).saveAll(anyList());

        parser.parse(stream(feedAt(1_700_000_000L).addEntity(trip)));

        assertThat(delays.getDelay("t1")).isEqualTo(60);   // live view unaffected

        parser.parse(stream(feedAt(1_700_000_010L).addEntity(trip)));   // only 10 s later, but the last save failed
        verify(history, times(2)).saveAll(anyList());
    }

    @Test
    void feedsWithoutTripUpdatesSaveNoHistory() throws Exception {
        parser.parse(stream(feedAt(1_700_000_000L).addEntity(vehiclePosition("v1", "t1"))));

        verify(history, never()).saveAll(anyList());
    }
}
