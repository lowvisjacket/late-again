package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.*;
import io.github.lowvisjacket.lateagain.logic.service.ShapeStoreService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Tests the bulk shape reload: it inserts points and links, replaces old data, and skips unknown routes. */
@Import(ShapeStoreService.class)
class ShapeStoreServiceTest extends RepositoryTestBase {

    @Autowired ShapeStoreService store;
    @Autowired ShapePointRepository points;
    @Autowired RouteShapeRepository links;

    private static ShapePoint point(String shape, int seq, Double dist) {
        return ShapePoint.builder().id(new ShapePointId(shape, seq)).latitude(44.9).longitude(-93.2)
                .distanceTraveled(dist).build();
    }

    private static RouteShape link(String route, String shape, Integer dir) {
        return RouteShape.builder().id(new RouteShapeId(route, shape)).directionId(dir).build();
    }

    @Test
    void storesPointsAndLinks() {
        em.persist(Route.builder().id("5").agencyId(0).routeLabel("5").build());
        flushAndClear();

        store.replaceAll("metro", List.of(point("s1", 1, 0.0), point("s1", 2, null)), List.of(link("5", "s1", 0)));
        flushAndClear();

        assertThat(points.findByIdShapeIdOrderByIdSequenceAsc("s1")).hasSize(2)
                .extracting(ShapePoint::getDistanceTraveled).containsExactly(0.0, null);
        assertThat(links.findByIdRouteId("5")).singleElement().extracting(RouteShape::getDirectionId).isEqualTo(0);
    }

    @Test
    void replacesOldDataInsteadOfAppending() {
        em.persist(Route.builder().id("5").agencyId(0).routeLabel("5").build());
        flushAndClear();
        store.replaceAll("metro", List.of(point("old", 1, null)), List.of(link("5", "old", null)));
        flushAndClear();

        store.replaceAll("metro", List.of(point("new", 1, null)), List.of(link("5", "new", null)));
        flushAndClear();

        assertThat(points.findAll()).extracting(p -> p.getId().getShapeId()).containsExactly("new");
        assertThat(links.findAll()).extracting(l -> l.getId().getShapeId()).containsExactly("new");
    }

    @Test
    void skipsLinksToUnknownRoutesInsteadOfFailing() {
        em.persist(Route.builder().id("5").agencyId(0).routeLabel("5").build());
        flushAndClear();

        store.replaceAll("metro", List.of(point("s1", 1, null)), List.of(link("5", "s1", null), link("999", "s1", null)));
        flushAndClear();

        assertThat(links.findAll()).extracting(l -> l.getId().getRouteId()).containsExactly("5");
    }

    @Test
    void handlesLargeLoadsQuickly() {
        List<ShapePoint> big = new java.util.ArrayList<>();
        for (int i = 0; i < 100_000; i++) big.add(point("big" + (i / 500), i % 500, 1.0));

        long start = System.nanoTime();
        store.replaceAll("metro", big, List.of());
        long millis = (System.nanoTime() - start) / 1_000_000;

        assertThat(points.count()).isEqualTo(100_000);
        assertThat(millis).as("100k rows should take seconds, not minutes").isLessThan(30_000);
    }

    @Test
    void replacingOneAgencysShapesLeavesTheOtherAgencysAlone() {
        em.persist(Route.builder().id("5").agencyId(0).routeLabel("5").build());
        em.persist(Route.builder().id("rpt:5").routeLabel("5").feed("rpt").build());
        flushAndClear();
        store.replaceAll("metro", List.of(point("m", 1, null)), List.of(link("5", "m", null)));
        store.replaceAll("rpt", List.of(point("rpt:old", 1, null)), List.of(link("rpt:5", "rpt:old", null)));
        flushAndClear();

        store.replaceAll("rpt", List.of(point("rpt:new", 1, null)), List.of(link("rpt:5", "rpt:new", null)));
        flushAndClear();

        assertThat(points.findAll()).extracting(p -> p.getId().getShapeId()).containsExactlyInAnyOrder("m", "rpt:new");
        assertThat(links.findAll()).extracting(l -> l.getId().getShapeId()).containsExactlyInAnyOrder("m", "rpt:new");
    }

    @Test
    void linksOnlyToRoutesOfTheSameAgency() {
        em.persist(Route.builder().id("rpt:5").routeLabel("5").feed("rpt").build());
        flushAndClear();

        store.replaceAll("metro", List.of(point("s1", 1, null)), List.of(link("rpt:5", "s1", null)));
        flushAndClear();

        assertThat(links.findAll()).isEmpty();
    }
}
