-- One row per (trip, sample): the agency's delay estimate at a trip's next stop, kept for the leaderboard.
CREATE TABLE IF NOT EXISTS route_delay (
    id bigint GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    route_id text,
    trip_id text,
    direction_id integer,
    stop_id text,
    delay_seconds integer NOT NULL,
    sampled_at timestamptz NOT NULL
);

-- serves "delays of a route over a time window", and the cleanup "delete everything older than X"
CREATE INDEX IF NOT EXISTS route_id_and_sampled_at_index ON route_delay(route_id, sampled_at);
CREATE INDEX IF NOT EXISTS route_delay_sampled_at_index ON route_delay(sampled_at);
