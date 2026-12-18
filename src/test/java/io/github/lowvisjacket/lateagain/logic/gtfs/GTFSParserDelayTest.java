package io.github.lowvisjacket.lateagain.logic.gtfs;

import com.google.transit.realtime.GtfsRealtime.*;
import io.github.lowvisjacket.lateagain.config.TransitAgencies.Agency;
import io.github.lowvisjacket.lateagain.data.entity.Location;
import io.github.lowvisjacket.lateagain.data.entity.Route;
import io.github.lowvisjacket.lateagain.data.entity.RouteDelay;
import io.github.lowvisjacket.lateagain.data.entity.Vehicle;
import io.github.lowvisjacket.lateagain.data.repository.*;
import io.github.lowvisjacket.lateagain.logic.service.DelayStore;
import io.github.lowvisjacket.lateagain.logic.util.TransitConstants;
import org.junit.jupiter.api.Test;

import org.mockito.ArgumentCaptor;

import java.io.ByteArrayInputStream;
import java.util.Arrays;
import java.util.List;
import java.io.InputStream;
import java.util.Map;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Tests how GTFSParser turns trip-update feeds into delays in the DelayStore (pure unit test, no database). */
class GTFSParserDelayTest {

    private final LocationRepository locations = mock(LocationRepository.class);
    private final DelayStore delays = new DelayStore(mock(RouteDelayRepository.class));
    private final RouteDelayRepository history = mock(RouteDelayRepository.class);
    private final TripIndex trips = new TripIndex();
    private final VehicleRepository vehicles = mock(VehicleRepository.class);
    private final RouteRepository routes = mock(RouteRepository.class);
    private final GTFSParser parser = new GTFSParser(vehicles, locations,
            mock(DirectionRepository.class), routes, mock(AlertMessageRepository.class), delays,
            history, trips);

    static final Agency METRO = agency("metro", "");
    static final Agency RPT = agency("rpt", "rpt:");

    private static Agency agency(String id, String prefix) {
        return new Agency(id, id, id, id, prefix, false, null, null, null, null, 0, 0, 12);
    }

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
        parser.parse(stream(vehicleFeed), METRO);       // the cron parses each feed on its own
        parser.parse(stream(tripUpdateFeed), METRO);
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
        delays.replaceAll("metro", Map.of("keep", 45));

        parse(feed(), feed());   // empty trip-update feed

        assertThat(delays.getDelay("keep")).isEqualTo(45);
    }

    // --- vehicle positions must still work ---

    @Test
    void vehiclePositionsAreSavedEvenWhenTheStoreHasNoDelayForTheirTrip() throws Exception {
        parse(feed().addEntity(vehiclePosition("v1", "tripWithoutDelay")), feed());

        verify(locations).insertIfNotExists(any());
    }

    @Test
    void zeroZeroPositionIsStoredAsUnknown() throws Exception {
        FeedEntity noFix = FeedEntity.newBuilder().setId("v1").setVehicle(VehiclePosition.newBuilder()
                .setTrip(TripDescriptor.newBuilder().setTripId("t"))
                .setPosition(Position.newBuilder().setLatitude(0f).setLongitude(0f))).build();
        parse(feed().addEntity(noFix), feed());

        ArgumentCaptor<io.github.lowvisjacket.lateagain.data.entity.Location> saved =
                ArgumentCaptor.forClass(io.github.lowvisjacket.lateagain.data.entity.Location.class);
        verify(locations).insertIfNotExists(saved.capture());
        assertThat(saved.getValue().getLatitude()).isNull();
        assertThat(saved.getValue().getLongitude()).isNull();
        assertThat(saved.getValue().getTripId()).isEqualTo("t");   // the rest of the report is still kept
    }

    @Test
    void aRealPositionKeepsItsCoordinates() throws Exception {
        parse(feed().addEntity(vehiclePosition("v1", "t")), feed());

        ArgumentCaptor<io.github.lowvisjacket.lateagain.data.entity.Location> saved =
                ArgumentCaptor.forClass(io.github.lowvisjacket.lateagain.data.entity.Location.class);
        verify(locations).insertIfNotExists(saved.capture());
        assertThat(saved.getValue().getLatitude()).isEqualTo(44.9, org.assertj.core.data.Offset.offset(1e-4));
    }

    @Test
    void savingVehiclePositionsDoesNotChangeTheStoredDelays() throws Exception {
        delays.replaceAll("metro", Map.of("a", 60, "b", 120));

        parse(feed().addEntity(vehiclePosition("v1", "a")), feed());

        assertThat(delays.getDelay("a")).isEqualTo(60);
        assertThat(delays.getDelay("b")).isEqualTo(120);
    }

    // --- delay history (route_delay samples) ---

    /** Only trips with a live vehicle are sampled: reports one for each of these (prefixed) trip ids. */
    private void liveVehicles(Agency agency, String... tripIds) {
        List<VehiclePositionView> views = Arrays.stream(tripIds).map(tripId -> {
            VehiclePositionView view = mock(VehiclePositionView.class);
            when(view.getTripId()).thenReturn(tripId);
            return view;
        }).toList();
        when(locations.findLatestPerVehicle(anyLong(), eq(agency.id()), isNull())).thenReturn(views);
    }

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
        liveVehicles(METRO, "t1", "t2");
        parser.parse(stream(feedAt(1_700_000_000L)
                .addEntity(routedTripUpdate("1", "t1", "10", 1, scheduled(5).setStopId("19337").setDeparture(delay(180))))
                .addEntity(routedTripUpdate("2", "t2", "5", 0, scheduled(2).setStopId("100").setArrival(delay(-60))))), METRO);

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
        liveVehicles(METRO, "noData", "noRoute", "ok");
        parser.parse(stream(feedAt(1_700_000_000L)
                .addEntity(routedTripUpdate("1", "noData", "10", 0,
                        stop(1, TripUpdate.StopTimeUpdate.ScheduleRelationship.NO_DATA)))
                .addEntity(tripUpdate("2", "noRoute", scheduled(1).setDeparture(delay(60))))   // no route id
                .addEntity(routedTripUpdate("3", "ok", "10", 0, scheduled(1).setDeparture(delay(30))))), METRO);

        assertThat(savedSamples()).extracting(RouteDelay::getTripId).containsExactly("ok");
        assertThat(delays.getDelay("noRoute")).isEqualTo(60);   // still shown live, just not in the history
    }

    @Test
    void savesAtMostOncePerMinuteOfFeedTime() throws Exception {
        liveVehicles(METRO, "t1");
        FeedEntity trip = routedTripUpdate("1", "t1", "10", 0, scheduled(1).setDeparture(delay(60)));

        parser.parse(stream(feedAt(1_700_000_000L).addEntity(trip)), METRO);   // saved
        parser.parse(stream(feedAt(1_700_000_010L).addEntity(trip)), METRO);   // +10 s: skipped
        parser.parse(stream(feedAt(1_700_000_059L).addEntity(trip)), METRO);   // +59 s: skipped
        verify(history, times(1)).saveAll(anyList());

        parser.parse(stream(feedAt(1_700_000_060L).addEntity(trip)), METRO);   // +60 s: saved again
        verify(history, times(2)).saveAll(anyList());
    }

    @Test
    void aFailedSaveDoesNotBreakTheLiveDelaysAndIsRetriedNextPoll() throws Exception {
        liveVehicles(METRO, "t1");
        FeedEntity trip = routedTripUpdate("1", "t1", "10", 0, scheduled(1).setDeparture(delay(60)));
        doThrow(new RuntimeException("db down")).when(history).saveAll(anyList());

        parser.parse(stream(feedAt(1_700_000_000L).addEntity(trip)), METRO);

        assertThat(delays.getDelay("t1")).isEqualTo(60);   // live view unaffected

        parser.parse(stream(feedAt(1_700_000_010L).addEntity(trip)), METRO);   // only 10 s later, but the last save failed
        verify(history, times(2)).saveAll(anyList());
    }

    @Test
    void feedsWithoutTripUpdatesSaveNoHistory() throws Exception {
        parser.parse(stream(feedAt(1_700_000_000L).addEntity(vehiclePosition("v1", "t1"))), METRO);

        verify(history, never()).saveAll(anyList());
    }

    @Test
    void onlySamplesTripsThatHaveALiveVehicle() throws Exception {
        liveVehicles(METRO, "running");

        parser.parse(stream(feedAt(1_700_000_000L)
                .addEntity(routedTripUpdate("1", "running", "10", 0, scheduled(1).setDeparture(delay(60))))
                .addEntity(routedTripUpdate("2", "noVehicle", "20", 0, scheduled(1).setDeparture(delay(0))))), METRO);

        assertThat(savedSamples()).extracting(RouteDelay::getTripId).containsExactly("running");
        assertThat(delays.getDelay("noVehicle")).isZero();   // the live view is not filtered
        verify(locations).findLatestPerVehicle(1_700_000_000L - TransitConstants.LIVE_SECONDS, "metro", null);
    }

    // --- other agencies: Rochester sends trip ids only, and every id gets the agency's prefix ---

    @Test
    void anotherAgencysTripUpdateGetsItsRouteFromTheScheduleAndPrefixedIds() throws Exception {
        liveVehicles(RPT, "rpt:t1");
        trips.replace("rpt", Map.of("rpt:t1", new TripIndex.Trip("rpt:413", 1)));

        parser.parse(stream(feedAt(1_700_000_000L)
                .addEntity(tripUpdate("1", "t1", scheduled(5).setStopId("0:4039").setDeparture(delay(120))))), RPT);

        assertThat(delays.getDelay("rpt:t1")).isEqualTo(120);
        assertThat(delays.getDelay("t1")).isNull();
        assertThat(savedSamples()).singleElement().satisfies(sample -> {
            assertThat(sample.getRouteId()).isEqualTo("rpt:413");
            assertThat(sample.getDirectionId()).isEqualTo(1);
            assertThat(sample.getTripId()).isEqualTo("rpt:t1");
            assertThat(sample.getStopId()).isEqualTo("rpt:0:4039");
            assertThat(sample.getFeed()).isEqualTo("rpt");
        });
    }

    @Test
    void anotherAgencysVehicleIsSavedWithPrefixedIdsItsFeedAndTheScheduledRoute() throws Exception {
        trips.replace("rpt", Map.of("rpt:t1", new TripIndex.Trip("rpt:413", 0)));
        Route route = Route.builder().id("rpt:413").routeLabel("413").feed("rpt").build();
        when(routes.findById("rpt:413")).thenReturn(Optional.of(route));
        FeedEntity bus = FeedEntity.newBuilder().setId("1").setVehicle(VehiclePosition.newBuilder()
                .setVehicle(VehicleDescriptor.newBuilder().setId("307").setLabel("307"))
                .setTrip(TripDescriptor.newBuilder().setTripId("t1"))
                .setPosition(Position.newBuilder().setLatitude(44.02f).setLongitude(-92.47f))).build();

        parser.parse(stream(feed().addEntity(bus)), RPT);

        ArgumentCaptor<Vehicle> vehicle = ArgumentCaptor.forClass(Vehicle.class);
        verify(vehicles).save(vehicle.capture());
        assertThat(vehicle.getValue().getId()).isEqualTo("rpt:307");
        assertThat(vehicle.getValue().getLicensePlate()).isEqualTo("307");   // shown to people, so unprefixed

        ArgumentCaptor<Location> saved = ArgumentCaptor.forClass(Location.class);
        verify(locations).insertIfNotExists(saved.capture());
        assertThat(saved.getValue().getFeed()).isEqualTo("rpt");
        assertThat(saved.getValue().getTripId()).isEqualTo("rpt:t1");
        assertThat(saved.getValue().getDirectionId()).isEqualTo(0);
        assertThat(saved.getValue().getRoute()).isSameAs(route);
    }

    @Test
    void oneAgencysTripUpdatesLeaveTheOtherAgencysDelaysAlone() throws Exception {
        parser.parse(stream(feed().addEntity(tripUpdate("1", "m1", scheduled(1).setDeparture(delay(60))))), METRO);
        parser.parse(stream(feed().addEntity(tripUpdate("1", "r1", scheduled(1).setDeparture(delay(90))))), RPT);

        assertThat(delays.getDelay("m1")).isEqualTo(60);
        assertThat(delays.getDelay("rpt:r1")).isEqualTo(90);
    }

    @Test
    void historyIsThrottledPerAgency() throws Exception {
        liveVehicles(METRO, "t1");
        liveVehicles(RPT, "rpt:t1");
        parser.parse(stream(feedAt(1_700_000_000L)
                .addEntity(routedTripUpdate("1", "t1", "10", 0, scheduled(1).setDeparture(delay(60))))), METRO);
        parser.parse(stream(feedAt(1_700_000_010L)      // only 10 s later, but a different agency
                .addEntity(routedTripUpdate("1", "t1", "10", 0, scheduled(1).setDeparture(delay(60))))), RPT);

        verify(history, times(2)).saveAll(anyList());
    }

    // --- Rochester gives predicted times only: the delay is worked out from its timetable ---

    private static final ZoneId CHICAGO = ZoneId.of("America/Chicago");

    /** Epoch seconds of a local clock time in Rochester. */
    private static long at(String day, String time) {
        return LocalDate.parse(day).atTime(LocalTime.parse(time)).atZone(CHICAGO).toEpochSecond();
    }

    private static TripUpdate.StopTimeEvent time(long epochSeconds) {
        return TripUpdate.StopTimeEvent.newBuilder().setTime(epochSeconds).setUncertainty(120).build();
    }

    /** Trip rpt:t1 on route rpt:26: stop 1 at 19:45, stop 2 at 19:50. */
    private void timetable(int firstDeparture) {
        trips.replace("rpt", Map.of("rpt:t1", new TripIndex.Trip("rpt:26", 0)), Map.of("rpt:t1", List.of(
                new TripIndex.ScheduledStop(1, "rpt:0:4099", firstDeparture, firstDeparture),
                new TripIndex.ScheduledStop(2, "rpt:0:3069", firstDeparture + 300, firstDeparture + 300))), CHICAGO);
    }

    private void parseRochester(TripUpdate.StopTimeUpdate.Builder stop) throws Exception {
        parser.parse(stream(feedAt(1_700_000_000L).addEntity(tripUpdate("1", "t1", stop))), RPT);
    }

    @Test
    void anotherAgencysDelayIsWorkedOutFromThePredictedTimeAndTheTimetable() throws Exception {
        liveVehicles(RPT, "rpt:t1");
        timetable(19 * 3600 + 45 * 60);

        parseRochester(scheduled(2).setStopId("0:3069").setDeparture(time(at("2026-12-07", "19:53:00"))));

        assertThat(delays.getDelay("rpt:t1")).isEqualTo(180);   // due 19:50, leaving 19:53
        assertThat(savedSamples()).singleElement().satisfies(sample -> {
            assertThat(sample.getDelaySeconds()).isEqualTo(180);
            assertThat(sample.getRouteId()).isEqualTo("rpt:26");
        });
    }

    @Test
    void anEarlyBusGetsANegativeWorkedOutDelay() throws Exception {
        timetable(19 * 3600 + 45 * 60);

        parseRochester(scheduled(1).setArrival(time(at("2026-12-07", "19:44:00"))));

        assertThat(delays.getDelay("rpt:t1")).isEqualTo(-60);
    }

    @Test
    void aTripThatStartedBeforeMidnightIsMatchedToThePreviousDay() throws Exception {
        timetable(23 * 3600 + 50 * 60);   // stop 2 due 23:55

        parseRochester(scheduled(2).setDeparture(time(at("2026-12-08", "00:02:00"))));

        assertThat(delays.getDelay("rpt:t1")).isEqualTo(420);
    }

    @Test
    void theTripsStartDateIsUsedWhenTheFeedSendsIt() throws Exception {
        timetable(19 * 3600 + 45 * 60);
        TripUpdate.Builder update = TripUpdate.newBuilder()
                .setTrip(TripDescriptor.newBuilder().setTripId("t1").setStartDate("20261207"))
                .addStopTimeUpdate(scheduled(1).setDeparture(time(at("2026-12-07", "19:46:00"))));

        parser.parse(stream(feedAt(1_700_000_000L)
                .addEntity(FeedEntity.newBuilder().setId("1").setTripUpdate(update))), RPT);

        assertThat(delays.getDelay("rpt:t1")).isEqualTo(60);
    }

    @Test
    void theStopIsFoundByItsIdWhenTheSequenceIsMissing() throws Exception {
        timetable(19 * 3600 + 45 * 60);

        parseRochester(TripUpdate.StopTimeUpdate.newBuilder().setStopId("0:3069")
                .setDeparture(time(at("2026-12-07", "19:51:00"))));

        assertThat(delays.getDelay("rpt:t1")).isEqualTo(60);
    }

    @Test
    void noTimetableOrAnImpossibleDelayMeansNoEstimate() throws Exception {
        trips.replace("rpt", Map.of());   // routes only, no timetable
        parseRochester(scheduled(1).setDeparture(time(at("2026-12-07", "19:46:00"))));
        assertThat(delays.getDelay("rpt:t1")).isNull();

        timetable(8 * 3600);              // due at 08:00, predicted in the evening: the wrong trip or day
        parseRochester(scheduled(1).setDeparture(time(at("2026-12-07", "19:46:00"))));
        assertThat(delays.getDelay("rpt:t1")).isNull();
    }
}
