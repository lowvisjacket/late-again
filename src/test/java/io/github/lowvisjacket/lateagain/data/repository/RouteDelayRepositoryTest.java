package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.RouteDelay;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class RouteDelayRepositoryTest extends RepositoryTestBase {

    @Autowired RouteDelayRepository delays;

    private RouteDelay sample(String route, int delay, Instant at) {
        return RouteDelay.builder().routeId(route).tripId("t-" + delay).directionId(0).stopId("19337")
                .delaySeconds(delay).sampledAt(at).build();
    }

    @Test
    void roundTripsAllFieldsAndGeneratesTheId() {
        Instant at = Instant.parse("2026-11-14T12:00:00Z");
        RouteDelay saved = delays.saveAndFlush(sample("10", 180, at));
        flushAndClear();

        RouteDelay found = delays.findById(saved.getId()).orElseThrow();
        assertThat(saved.getId()).isNotNull();
        assertThat(found.getRouteId()).isEqualTo("10");
        assertThat(found.getTripId()).isEqualTo("t-180");
        assertThat(found.getDirectionId()).isZero();
        assertThat(found.getStopId()).isEqualTo("19337");
        assertThat(found.getDelaySeconds()).isEqualTo(180);
        assertThat(found.getSampledAt()).isEqualTo(at);
    }

    @Test
    void storesEarlyZeroAndLateDelays() {
        Instant at = Instant.now();
        delays.saveAll(java.util.List.of(sample("10", -90, at), sample("10", 0, at), sample("10", 600, at)));
        flushAndClear();

        assertThat(delays.findAll()).extracting(RouteDelay::getDelaySeconds).containsExactlyInAnyOrder(-90, 0, 600);
    }

    @Test
    void sampledAtDefaultsToNowWhenUnset() {
        Instant before = Instant.now().minusSeconds(1);
        RouteDelay saved = delays.saveAndFlush(sample("10", 60, null));

        assertThat(saved.getSampledAt()).isBetween(before, Instant.now().plusSeconds(1));
    }

    @Test
    void delayIsRequired() {
        RouteDelay bad = sample("10", 0, Instant.now());
        bad.setDelaySeconds(null);

        assertThatThrownBy(() -> delays.saveAndFlush(bad)).isInstanceOf(Exception.class);
    }

    @Test
    void deleteOlderThanRemovesOnlyOldSamplesAndReturnsTheCount() {
        Instant now = Instant.now();
        delays.saveAll(java.util.List.of(
                sample("10", 1, now.minus(8, ChronoUnit.DAYS)),
                sample("10", 2, now.minus(7, ChronoUnit.DAYS).minusSeconds(60)),
                sample("10", 3, now.minus(1, ChronoUnit.DAYS)),
                sample("5", 4, now)));
        flushAndClear();

        int deleted = delays.deleteOlderThan(now.minus(7, ChronoUnit.DAYS));
        flushAndClear();

        assertThat(deleted).isEqualTo(2);
        assertThat(delays.findAll()).extracting(RouteDelay::getDelaySeconds).containsExactlyInAnyOrder(3, 4);
    }

    @Test
    void deleteOlderThanWithNothingOldDeletesNothing() {
        delays.saveAndFlush(sample("10", 1, Instant.now()));

        assertThat(delays.deleteOlderThan(Instant.now().minus(7, ChronoUnit.DAYS))).isZero();
        assertThat(delays.count()).isEqualTo(1);
    }
}
