package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.RouteDelay;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.Instant;
import java.util.List;
import java.util.Objects;

import static org.assertj.core.api.Assertions.assertThat;

/** The leaderboard query: sums per route for every filter combination. */
class RouteDelaySummaryTest extends RepositoryTestBase {

    /** A Wednesday, 07:00 in the Twin Cities (13:00 UTC in winter): weekday, AM peak. */
    private static final Instant WEDNESDAY_MORNING = Instant.parse("2026-11-11T13:00:00Z");
    /** A Saturday, 14:00 in the Twin Cities: weekend, midday. */
    private static final Instant SATURDAY_AFTERNOON = Instant.parse("2026-11-14T20:00:00Z");
    private static final Instant SINCE = Instant.parse("2026-11-08T00:00:00Z");

    @Autowired RouteDelayRepository delays;

    private void sample(String route, int delay, Instant at) {
        delays.save(RouteDelay.builder().routeId(route).tripId("t").delaySeconds(delay).sampledAt(at).build());
    }

    private RouteDelaySummary find(List<RouteDelaySummary> rows, String route, String period, Boolean weekend) {
        return rows.stream()
                .filter(r -> r.getRouteId().equals(route)
                        && Objects.equals(r.getPeriod(), period) && Objects.equals(r.getWeekend(), weekend))
                .findFirst().orElseThrow();
    }

    @Test
    void summarisesEachRouteForEveryFilterCombination() {
        sample("10", 0, WEDNESDAY_MORNING);      // on time
        sample("10", 120, WEDNESDAY_MORNING);    // 2 min late: still on time
        sample("10", 600, WEDNESDAY_MORNING);    // 10 min late
        sample("10", -200, SATURDAY_AFTERNOON);  // more than 1 min early: not on time
        sample("10", 0, SINCE.minusSeconds(60)); // too old, ignored
        sample("20", 30, SATURDAY_AFTERNOON);
        delays.flush();

        List<RouteDelaySummary> rows = delays.summariseSince(SINCE, "metro");

        RouteDelaySummary everything = find(rows, "10", null, null);
        assertThat(everything.getSamples()).isEqualTo(4);
        assertThat(everything.getOnTime()).isEqualTo(2);
        assertThat(everything.getMedianSeconds()).isEqualTo(60.0);

        RouteDelaySummary weekdayMorning = find(rows, "10", "am", false);
        assertThat(weekdayMorning.getSamples()).isEqualTo(3);
        assertThat(weekdayMorning.getOnTime()).isEqualTo(2);
        assertThat(weekdayMorning.getMedianSeconds()).isEqualTo(120.0);
        assertThat(weekdayMorning.getAverageSeconds()).isEqualTo(240.0);

        assertThat(find(rows, "10", null, true).getSamples()).isEqualTo(1);
        assertThat(find(rows, "20", "midday", true).getOnTime()).isEqualTo(1);
        assertThat(find(rows, "20", "midday", true).getSpreadSeconds()).isZero();
    }

    @Test
    void returnsNothingWhenThereAreNoSamples() {
        assertThat(delays.summariseSince(SINCE, "metro")).isEmpty();
    }

    @Test
    void summarisesOneAgencyAtATime() {
        sample("10", 0, WEDNESDAY_MORNING);   // Metro, the column default
        delays.save(RouteDelay.builder().routeId("rpt:10").tripId("t").delaySeconds(0)
                .sampledAt(WEDNESDAY_MORNING).feed("rpt").build());
        delays.flush();

        assertThat(delays.summariseSince(SINCE, "metro")).extracting(RouteDelaySummary::getRouteId).containsOnly("10");
        assertThat(delays.summariseSince(SINCE, "rpt")).extracting(RouteDelaySummary::getRouteId).containsOnly("rpt:10");
    }
}
