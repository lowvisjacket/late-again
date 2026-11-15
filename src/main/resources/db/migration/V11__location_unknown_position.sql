-- The feed sends 0,0 when a vehicle has no GPS fix. We store that as unknown (NULL) instead of a point off West Africa.
ALTER TABLE location ALTER COLUMN latitude DROP NOT NULL;
ALTER TABLE location ALTER COLUMN longitude DROP NOT NULL;
-- clean up rows already stored from before this rule
UPDATE location SET latitude = NULL, longitude = NULL WHERE latitude = 0 AND longitude = 0;
