package io.github.lowvisjacket.lateagain.data.repository;

import io.github.lowvisjacket.lateagain.data.entity.Stop;
import org.springframework.data.domain.Limit;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * Spring Data repository for {@link Stop} rows, keyed by the feed's stop id.
 * Standard CRUD methods come from {@link JpaRepository}.
 */
@Repository
public interface StopRepository extends JpaRepository<Stop, String> {

    /** Stops inside a latitude/longitude box (edges included). Served by idx_stop_latitude_longitude. */
    List<Stop> findByLatitudeBetweenAndLongitudeBetween(double minLat, double maxLat, double minLon, double maxLon);

    /**
     * Same box, but never more than {@code limit} rows, so an over-wide request cannot return the whole table.
     * {@link Limit} is a Spring Data query modifier, so this shares the derived query above without a new name.
     */
    List<Stop> findByLatitudeBetweenAndLongitudeBetween(double minLat, double maxLat, double minLon, double maxLon,
                                                        Limit limit);
}
