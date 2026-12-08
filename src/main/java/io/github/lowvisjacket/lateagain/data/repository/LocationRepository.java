package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Location;
import jakarta.transaction.Transactional;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Spring Data repository for {@link Location} rows, keyed by their string id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface LocationRepository extends JpaRepository<Location, String> {
    /**
     * Newest position of each vehicle reported at or after {@code since} (epoch seconds).
     * DISTINCT ON keeps the first row per vehicle in the ORDER BY, so one row per vehicle.
     * Reports with unknown coordinates are skipped, so a vehicle shows its last known fix until it ages out.
     * Pass {@code feed = null} for every agency and {@code routeId = null} for all routes.
     */
    @Query(value = """
            SELECT DISTINCT ON (l.vehicle_id)
                   l.vehicle_id AS "vehicleId", l.route_id AS "routeId", l.trip_id AS "tripId",
                   l.direction_id AS "directionId", l.direction AS "direction",
                   l.latitude AS "latitude", l.longitude AS "longitude",
                   l.bearing AS "bearing", l.speed AS "speed", l.location_time AS "time"
            FROM location l
            WHERE l.vehicle_id IS NOT NULL
              AND l.latitude IS NOT NULL AND l.longitude IS NOT NULL
              AND l.location_time >= :since
              AND (CAST(:feed AS text) IS NULL OR l.feed = CAST(:feed AS text))
              AND (CAST(:routeId AS text) IS NULL OR l.route_id = CAST(:routeId AS text))
            ORDER BY l.vehicle_id, l.location_time DESC
            """, nativeQuery = true)
    List<VehiclePositionView> findLatestPerVehicle(@Param("since") long since, @Param("feed") String feed,
                                                   @Param("routeId") String routeId);

    @Transactional
    void deleteByCreatedAtBefore(Instant cutoff);
}
