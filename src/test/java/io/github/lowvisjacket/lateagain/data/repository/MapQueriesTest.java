package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests for the queries behind the map endpoints: latest position per vehicle, and stops in a box. */
class MapQueriesTest extends RepositoryTestBase {

    @Autowired LocationRepository locations;
    @Autowired StopRepository stops;

    private Vehicle vehicle(String id) {
        return em.persist(Vehicle.builder().id(id).licensePlate(id).build());
    }

    private void location(Vehicle v, Route r, long time, double lat) {
        em.persist(Location.builder().vehicle(v).route(r).locationTime(time).latitude(lat).longitude(-93.0).build());
    }

    @Test
    void latestPerVehicleKeepsOnlyTheNewestRowOfEachVehicle() {
        Vehicle a = vehicle("A");
        Vehicle b = vehicle("B");
        location(a, null, 100, 44.1);
        location(a, null, 200, 44.2);   // newest of A
        location(b, null, 150, 45.0);
        flushAndClear();

        List<VehiclePositionView> result = locations.findLatestPerVehicle(0, null, null);

        assertThat(result).hasSize(2);
        assertThat(result).filteredOn(v -> v.getVehicleId().equals("A")).singleElement()
                .satisfies(v -> {
                    assertThat(v.getTime()).isEqualTo(200);
                    assertThat(v.getLatitude()).isEqualTo(44.2);
                });
    }

    @Test
    void unknownPositionsAreSkippedSoTheLastKnownFixShows() {
        Vehicle a = vehicle("A");
        location(a, null, 100, 44.1);
        em.persist(Location.builder().vehicle(a).locationTime(200L).build());   // newer, but position unknown
        em.persist(Location.builder().vehicle(vehicle("B")).locationTime(300L).build()); // only unknown reports
        flushAndClear();

        List<VehiclePositionView> result = locations.findLatestPerVehicle(0, null, null);

        assertThat(result).singleElement().satisfies(v -> {
            assertThat(v.getVehicleId()).isEqualTo("A");
            assertThat(v.getTime()).isEqualTo(100);
        });
    }

    @Test
    void latestPerVehicleDropsStalePositions() {
        Vehicle a = vehicle("A");
        location(a, null, 100, 44.0);
        location(vehicle("B"), null, 500, 44.0);
        flushAndClear();

        assertThat(locations.findLatestPerVehicle(400, null, null)).extracting(VehiclePositionView::getVehicleId)
                .containsExactly("B");
    }

    @Test
    void latestPerVehicleCanFilterByRoute() {
        Route r5 = em.persist(Route.builder().id("5").agencyId(0).routeLabel("5").build());
        Route r6 = em.persist(Route.builder().id("6").agencyId(0).routeLabel("6").build());
        location(vehicle("A"), r5, 100, 44.0);
        location(vehicle("B"), r6, 100, 44.0);
        flushAndClear();

        assertThat(locations.findLatestPerVehicle(0, null, "5")).extracting(VehiclePositionView::getVehicleId)
                .containsExactly("A");
        assertThat(locations.findLatestPerVehicle(0, null, null)).hasSize(2);
    }

    @Test
    void latestPerVehicleIgnoresRowsWithNoVehicle() {
        location(null, null, 100, 44.0);
        flushAndClear();

        assertThat(locations.findLatestPerVehicle(0, null, null)).isEmpty();
    }

    @Test
    void stopsAreFoundByBoundingBox() {
        em.persist(Stop.builder().stopId("1").latitude(44.95).longitude(-93.26).build());  // inside
        em.persist(Stop.builder().stopId("2").latitude(45.50).longitude(-93.26).build());  // north of box
        em.persist(Stop.builder().stopId("3").latitude(44.95).longitude(-92.00).build());  // east of box
        flushAndClear();

        assertThat(stops.findByLatitudeBetweenAndLongitudeBetween(44.9, 45.0, -93.3, -93.2))
                .extracting(Stop::getStopId).containsExactly("1");
    }

    @Test
    void latestPerVehicleCanFilterByAgency() {
        location(vehicle("A"), null, 100, 44.0);   // Metro, the column default
        em.persist(Location.builder().vehicle(vehicle("rpt:307")).locationTime(100L)
                .latitude(44.02).longitude(-92.47).feed("rpt").build());
        flushAndClear();

        assertThat(locations.findLatestPerVehicle(0, "metro", null)).extracting(VehiclePositionView::getVehicleId)
                .containsExactly("A");
        assertThat(locations.findLatestPerVehicle(0, "rpt", null)).extracting(VehiclePositionView::getVehicleId)
                .containsExactly("rpt:307");
        assertThat(locations.findLatestPerVehicle(0, null, null)).hasSize(2);
    }
}
