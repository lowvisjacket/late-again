-- remaining uuid primary keys become text; generated ones keep a uuid-looking default
ALTER TABLE location ALTER COLUMN id DROP DEFAULT;
ALTER TABLE location ALTER COLUMN id TYPE text USING id::text;

ALTER TABLE alert_message ALTER COLUMN id DROP DEFAULT;
ALTER TABLE alert_message ALTER COLUMN id TYPE text USING id::text;
ALTER TABLE alert_message ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;

ALTER TABLE departure ALTER COLUMN id DROP DEFAULT;
ALTER TABLE departure ALTER COLUMN id TYPE text USING id::text;
ALTER TABLE departure ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;

ALTER TABLE feature ALTER COLUMN id DROP DEFAULT;
ALTER TABLE feature ALTER COLUMN id TYPE text USING id::text;
ALTER TABLE feature ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;

ALTER TABLE problem_details ALTER COLUMN id DROP DEFAULT;
ALTER TABLE problem_details ALTER COLUMN id TYPE text USING id::text;
ALTER TABLE problem_details ALTER COLUMN id SET DEFAULT gen_random_uuid()::text;
