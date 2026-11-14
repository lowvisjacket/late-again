-- Which shapes (route lines) belong to which route, built from GTFS trips.txt.
-- Many trips share one shape, so keep one row per distinct (route, shape).
CREATE TABLE IF NOT EXISTS route_shape (
    route_id text NOT NULL REFERENCES route(id) ON DELETE CASCADE,
    shape_id text NOT NULL,
    direction_id integer CHECK (direction_id >= 0),
    PRIMARY KEY (route_id, shape_id)
);

-- the primary key already serves "shapes of a route"; this one serves "route of a shape"
CREATE INDEX IF NOT EXISTS idx_route_shape_shape_id ON route_shape(shape_id);
