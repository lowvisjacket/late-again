package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.logic.util.TransitConstants;
import io.github.lowvisjacket.lateagain.data.entity.RouteDelay;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;

/**
 * Spring Data repository for {@link RouteDelay} samples, keyed by their generated id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface RouteDelayRepository extends JpaRepository<RouteDelay, Long> {

    /**
     * Deletes every sample taken before {@code cutoff} with ONE DELETE statement and returns how many rows went.
     * (A derived deleteBy... method would load each row first and delete them one at a time, which is far too
     * slow for millions of rows.)
     */
    @Transactional
    @Modifying
    @Query("DELETE FROM RouteDelay d WHERE d.sampledAt < :cutoff")
    int deleteOlderThan(@Param("cutoff") Instant cutoff);

    /**
     * The leaderboard numbers, worked out by the database so the raw samples never leave the server.
     * <p>
     * Returns one row per route for every filter combination: CUBE adds the "whole day" (period = null) and
     * "every day" (weekend = null) totals next to the per-period rows. Totals have to come from the database
     * because a median cannot be put together from the medians of its parts.
     * On time = up to 1 minute early or 5 minutes late. Hours and weekdays are in Twin Cities local time.
     */
    @Query(value = """
            SELECT route_id AS "routeId", period AS "period", weekend AS "weekend",
                   count(*) AS "samples",
                   count(*) FILTER (WHERE delay_seconds BETWEEN -60 AND 300) AS "onTime",
                   CAST(percentile_cont(0.5) WITHIN GROUP (ORDER BY delay_seconds) AS double precision) AS "medianSeconds",
                   CAST(avg(delay_seconds) AS double precision) AS "averageSeconds",
                   CAST(stddev_pop(delay_seconds) AS double precision) AS "spreadSeconds"
            FROM (
                SELECT route_id, delay_seconds,
                       CASE WHEN local_hour BETWEEN 6 AND 8 THEN 'am'
                            WHEN local_hour BETWEEN 9 AND 14 THEN 'midday'
                            WHEN local_hour BETWEEN 15 AND 18 THEN 'pm'
                            ELSE 'evening' END AS period,
                       local_day IN (0, 6) AS weekend
                FROM (
                    SELECT route_id, delay_seconds,
                           extract(hour FROM sampled_at AT TIME ZONE '""" + TransitConstants.TIME_ZONE + """
') AS local_hour,
                           extract(dow FROM sampled_at AT TIME ZONE '""" + TransitConstants.TIME_ZONE + """
') AS local_day
                    FROM route_delay
                    WHERE route_id IS NOT NULL AND feed = :feed AND sampled_at >= :since
                ) AS local_samples
            ) AS labelled
            GROUP BY route_id, CUBE (period, weekend)
            """, nativeQuery = true)
    List<RouteDelaySummary> summariseSince(@Param("since") Instant since, @Param("feed") String feed);
}
