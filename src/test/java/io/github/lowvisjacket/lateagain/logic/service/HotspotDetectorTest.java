package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.entity.Stop;
import io.github.lowvisjacket.lateagain.data.repository.StopRepository;
import io.github.lowvisjacket.lateagain.data.repository.VehiclePositionView;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class HotspotDetectorTest {

    record V(String vehicleId, String routeId, String tripId, Integer directionId,
             Double latitude, Double longitude, Long time) implements VehiclePositionView {
        public String getVehicleId() { return vehicleId; }
        public String getRouteId() { return routeId; }
        public String getTripId() { return tripId; }
        public Integer getDirectionId() { return directionId; }
        public String getDirection() { return null; }
        public Double getLatitude() { return latitude; }
        public Double getLongitude() { return longitude; }
        public Float getBearing() { return null; }
        public Float getSpeed() { return null; }
        public Long getTime() { return time; }
    }

    StopRepository stops;
    HotspotDetector detector;

    @BeforeEach
    void setUp() {
        stops = mock(StopRepository.class);
        when(stops.findByLatitudeBetweenAndLongitudeBetween(anyDouble(), anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of());
        detector = new HotspotDetector(stops);
    }

    private static V bus(String id, double lat, double lon, long time) {
        return new V(id, "10", "trip-" + id, 0, lat, lon, time);
    }

    private List<HotspotDetector.Hit> run(V... vs) {
        return detector.detect(List.of(vs));
    }

    private static List<HotspotDetector.Hit> only(List<HotspotDetector.Hit> hits, HotspotKind kind) {
        return hits.stream().filter(h -> h.kind() == kind).toList();
    }

    @Test
    void stationaryVehicleBecomesAStallAfterAMinute() {
        assertThat(run(bus("a", 44.9, -93.2, 1000))).isEmpty();
        assertThat(only(run(bus("a", 44.9, -93.2, 1030)), HotspotKind.STALL)).isEmpty(); // 30s: too early
        List<HotspotDetector.Hit> hits = only(run(bus("a", 44.9, -93.2, 1070)), HotspotKind.STALL); // 70s in
        assertThat(hits).singleElement().satisfies(h -> {
            assertThat(h.weight()).isEqualTo(40); // seconds since the previous report
            assertThat(h.latitude()).isEqualTo(44.9);
        });
    }

    @Test
    void sameGpsFixIsNotCountedTwice() {
        run(bus("a", 44.9, -93.2, 1000));
        run(bus("a", 44.9, -93.2, 1070));
        assertThat(run(bus("a", 44.9, -93.2, 1070))).isEmpty();
    }

    @Test
    void movingVehicleIsNeverAStall() {
        run(bus("a", 44.9000, -93.2, 1000));
        run(bus("a", 44.9010, -93.2, 1040)); // ~110 m away: moved, anchor resets
        assertThat(run(bus("a", 44.9020, -93.2, 1080))).isEmpty();
    }

    @Test
    void stalledAtAStopIsNormalDwell() {
        when(stops.findByLatitudeBetweenAndLongitudeBetween(anyDouble(), anyDouble(), anyDouble(), anyDouble()))
                .thenReturn(List.of(Stop.builder().stopId("1").latitude(44.90001).longitude(-93.2).build()));
        run(bus("a", 44.9, -93.2, 1000));
        assertThat(only(run(bus("a", 44.9, -93.2, 1100)), HotspotKind.STALL)).isEmpty();
    }

    @Test
    void vehicleNotOnATripNeverStalls() {
        run(new V("a", "10", null, 0, 44.9, -93.2, 1000L));
        assertThat(run(new V("a", "10", null, 0, 44.9, -93.2, 1100L))).isEmpty();
    }

    @Test
    void longGapIsCappedSoALostVehicleIsNotAHugeStall() {
        run(bus("a", 44.9, -93.2, 1000));
        List<HotspotDetector.Hit> hits = run(bus("a", 44.9, -93.2, 5000));
        assertThat(hits).singleElement().extracting(HotspotDetector.Hit::weight).isEqualTo(120.0);
    }

    @Test
    void closeVehiclesOnTheSameRouteAndDirectionAreBunched() {
        List<HotspotDetector.Hit> hits = run(bus("a", 44.9000, -93.2, 1000), bus("b", 44.9010, -93.2, 1000));
        assertThat(only(hits, HotspotKind.BUNCH)).singleElement().satisfies(h -> {
            assertThat(h.latitude()).isEqualTo(44.9005, org.assertj.core.data.Offset.offset(1e-9));
            assertThat(h.weight()).isEqualTo(1);
        });
    }

    @Test
    void bunchedPairIsCountedOncePerNewGpsFix() {
        V a = bus("a", 44.9000, -93.2, 1000), b = bus("b", 44.9010, -93.2, 1000);
        assertThat(only(run(a, b), HotspotKind.BUNCH)).hasSize(1);
        assertThat(only(run(a, b), HotspotKind.BUNCH)).isEmpty(); // same fixes sampled again
        assertThat(only(run(bus("a", 44.9020, -93.2, 1015), bus("b", 44.9030, -93.2, 1015)), HotspotKind.BUNCH))
                .hasSize(1); // both moved on and are still together
    }

    @Test
    void vehiclesStandingTogetherAreNotBunching() {
        run(bus("a", 44.9000, -93.2, 1000), bus("b", 44.9010, -93.2, 1000));
        // 70 seconds later neither has moved: a layover, not bunching
        assertThat(only(run(bus("a", 44.9000, -93.2, 1070), bus("b", 44.9010, -93.2, 1070)), HotspotKind.BUNCH))
                .isEmpty();
    }

    @Test
    void farApartOrOppositeDirectionOrDifferentRouteIsNotBunching() {
        V a = bus("a", 44.9000, -93.2, 1000);
        assertThat(only(run(a, bus("b", 44.9100, -93.2, 1000)), HotspotKind.BUNCH)).isEmpty();   // ~1.1 km
        assertThat(only(run(a, new V("c", "10", "trip-c", 1, 44.9001, -93.2, 1000L)), HotspotKind.BUNCH)).isEmpty();
        assertThat(only(run(a, new V("d", "11", "trip-d", 0, 44.9001, -93.2, 1000L)), HotspotKind.BUNCH)).isEmpty();
    }

    @Test
    void sameTripOrMissingFieldsAreIgnored() {
        assertThat(only(run(bus("a", 44.9, -93.2, 1000),
                new V("b", "10", "trip-a", 0, 44.9001, -93.2, 1000L)), HotspotKind.BUNCH)).isEmpty();
        assertThat(detector.detect(List.of(new V("x", "10", "t", 0, null, -93.2, 1000L),
                new V(null, "10", "t", 0, 44.9, -93.2, 1000L)))).isEmpty();
    }
}
