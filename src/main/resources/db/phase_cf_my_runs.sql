-- phase_cf — My Runs keeps the client's runs (owner brief 2026-10-07).
--
-- Until now My Runs fetched Strava live on every view and stored nothing. The
-- owner reversed that: an imported run is FitLink's record, readable with
-- Strava disconnected, revoked or down.
--
--   runs                    one row per run, any source (STRAVA now, MANUAL
--                           later). (user_id, source, source_activity_id) is
--                           unique, so an import can only ever update.
--   fitness_webhook_events  Strava's push events, stored on receipt and
--                           processed by a job (Strava wants a 200 within 2 s).
--   fitness_connections     + last sync time and outcome; one FitLink account
--                           per Strava athlete.
--
-- Retention is configuration, not schema: see fitlink.fitness.runs.* in
-- application.properties.
--
-- Idempotent.

BEGIN;

-- ── fitness_connections ─────────────────────────────────────────────────────
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS last_sync_at TIMESTAMP;
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS last_sync_status VARCHAR(10);
DO $$ BEGIN
    ALTER TABLE fitness_connections ADD CONSTRAINT chk_fitness_connections_sync_status
        CHECK (last_sync_status IS NULL OR last_sync_status IN ('OK', 'FAILED'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- One FitLink account per Strava athlete. Replaces the plain lookup index of
-- the same columns (webhooks resolve an athlete id to its connection).
DROP INDEX IF EXISTS idx_fitness_connections_provider_user;
CREATE UNIQUE INDEX IF NOT EXISTS uq_fitness_connections_provider_user
    ON fitness_connections (provider, provider_user_id);

-- ── runs ────────────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS runs (
    id                          BIGSERIAL PRIMARY KEY,
    user_id                     BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    source                      VARCHAR(10) NOT NULL,
    -- The provider's id for the activity; NULL for a manual run.
    source_activity_id          VARCHAR(64),
    name                        VARCHAR(255),
    sport_type                  VARCHAR(40),
    start_time                  TIMESTAMP NOT NULL,
    distance_meters             DOUBLE PRECISION,
    moving_time_seconds         INTEGER,
    elapsed_time_seconds        INTEGER,
    average_speed_mps           DOUBLE PRECISION,
    max_speed_mps               DOUBLE PRECISION,
    total_elevation_gain_meters DOUBLE PRECISION,
    average_heartrate           DOUBLE PRECISION,
    max_heartrate               DOUBLE PRECISION,
    calories                    DOUBLE PRECISION,
    start_latitude              DOUBLE PRECISION,
    start_longitude             DOUBLE PRECISION,
    end_latitude                DOUBLE PRECISION,
    end_longitude               DOUBLE PRECISION,
    -- Google encoded polyline, as Strava sends it (map.summary_polyline).
    route_polyline              TEXT,
    description                 TEXT,
    -- Set when the source reports the activity deleted. The row is kept and
    -- hidden while fitlink.fitness.runs.keep-source-deleted is true.
    source_deleted_at           TIMESTAMP,
    created_at                  TIMESTAMP NOT NULL DEFAULT now(),
    updated_at                  TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT chk_runs_source CHECK (source IN ('STRAVA', 'MANUAL')),
    CONSTRAINT chk_runs_source_id CHECK (source = 'MANUAL' OR source_activity_id IS NOT NULL),
    CONSTRAINT chk_runs_distance CHECK (distance_meters IS NULL OR distance_meters >= 0),
    CONSTRAINT chk_runs_moving CHECK (moving_time_seconds IS NULL OR moving_time_seconds >= 0)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_runs_user_source_activity
    ON runs (user_id, source, source_activity_id);
-- My Runs lists and totals one client's visible runs by date.
CREATE INDEX IF NOT EXISTS idx_runs_user_start
    ON runs (user_id, start_time DESC) WHERE source_deleted_at IS NULL;

-- ── fitness_webhook_events ──────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS fitness_webhook_events (
    id               BIGSERIAL PRIMARY KEY,
    provider         VARCHAR(20) NOT NULL,
    object_type      VARCHAR(20) NOT NULL,
    object_id        VARCHAR(64) NOT NULL,
    aspect_type      VARCHAR(10) NOT NULL,
    owner_id         VARCHAR(64) NOT NULL,
    -- Strava's "updates" object, as received (small JSON).
    updates          VARCHAR(1000),
    event_time       TIMESTAMP,
    received_at      TIMESTAMP NOT NULL DEFAULT now(),
    status           VARCHAR(10) NOT NULL DEFAULT 'PENDING',
    attempts         INTEGER NOT NULL DEFAULT 0,
    processed_at     TIMESTAMP,
    last_error       VARCHAR(255),
    CONSTRAINT chk_fitness_webhook_events_provider CHECK (provider = 'STRAVA'),
    CONSTRAINT chk_fitness_webhook_events_status
        CHECK (status IN ('PENDING', 'DONE', 'IGNORED', 'FAILED'))
);
CREATE INDEX IF NOT EXISTS idx_fitness_webhook_events_pending
    ON fitness_webhook_events (received_at) WHERE status = 'PENDING';
-- Strava retries an event it thinks was missed: the same event is stored once.
CREATE UNIQUE INDEX IF NOT EXISTS uq_fitness_webhook_events_event
    ON fitness_webhook_events (provider, object_type, object_id, aspect_type, owner_id, event_time);

COMMIT;
