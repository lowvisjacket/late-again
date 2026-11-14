-- serves the map's "stops inside the visible box" query
CREATE INDEX IF NOT EXISTS idx_stop_latitude_longitude ON stop(latitude, longitude);
