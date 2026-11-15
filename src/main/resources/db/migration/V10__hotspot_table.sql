-- Heatmap data: how much stalling / bunching happened in each ~100m grid cell, per hour.
-- cell_lat / cell_lon are degrees * 1000 rounded (so 44.978 is stored as 44978).
-- weight is stalled seconds for STALL, and detection count for BUNCH.
CREATE TABLE IF NOT EXISTS hotspot (
    kind text NOT NULL,
    cell_lat integer NOT NULL,
    cell_lon integer NOT NULL,
    hour_bucket timestamptz NOT NULL,
    weight double precision NOT NULL,
    PRIMARY KEY (kind, cell_lat, cell_lon, hour_bucket)
);

-- serves "everything of one kind since X" and the retention delete
CREATE INDEX IF NOT EXISTS hotspot_kind_hour_index ON hotspot(kind, hour_bucket);
CREATE INDEX IF NOT EXISTS hotspot_hour_index ON hotspot(hour_bucket);
