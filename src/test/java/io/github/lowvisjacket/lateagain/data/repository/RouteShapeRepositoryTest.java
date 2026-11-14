package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Route;
import io.github.lowvisjacket.lateagain.data.entity.RouteShape;
import io.github.lowvisjacket.lateagain.data.entity.RouteShapeId;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteShapeRepositoryTest extends RepositoryTestBase {

    @Autowired RouteShapeRepository routeShapes;

    private void route(String id) {
        em.persist(Route.builder().id(id).agencyId(0).routeLabel("Route " + id).build());
    }

    private static RouteShape link(String route, String shape, Integer direction) {
        return RouteShape.builder().id(new RouteShapeId(route, shape)).directionId(direction).build();
    }

    @Test
    void findsShapesByRouteAndRoutesByShape() {
        route("5");
        route("6");
        routeShapes.saveAll(List.of(link("5", "s1", 0), link("5", "s2", 1), link("6", "s1", null)));
        flushAndClear();

        assertThat(routeShapes.findByIdRouteId("5")).extracting(r -> r.getId().getShapeId())
                .containsExactlyInAnyOrder("s1", "s2");
        assertThat(routeShapes.findByIdShapeId("s1")).extracting(r -> r.getId().getRouteId())
                .containsExactlyInAnyOrder("5", "6");
    }

    @Test
    void unknownRouteIsRejected() {
        assertThatThrownBy(() -> routeShapes.saveAndFlush(link("nope", "s1", 0)))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void deletingRouteDeletesItsShapeLinks() {
        route("5");
        routeShapes.saveAndFlush(link("5", "s1", 0));
        flushAndClear();

        em.remove(em.find(Route.class, "5"));
        flushAndClear();

        assertThat(routeShapes.findByIdRouteId("5")).isEmpty();
    }
}
