package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Round-trip and constraint tests for the tables that have no foreign keys.
 */
class SimpleRepositoriesTest extends RepositoryTestBase {

    @Autowired VehicleRepository vehicles;
    @Autowired RouteRepository routes;
    @Autowired StopRepository stops;
    @Autowired AgencyRepository agencies;
    @Autowired AlertMessageRepository alerts;
    @Autowired DirectionRepository directions;
    @Autowired PlaceRepository places;
    @Autowired ProblemDetailsRepository problems;

    @Test
    void vehicleKeepsAssignedIdAndGetsTimestamps() {
        Vehicle saved = vehicles.saveAndFlush(Vehicle.builder().id("1234").licensePlate("1234").description("bus").build());
        flushAndClear();

        Vehicle found = vehicles.findById(saved.getId()).orElseThrow();
        assertThat(found.getLicensePlate()).isEqualTo("1234");
        assertThat(found.getDescription()).isEqualTo("bus");
        assertThat(found.getCreatedAt()).isNotNull();
        assertThat(found.getUpdatedAt()).isNotNull();
    }

    @Test
    void vehicleWithoutNameIsRejected() {
        assertThatThrownBy(() -> vehicles.saveAndFlush(Vehicle.builder().id("1234").build()))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void routeKeepsAssignedId() {
        routes.saveAndFlush(Route.builder().id("901").agencyId(0).routeLabel("METRO Blue Line").build());
        flushAndClear();

        Route found = routes.findById("901").orElseThrow();
        assertThat(found.getRouteLabel()).isEqualTo("METRO Blue Line");
        assertThat(found.getAgencyId()).isZero();
        assertThat(found.getCreatedAt()).isNotNull();
    }

    @Test
    void stopRoundTrips() {
        stops.saveAndFlush(Stop.builder().stopId("56001").latitude(44.97).longitude(-93.27).description("Nicollet Mall").build());
        flushAndClear();

        Stop found = stops.findById("56001").orElseThrow();
        assertThat(found.getLatitude()).isEqualTo(44.97);
        assertThat(found.getLongitude()).isEqualTo(-93.27);
        assertThat(found.getDescription()).isEqualTo("Nicollet Mall");
    }

    @Test
    void stopWithOutOfRangeLatitudeIsRejected() {
        Stop bad = Stop.builder().stopId("1").latitude(91.0).longitude(0.0).build();
        assertThatThrownBy(() -> stops.saveAndFlush(bad)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void stopWithOutOfRangeLongitudeIsRejected() {
        Stop bad = Stop.builder().stopId("2").latitude(0.0).longitude(-181.0).build();
        assertThatThrownBy(() -> stops.saveAndFlush(bad)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void agencyRoundTrips() {
        agencies.saveAndFlush(Agency.builder().agencyId(0).agencyName("Metro Transit").build());
        flushAndClear();

        assertThat(agencies.findById(0)).get().extracting(Agency::getAgencyName).isEqualTo("Metro Transit");
    }

    @Test
    void alertMessageDefaultsToStopOpen() {
        AlertMessage saved = alerts.saveAndFlush(AlertMessage.builder().alertText("Detour").build());
        flushAndClear();

        AlertMessage found = alerts.findById(saved.getId()).orElseThrow();
        assertThat(found.isStopClosed()).isFalse();
        assertThat(found.getAlertText()).isEqualTo("Detour");
    }

    @Test
    void directionRoundTrips() {
        DirectionId key = new DirectionId("5", 0);
        directions.saveAndFlush(Direction.builder().id(key).directionName("Northbound").build());
        flushAndClear();

        assertThat(directions.findById(key)).get().extracting(Direction::getDirectionName).isEqualTo("Northbound");
    }

    @Test
    void sameDirectionIdOnDifferentRoutesKeepsSeparateNames() {
        directions.saveAndFlush(Direction.builder().id(new DirectionId("5", 0)).directionName("Northbound").build());
        directions.saveAndFlush(Direction.builder().id(new DirectionId("6", 0)).directionName("Eastbound").build());
        flushAndClear();

        assertThat(directions.findById(new DirectionId("5", 0)).orElseThrow().getDirectionName()).isEqualTo("Northbound");
        assertThat(directions.findById(new DirectionId("6", 0)).orElseThrow().getDirectionName()).isEqualTo("Eastbound");
    }

    @Test
    void placeRoundTrips() {
        places.saveAndFlush(Place.builder().placeCode("MAAM").description("Mall of America").build());
        flushAndClear();

        assertThat(places.findById("MAAM")).get().extracting(Place::getDescription).isEqualTo("Mall of America");
    }

    @Test
    void problemDetailsRoundTrips() {
        ProblemDetails saved = problems.saveAndFlush(ProblemDetails.builder()
                .type("about:blank").title("Bad Gateway").status(502)
                .detail("Feed unavailable").instance("/api/vehicles").build());
        flushAndClear();

        ProblemDetails found = problems.findById(saved.getId()).orElseThrow();
        assertThat(found.getStatus()).isEqualTo(502);
        assertThat(found.getTitle()).isEqualTo("Bad Gateway");
        assertThat(found.getInstance()).isEqualTo("/api/vehicles");
    }
}
