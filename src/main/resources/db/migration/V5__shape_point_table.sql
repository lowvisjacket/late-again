-- One row per point of a route shape (GTFS shapes.txt). A shape is the ordered list of its points.
CREATE TABLE IF NOT EXISTS shape_point (
    shape_id text NOT NULL,
    sequence integer NOT NULL CHECK (sequence >= 0),
    latitude double precision NOT NULL CHECK (latitude >= -90 AND latitude <= 90),
    longitude double precision NOT NULL CHECK (longitude >= -180 AND longitude <= 180),
    distance_traveled double precision CHECK (distance_traveled >= 0),
    -- also the index that serves "all points of a shape, in order"
    PRIMARY KEY (shape_id, sequence)
);
