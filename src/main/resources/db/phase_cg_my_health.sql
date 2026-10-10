-- phase_cg — My Health: WHOOP as a health data source (owner brief 2026-10-08).
--
-- Prepared before WHOOP API access exists. The schema is provider-neutral:
-- WHOOP is the first source, the tables do not name it.
--
--   fitness_connections   + WHOOP as a provider; the client's "share My Health
--                           with my coaches" switch (OFF until they turn it on);
--                           why a reconnect is needed (EXPIRED / REVOKED); when a
--                           sync started (SYNCING) and how the last one failed.
--   health_days            one row per physiological day (a WHOOP cycle):
--                           day strain, the recovery scored for it, and the main
--                           sleep that ended it. (user, provider, cycle id) is
--                           unique, so a sync or a webhook can only update.
--   health_workouts        one row per recorded workout.
--   oauth_states           + WHOOP (consent-flow state is per provider).
--   fitness_webhook_events + WHOOP; trace_id, which WHOOP sends to dedupe its
--                           own retries.
--
-- Disconnecting deletes the client's health rows (owner, 2026-09-26): nothing
-- here outlives the grant. The rows also go with the user (ON DELETE CASCADE).
--
-- Idempotent.

BEGIN;

-- ── fitness_connections ─────────────────────────────────────────────────────
ALTER TABLE fitness_connections DROP CONSTRAINT IF EXISTS chk_fitness_connections_provider;
ALTER TABLE fitness_connections ADD CONSTRAINT chk_fitness_connections_provider
    CHECK (provider IN ('STRAVA', 'WHOOP'));

ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS share_with_coaches BOOLEAN NOT NULL DEFAULT false;
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS reauth_reason VARCHAR(10);
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS sync_started_at TIMESTAMP;
ALTER TABLE fitness_connections ADD COLUMN IF NOT EXISTS last_sync_error VARCHAR(20);
DO $$ BEGIN
    ALTER TABLE fitness_connections ADD CONSTRAINT chk_fitness_connections_reauth_reason
        CHECK (reauth_reason IS NULL OR reauth_reason IN ('EXPIRED', 'REVOKED'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;
DO $$ BEGIN
    ALTER TABLE fitness_connections ADD CONSTRAINT chk_fitness_connections_sync_error
        CHECK (last_sync_error IS NULL OR last_sync_error IN ('UNAUTHORIZED', 'RATE_LIMITED', 'UNAVAILABLE'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- ── oauth_states ────────────────────────────────────────────────────────────
-- The consent-flow state rows are per provider too.
ALTER TABLE oauth_states DROP CONSTRAINT IF EXISTS chk_oauth_states_provider;
ALTER TABLE oauth_states ADD CONSTRAINT chk_oauth_states_provider
    CHECK (provider IN ('STRAVA', 'WHOOP'));

-- ── health_days ─────────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS health_days (
    id                        BIGSERIAL PRIMARY KEY,
    user_id                   BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider                  VARCHAR(20) NOT NULL,
    -- The provider's id for the day (WHOOP cycle id).
    source_cycle_id           VARCHAR(64) NOT NULL,
    cycle_start               TIMESTAMP NOT NULL,
    -- NULL while the day is still going (WHOOP's current cycle).
    cycle_end                 TIMESTAMP,
    day_strain                DOUBLE PRECISION,
    average_heart_rate        INTEGER,
    max_heart_rate            INTEGER,
    kilojoules                DOUBLE PRECISION,
    recovery_score            INTEGER,
    hrv_rmssd_ms              DOUBLE PRECISION,
    resting_heart_rate        INTEGER,
    spo2_percent              DOUBLE PRECISION,
    skin_temp_celsius         DOUBLE PRECISION,
    -- The main (not nap) sleep that ended this day. Its id is what WHOOP's
    -- recovery and sleep webhooks name.
    source_sleep_id           VARCHAR(64),
    sleep_start               TIMESTAMP,
    sleep_end                 TIMESTAMP,
    -- Light + slow-wave + REM; in bed minus awake and no-data.
    sleep_duration_ms         BIGINT,
    time_in_bed_ms            BIGINT,
    sleep_performance_percent DOUBLE PRECISION,
    sleep_efficiency_percent  DOUBLE PRECISION,
    respiratory_rate          DOUBLE PRECISION,
    created_at                TIMESTAMP NOT NULL DEFAULT now(),
    updated_at                TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT chk_health_days_provider CHECK (provider IN ('WHOOP')),
    CONSTRAINT chk_health_days_recovery CHECK (recovery_score IS NULL OR recovery_score BETWEEN 0 AND 100),
    CONSTRAINT chk_health_days_strain CHECK (day_strain IS NULL OR day_strain >= 0)
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_health_days_user_cycle
    ON health_days (user_id, provider, source_cycle_id);
-- My Health reads one client's latest days.
CREATE INDEX IF NOT EXISTS idx_health_days_user_start ON health_days (user_id, cycle_start DESC);
CREATE INDEX IF NOT EXISTS idx_health_days_sleep ON health_days (user_id, provider, source_sleep_id)
    WHERE source_sleep_id IS NOT NULL;

-- ── health_workouts ─────────────────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS health_workouts (
    id                  BIGSERIAL PRIMARY KEY,
    user_id             BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    provider            VARCHAR(20) NOT NULL,
    source_workout_id   VARCHAR(64) NOT NULL,
    sport_name          VARCHAR(60),
    started_at          TIMESTAMP NOT NULL,
    ended_at            TIMESTAMP,
    strain              DOUBLE PRECISION,
    average_heart_rate  INTEGER,
    max_heart_rate      INTEGER,
    kilojoules          DOUBLE PRECISION,
    distance_meters     DOUBLE PRECISION,
    created_at          TIMESTAMP NOT NULL DEFAULT now(),
    updated_at          TIMESTAMP NOT NULL DEFAULT now(),
    CONSTRAINT chk_health_workouts_provider CHECK (provider IN ('WHOOP'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uq_health_workouts_user_source
    ON health_workouts (user_id, provider, source_workout_id);
CREATE INDEX IF NOT EXISTS idx_health_workouts_user_start ON health_workouts (user_id, started_at DESC);

-- ── fitness_webhook_events ──────────────────────────────────────────────────
ALTER TABLE fitness_webhook_events DROP CONSTRAINT IF EXISTS chk_fitness_webhook_events_provider;
ALTER TABLE fitness_webhook_events ADD CONSTRAINT chk_fitness_webhook_events_provider
    CHECK (provider IN ('STRAVA', 'WHOOP'));
ALTER TABLE fitness_webhook_events ADD COLUMN IF NOT EXISTS trace_id VARCHAR(100);
-- WHOOP retries a delivery up to five times; each carries the same trace_id.
CREATE UNIQUE INDEX IF NOT EXISTS uq_fitness_webhook_events_trace
    ON fitness_webhook_events (provider, trace_id) WHERE trace_id IS NOT NULL;

COMMIT;
