-- vehicle ids now come from the GTFS feed (e.g. "1101"), not generated UUIDs
ALTER TABLE location DROP CONSTRAINT IF EXISTS location_vehicle_id_fkey;

ALTER TABLE vehicle ALTER COLUMN id DROP DEFAULT;
ALTER TABLE vehicle ALTER COLUMN id TYPE text USING id::text;
ALTER TABLE location ALTER COLUMN vehicle_id TYPE text USING vehicle_id::text;

ALTER TABLE location
    ADD CONSTRAINT location_vehicle_id_fkey FOREIGN KEY (vehicle_id) REFERENCES vehicle(id);
