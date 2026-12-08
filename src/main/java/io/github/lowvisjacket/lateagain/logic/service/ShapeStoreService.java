package io.github.lowvisjacket.lateagain.logic.service;

import io.github.lowvisjacket.lateagain.data.entity.RouteShape;
import io.github.lowvisjacket.lateagain.data.entity.ShapePoint;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Types;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Replaces one agency's shape data (shape_point and route_shape) with a freshly loaded copy. Other agencies' shapes are left alone.
 * <p>
 * Plain JDBC batches are used on purpose: shapes.txt has about 500,000 rows, and going through
 * JPA's save() would run a SELECT per row (the ids are assigned, so Hibernate cannot tell whether
 * a row is new) and keep every entity in memory. Everything runs in one transaction, so the map
 * never sees a half-loaded or empty table: readers see the old data until the commit.
 */
@Service
public class ShapeStoreService {

    private static final int BATCH_SIZE = 5_000;

    private final JdbcTemplate jdbc;

    public ShapeStoreService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional
    public void replaceAll(String feed, List<ShapePoint> points, List<RouteShape> links) {
        jdbc.update("DELETE FROM route_shape WHERE route_id IN (SELECT id FROM route WHERE feed = ?)", feed);
        jdbc.update("DELETE FROM shape_point WHERE feed = ?", feed);

        jdbc.batchUpdate("""
                INSERT INTO shape_point (shape_id, sequence, latitude, longitude, distance_traveled, feed)
                VALUES (?, ?, ?, ?, ?, ?)
                """, points, BATCH_SIZE, (ps, p) -> {
            ps.setString(1, p.getId().getShapeId());
            ps.setInt(2, p.getId().getSequence());
            ps.setDouble(3, p.getLatitude());
            ps.setDouble(4, p.getLongitude());
            if (p.getDistanceTraveled() == null) ps.setNull(5, Types.DOUBLE);
            else ps.setDouble(5, p.getDistanceTraveled());
            ps.setString(6, feed);
        });

        // route_shape.route_id is a foreign key: skip links to routes we don't have, or one bad row
        // would fail the whole batch.
        Set<String> knownRoutes = new HashSet<>(jdbc.queryForList("SELECT id FROM route WHERE feed = ?", String.class, feed));
        List<RouteShape> usable = links.stream()
                .filter(l -> knownRoutes.contains(l.getId().getRouteId()))
                .toList();

        jdbc.batchUpdate("""
                INSERT INTO route_shape (route_id, shape_id, direction_id) VALUES (?, ?, ?)
                """, usable, BATCH_SIZE, (ps, l) -> {
            ps.setString(1, l.getId().getRouteId());
            ps.setString(2, l.getId().getShapeId());
            if (l.getDirectionId() == null) ps.setNull(3, Types.INTEGER);
            else ps.setInt(3, l.getDirectionId());
        });
    }
}
