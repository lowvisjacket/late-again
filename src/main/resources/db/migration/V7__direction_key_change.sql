-- feature.direction_id pointed at direction(direction_id); that key is going away, so drop the FK
-- (feature.direction_id stays as a plain column).
ALTER TABLE feature DROP CONSTRAINT IF EXISTS feature_direction_id_fkey;

-- old rows have no route, so they cannot get the new key; getRoutes() reloads them
DELETE FROM direction;

ALTER TABLE direction ADD COLUMN IF NOT EXISTS route_id text NOT NULL;
ALTER TABLE direction ADD COLUMN IF NOT EXISTS direction_id text;
ALTER TABLE direction DROP CONSTRAINT direction_pkey;
ALTER TABLE direction ADD PRIMARY KEY (route_id, direction_id);


CREATE INDEX IF NOT EXISTS direction_composite_key_index ON direction(route_id, direction_id);
CREATE INDEX IF NOT EXISTS location_vehicle_id_and_time on location(vehicle_id, location_time DESC);
DROP INDEX IF EXISTS direction_composite_key_index;