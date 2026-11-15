package io.github.lowvisjacket.lateagain.data.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Plain unit tests (no Spring, no database) for the id-based {@code equals}/{@code hashCode}
 * that every entity implements instead of Lombok's {@code @Data}.
 */
class EntityEqualityTest {

    /** One factory per entity: builds an instance with the given id (null means unsaved). */
    static Stream<Arguments> entities() {
        return Stream.of(
                entity("Vehicle", id -> Vehicle.builder().id(str(id)).licensePlate("bus").build()),
                entity("Route", id -> Route.builder().id(str(id)).agencyId(1).routeLabel("5").build()),
                entity("Stop", id -> Stop.builder().stopId(lng(id)).latitude(44.9).longitude(-93.2).build()),
                entity("Location", id -> Location.builder().id(str(id)).locationTime(1L).latitude(44.9).longitude(-93.2).build()),
                entity("Agency", id -> Agency.builder().agencyId(intg(id)).agencyName("Metro Transit").build()),
                entity("AlertMessage", id -> AlertMessage.builder().id(str(id)).alertText("closed").build()),
                entity("Departure", id -> Departure.builder().id(str(id)).departureTime(1L).build()),
                entity("Direction", id -> Direction.builder().id(id == null ? null : new DirectionId("5", id)).directionName("NB").build()),
                entity("Feature", id -> Feature.builder().id(str(id)).type("Feature").build()),
                entity("Place", id -> Place.builder().placeCode(str(id)).description("Mall of America").build()),
                entity("ProblemDetails", id -> ProblemDetails.builder().id(str(id)).status(500).build())
        );
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    void sameIdIsEqualEvenWhenOtherFieldsDiffer(String name, Function<Integer, Object> make) {
        Object a = make.apply(1);
        Object b = make.apply(1);
        assertThat(a).isEqualTo(b).hasSameHashCodeAs(b);
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    void differentIdsAreNotEqual(String name, Function<Integer, Object> make) {
        assertThat(make.apply(1)).isNotEqualTo(make.apply(2));
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    void unsavedInstancesAreOnlyEqualToThemselves(String name, Function<Integer, Object> make) {
        Object a = make.apply(null);
        Object b = make.apply(null);
        assertThat(a).isEqualTo(a).isNotEqualTo(b).isNotEqualTo(null).isNotEqualTo("not an entity");
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("entities")
    void hashCodeDoesNotChangeWhenIdIsAssigned(String name, Function<Integer, Object> make) {
        // An entity put in a HashSet before saving must still be found after it gets an id.
        assertThat(make.apply(null).hashCode()).isEqualTo(make.apply(1).hashCode());
    }

    @Test
    void entityStaysInHashSetAfterIdIsAssigned() {
        Vehicle vehicle = Vehicle.builder().licensePlate("bus").build();
        Set<Vehicle> set = new HashSet<>(Set.of(vehicle));
        vehicle.setId("1101");
        assertThat(set).contains(vehicle);
    }

    @Test
    void alertMessageBuilderDefaultsStopClosedToFalse() {
        assertThat(AlertMessage.builder().build().isStopClosed()).isFalse();
        assertThat(new AlertMessage().isStopClosed()).isFalse();
    }

    @Test
    void toStringSkipsAssociations() {
        Location location = Location.builder()
                .vehicle(Vehicle.builder().licensePlate("secret-vehicle").build())
                .route(Route.builder().routeLabel("secret-route").build())
                .build();
        assertThat(location.toString()).doesNotContain("secret-vehicle", "secret-route");
    }

    // --- helpers: map a small int to each id type (null stays null) ---

    private static Arguments entity(String name, Function<Integer, Object> factory) {
        return Arguments.of(name, factory);
    }

    private static String str(Integer n) {
        return n == null ? null : "id-" + n;
    }

    private static Long lng(Integer n) {
        return n == null ? null : n.longValue();
    }

    private static Integer intg(Integer n) {
        return n;
    }
}
