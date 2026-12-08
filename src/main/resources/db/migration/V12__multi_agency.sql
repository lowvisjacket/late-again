-- More than one transit agency (Metro Transit, Rochester Public Transit).
-- Every row says which feed it came from. Existing rows are all Metro Transit, hence the default.
-- Ids from feeds other than Metro carry a prefix (for example 'rpt:2'), because both agencies
-- have a route 2 and a bus 307; Metro ids stay unprefixed so nothing already stored changes.

ALTER TABLE route ADD COLUMN IF NOT EXISTS feed text NOT NULL DEFAULT 'metro';
ALTER TABLE stop ADD COLUMN IF NOT EXISTS feed text NOT NULL DEFAULT 'metro';
ALTER TABLE location ADD COLUMN IF NOT EXISTS feed text NOT NULL DEFAULT 'metro';
ALTER TABLE route_delay ADD COLUMN IF NOT EXISTS feed text NOT NULL DEFAULT 'metro';
ALTER TABLE shape_point ADD COLUMN IF NOT EXISTS feed text NOT NULL DEFAULT 'metro';

-- Route.agency_id is Metro's numeric NexTrip agency. Other feeds have no such number.
ALTER TABLE route ALTER COLUMN agency_id DROP NOT NULL;

-- Rochester stop ids are text ('0:4039'), so stop ids become text everywhere.
ALTER TABLE departure DROP CONSTRAINT IF EXISTS departure_stop_id_fkey;
ALTER TABLE stop ALTER COLUMN stop_id TYPE text USING stop_id::text;
ALTER TABLE departure ALTER COLUMN stop_id TYPE text USING stop_id::text;
ALTER TABLE departure
    ADD CONSTRAINT departure_stop_id_fkey FOREIGN KEY (stop_id) REFERENCES stop(stop_id) ON DELETE CASCADE;

CREATE INDEX IF NOT EXISTS idx_route_feed ON route(feed);
CREATE INDEX IF NOT EXISTS idx_stop_feed ON stop(feed);
CREATE INDEX IF NOT EXISTS idx_location_feed_time ON location(feed, location_time);
CREATE INDEX IF NOT EXISTS idx_route_delay_feed_sampled_at ON route_delay(feed, sampled_at);
CREATE INDEX IF NOT EXISTS idx_shape_point_feed ON shape_point(feed);
