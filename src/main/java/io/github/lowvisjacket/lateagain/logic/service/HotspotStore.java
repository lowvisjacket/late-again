package io.github.lowvisjacket.lateagain.logic.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The {@code hotspot} table. Hits are snapped to a grid of 0.001 degrees (about 100 m) and added to the
 * running total for their cell and hour. Uses SQL directly because an "add to the row if it exists" upsert
 * is a single statement there, and JPA would need a read per row.
 */
@Repository
public class HotspotStore {

    private static final int GRID = 1000;
    /** Most cells one answer may hold, so the response cannot grow without limit. */
    static final int MAX_CELLS = 5000;
    /** How far past an agency's outermost stops its heatmap reaches (about 5 km). */
    static final double AREA_MARGIN_DEGREES = 0.05;

    /** One cell of the heatmap: where it is and how heavy it is. */
    public record Cell(double latitude, double longitude, double weight) {}

    private final JdbcTemplate jdbc;

    public HotspotStore(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    /** Adds the hits to the totals for the hour containing {@code at}. */
    public void add(List<HotspotDetector.Hit> hits, Instant at) {
        if (hits.isEmpty()) return;
        // combine hits that land in the same cell first, so one statement per cell
        Map<List<Object>, Double> totals = new java.util.LinkedHashMap<>();
        for (HotspotDetector.Hit h : hits) {
            List<Object> key = List.of(h.kind().name(), cell(h.latitude()), cell(h.longitude()));
            totals.merge(key, h.weight(), Double::sum);
        }
        Timestamp hour = Timestamp.from(at.truncatedTo(java.time.temporal.ChronoUnit.HOURS));
        List<Object[]> rows = new ArrayList<>();
        totals.forEach((k, w) -> rows.add(new Object[]{k.get(0), k.get(1), k.get(2), hour, w}));
        jdbc.batchUpdate("""
                INSERT INTO hotspot (kind, cell_lat, cell_lon, hour_bucket, weight)
                VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (kind, cell_lat, cell_lon, hour_bucket)
                DO UPDATE SET weight = hotspot.weight + EXCLUDED.weight
                """, rows);
    }

    /**
     * Like {@link #sum(HotspotKind, Instant)}, but only cells in one agency's area: the box around its stops,
     * plus a margin. Hotspot rows carry no agency, but the agencies are far apart, so place is enough.
     * Empty when that agency has no stops loaded yet.
     */
    public List<Cell> sum(HotspotKind kind, Instant since, String feed) {
        return jdbc.query("""
                SELECT h.cell_lat, h.cell_lon, SUM(h.weight) AS weight
                FROM hotspot h,
                     (SELECT min(latitude) AS min_lat, max(latitude) AS max_lat,
                             min(longitude) AS min_lon, max(longitude) AS max_lon
                      FROM stop WHERE feed = ?) AS area
                WHERE h.kind = ? AND h.hour_bucket >= ?
                  AND h.cell_lat BETWEEN floor((area.min_lat - ?) * ?) AND ceil((area.max_lat + ?) * ?)
                  AND h.cell_lon BETWEEN floor((area.min_lon - ?) * ?) AND ceil((area.max_lon + ?) * ?)
                GROUP BY h.cell_lat, h.cell_lon
                ORDER BY weight DESC
                LIMIT ?
                """,
                (rs, i) -> new Cell((double) rs.getInt("cell_lat") / GRID,
                        (double) rs.getInt("cell_lon") / GRID, rs.getDouble("weight")),
                feed, kind.name(), Timestamp.from(since),
                AREA_MARGIN_DEGREES, GRID, AREA_MARGIN_DEGREES, GRID,
                AREA_MARGIN_DEGREES, GRID, AREA_MARGIN_DEGREES, GRID,
                MAX_CELLS);
    }

    /** Total weight per cell for one kind since {@code since}, heaviest first, at most {@value #MAX_CELLS} cells. */
    public List<Cell> sum(HotspotKind kind, Instant since) {
        return jdbc.query("""
                SELECT cell_lat, cell_lon, SUM(weight) AS weight
                FROM hotspot
                WHERE kind = ? AND hour_bucket >= ?
                GROUP BY cell_lat, cell_lon
                ORDER BY weight DESC
                LIMIT ?
                """,
                (rs, i) -> new Cell((double) rs.getInt("cell_lat") / GRID,
                        (double) rs.getInt("cell_lon") / GRID, rs.getDouble("weight")),
                kind.name(), Timestamp.from(since), MAX_CELLS);
    }

    /** Deletes hours older than {@code cutoff}. Returns how many rows went. */
    public int deleteOlderThan(Instant cutoff) {
        return jdbc.update("DELETE FROM hotspot WHERE hour_bucket < ?", Timestamp.from(cutoff));
    }

    private static int cell(double degrees) {
        return (int) Math.round(degrees * GRID);
    }
}
