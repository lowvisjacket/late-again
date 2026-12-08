package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Stop;
import io.github.lowvisjacket.lateagain.logic.service.HotspotDetector.Hit;
import io.github.lowvisjacket.lateagain.logic.service.HotspotKind;
import io.github.lowvisjacket.lateagain.logic.service.HotspotStore;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;

import java.time.Instant;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

@Import(HotspotStore.class)
class HotspotStoreTest extends RepositoryTestBase {

    @Autowired HotspotStore store;

    private static final Instant NOW = Instant.parse("2026-11-14T12:30:00Z");

    @Test
    void hitsInTheSameCellAndHourAreAdded() {
        store.add(List.of(new Hit(HotspotKind.STALL, 44.9781, -93.2650, 30),
                new Hit(HotspotKind.STALL, 44.9779, -93.2652, 20)), NOW); // same ~100 m cell
        store.add(List.of(new Hit(HotspotKind.STALL, 44.9780, -93.2650, 10)), NOW.plusSeconds(600));

        assertThat(store.sum(HotspotKind.STALL, NOW.minusSeconds(3600)))
                .singleElement().satisfies(c -> {
                    assertThat(c.latitude()).isEqualTo(44.978);
                    assertThat(c.longitude()).isEqualTo(-93.265);
                    assertThat(c.weight()).isEqualTo(60);
                });
    }

    @Test
    void kindsAreSeparateAndSinceFiltersByHour() {
        store.add(List.of(new Hit(HotspotKind.BUNCH, 44.9, -93.2, 1)), NOW);
        store.add(List.of(new Hit(HotspotKind.STALL, 44.9, -93.2, 5)), NOW.minusSeconds(3 * 86400));

        assertThat(store.sum(HotspotKind.BUNCH, NOW.minusSeconds(86400))).hasSize(1);
        assertThat(store.sum(HotspotKind.STALL, NOW.minusSeconds(86400))).isEmpty();
        assertThat(store.sum(HotspotKind.STALL, NOW.minusSeconds(5 * 86400))).hasSize(1);
    }

    @Test
    void heaviestCellComesFirstAndDeleteRemovesOldHours() {
        store.add(List.of(new Hit(HotspotKind.STALL, 44.9, -93.2, 5),
                new Hit(HotspotKind.STALL, 45.0, -93.3, 50)), NOW);
        store.add(List.of(new Hit(HotspotKind.STALL, 44.8, -93.1, 9)), NOW.minusSeconds(40 * 86400));

        assertThat(store.sum(HotspotKind.STALL, NOW.minusSeconds(86400)))
                .extracting(c -> c.weight()).containsExactly(50.0, 5.0);
        assertThat(store.deleteOlderThan(NOW.minusSeconds(30 * 86400))).isEqualTo(1);
    }

    @Test
    void emptyHitsDoNothing() {
        store.add(List.of(), NOW);
        assertThat(store.sum(HotspotKind.STALL, NOW.minusSeconds(86400))).isEmpty();
    }

    @Test
    void sumForAnAgencyKeepsToTheAreaAroundItsStops() {
        em.persist(Stop.builder().stopId("1").latitude(44.97).longitude(-93.26).build());                  // Minneapolis
        em.persist(Stop.builder().stopId("rpt:1").latitude(44.02).longitude(-92.47).feed("rpt").build());  // Rochester
        flushAndClear();
        store.add(List.of(new Hit(HotspotKind.STALL, 44.97, -93.26, 5),
                new Hit(HotspotKind.STALL, 44.03, -92.46, 7)), NOW);   // near each city's stop

        assertThat(store.sum(HotspotKind.STALL, NOW.minusSeconds(3600), "metro"))
                .extracting(c -> c.weight()).containsExactly(5.0);
        assertThat(store.sum(HotspotKind.STALL, NOW.minusSeconds(3600), "rpt"))
                .extracting(c -> c.weight()).containsExactly(7.0);
        assertThat(store.sum(HotspotKind.STALL, NOW.minusSeconds(3600), "nowhere")).isEmpty();   // no stops, no area
    }
}
