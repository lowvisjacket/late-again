-- extensions --
CREATE EXTENSION IF NOT EXISTS pgcrypto;

-- table creations --
CREATE TABLE IF NOT EXISTS vehicle (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    name text NOT NULL,
    description text,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS route (
    id string PRIMARY KEY,
    agency_id integer NOT NULL,
    route_label text NOT NULL,
    created_at timestamptz NOT NULL DEFAULT now(),
    updated_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS stop (
    stop_id	bigint PRIMARY KEY,
    latitude DOUBLE PRECISION NOT NULL CHECK (latitude >= -90 AND latitude <= 90),
    longitude DOUBLE PRECISION NOT NULL CHECK (longitude >= -180 AND longitude <= 180)
    description	text
);

CREATE TABLE IF NOT EXISTS location (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    trip_id text,
    vehicle_id uuid REFERENCES vehicle(id),
    direction_id integer,
    direction text,
    location_time bigint NOT NULL,
    route_id text REFERENCES route(id) ON DELETE SET NULL,
    terminal text,
    latitude double precision NOT NULL CHECK (latitude >= -90 AND latitude <= 90),
    longitude double precision NOT NULL CHECK (longitude >= -180 AND longitude <= 180),
    bearing real CHECK (bearing >= 0 AND bearing < 360),
    odometer double precision CHECK (odometer >= 0),
    speed real CHECK (speed >= 0),
    created_at timestamptz NOT NULL DEFAULT now()
);

CREATE TABLE IF NOT EXISTS agency (
    agency_id integer PRIMARY KEY,
    agency_name text
);

CREATE TABLE IF NOT EXISTS alert_message (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    stop_closed boolean NOT NULL DEFAULT false,
    alert_text text
);

CREATE TABLE IF NOT EXISTS departure (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    actual boolean NOT NULL,
    trip_id text,
    stop_id bigint NOT NULL REFERENCES stop(stop_id) ON DELETE CASCADE,
    departure_text text,
    departure_time bigint NOT NULL,
    description text,
    gate text,
    route_id text REFERENCES route(id) ON DELETE SET NULL,
    route_short_name text,
    direction_id integer,
    direction_text text,
    terminal text,
    agency_id integer REFERENCES agency(agency_id) ON DELETE SET NULL,
    schedule_relationship text
);

CREATE TABLE IF NOT EXISTS direction (
     direction_id integer PRIMARY KEY,
     direction_name text
);

CREATE TABLE IF NOT EXISTS feature (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    type text,
    route_id text REFERENCES route(id) ON DELETE SET NULL,
    alert_id text,
    direction_id integer REFERENCES direction(direction_id) ON DELETE SET NULL,
    geometry_type text
);

CREATE TABLE IF NOT EXISTS place (
    place_code text PRIMARY KEY,
    description text
);

CREATE TABLE IF NOT EXISTS problem_details (
    id uuid PRIMARY KEY DEFAULT gen_random_uuid(),
    type text,
    title text,
    status integer,
    detail text,
    instance text
);

-- indexes --
CREATE INDEX IF NOT EXISTS idx_departure_stop_time ON departure(stop_id, departure_time);
CREATE INDEX IF NOT EXISTS idx_departure_route_time ON departure(route_id, departure_time);
CREATE INDEX IF NOT EXISTS idx_departure_trip_id ON departure(trip_id);
CREATE INDEX IF NOT EXISTS idx_departure_trip_location on location(trip_id, location_time)
CREATE INDEX IF NOT EXISTS idx_feature_route_id ON feature(route_id);
CREATE INDEX IF NOT EXISTS idx_feature_alert_id ON feature(alert_id);
CREATE INDEX IF NOT EXISTS idx_feature_direction_id ON feature(direction_id);
