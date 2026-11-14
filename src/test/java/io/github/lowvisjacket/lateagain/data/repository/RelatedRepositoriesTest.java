package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tests for the tables with foreign keys: {@code location}, {@code departure} and {@code feature},
 * including the database's {@code ON DELETE} rules.
 */
class RelatedRepositoriesTest extends RepositoryTestBase {

    @Autowired LocationRepository locations;
    @Autowired DepartureRepository departures;
    @Autowired FeatureRepository features;

    private Route route() {
        return em.persist(Route.builder().id("5").agencyId(0).routeLabel("Route 5").build());
    }

    private Stop stop() {
        return em.persist(Stop.builder().stopId(17940L).latitude(44.95).longitude(-93.26).build());
    }

    // --- location ---

    @Test
    void locationLinksVehicleAndRoute() {
        Vehicle vehicle = em.persist(Vehicle.builder().id("1101").licensePlate("1101").build());
        Route route = route();
        Location saved = locations.saveAndFlush(Location.builder()
                .vehicle(vehicle).route(route).tripId("T1").locationTime(1_700_000_000L)
                .latitude(44.95).longitude(-93.26).bearing(90f).speed(10f).odometer(1200.0).build());
        flushAndClear();

        Location found = locations.findById(saved.getId()).orElseThrow();
        assertThat(found.getVehicle().getLicensePlate()).isEqualTo("1101");
        assertThat(found.getRoute().getId()).isEqualTo("5");
        assertThat(found.getBearing()).isEqualTo(90f);
        assertThat(found.getCreatedAt()).isNotNull();
    }

    @Test
    void locationWithBearing360IsRejected() {
        Location bad = Location.builder().locationTime(1L).latitude(0.0).longitude(0.0).bearing(360f).build();
        assertThatThrownBy(() -> locations.saveAndFlush(bad)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void locationWithNegativeSpeedIsRejected() {
        Location bad = Location.builder().locationTime(1L).latitude(0.0).longitude(0.0).speed(-1f).build();
        assertThatThrownBy(() -> locations.saveAndFlush(bad)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingRouteClearsLocationRoute() {
        Route route = route();
        Location saved = locations.saveAndFlush(Location.builder()
                .route(route).locationTime(1L).latitude(0.0).longitude(0.0).build());
        flushAndClear();

        em.remove(em.find(Route.class, "5"));
        flushAndClear();

        assertThat(locations.findById(saved.getId()).orElseThrow().getRoute()).isNull();
    }

    // --- departure ---

    @Test
    void departureLinksStopRouteAndAgency() {
        Stop stop = stop();
        Route route = route();
        Agency agency = em.persist(Agency.builder().agencyId(0).agencyName("Metro Transit").build());
        Departure saved = departures.saveAndFlush(Departure.builder()
                .actual(true).stop(stop).route(route).agency(agency)
                .departureTime(1_700_000_000L).departureText("5 Min").build());
        flushAndClear();

        Departure found = departures.findById(saved.getId()).orElseThrow();
        assertThat(found.isActual()).isTrue();
        assertThat(found.getStop().getStopId()).isEqualTo(17940L);
        assertThat(found.getRoute().getId()).isEqualTo("5");
        assertThat(found.getAgency().getAgencyName()).isEqualTo("Metro Transit");
    }

    @Test
    void deletingStopDeletesItsDepartures() {
        Stop stop = stop();
        Departure saved = departures.saveAndFlush(Departure.builder()
                .actual(false).stop(stop).departureTime(1L).build());
        flushAndClear();

        em.remove(em.find(Stop.class, 17940L));
        flushAndClear();

        assertThat(departures.findById(saved.getId())).isEmpty();
    }

    // --- feature ---

    @Test
    void featureLinksRouteAndDirection() {
        Route route = route();
        Direction direction = em.persist(Direction.builder().directionId(1).directionName("Southbound").build());
        Feature saved = features.saveAndFlush(Feature.builder()
                .type("Feature").route(route).direction(direction).geometryType("LineString").build());
        flushAndClear();

        Feature found = features.findById(saved.getId()).orElseThrow();
        assertThat(found.getRoute().getId()).isEqualTo("5");
        assertThat(found.getDirection().getDirectionName()).isEqualTo("Southbound");
    }

    @Test
    void deletingDirectionClearsFeatureDirection() {
        Direction direction = em.persist(Direction.builder().directionId(1).build());
        Feature saved = features.saveAndFlush(Feature.builder().direction(direction).build());
        flushAndClear();

        em.remove(em.find(Direction.class, 1));
        flushAndClear();

        assertThat(features.findById(saved.getId()).orElseThrow().getDirection()).isNull();
    }
}
