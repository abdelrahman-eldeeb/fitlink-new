-- ═══════════════════════════════════════════════════════════════════════════
-- Wearables are dropped; Strava is the only fitness provider.
--
-- GARMIN and FITBIT were declared as WEARABLE sources feeding a "My Health"
-- view. Neither ever had a provider implementation — they were enum constants
-- and a CHECK constraint, nothing more — and the product direction changed:
-- FitLink's own workout plans are the source of truth for what a client should
-- do, so the only outside data worth pulling in is the runs they recorded.
--
-- Safe to run: both tables were empty when this was written, and the DELETEs
-- below make that explicit rather than assumed. If a future environment does
-- hold Garmin or Fitbit rows, they are connections to providers whose code no
-- longer exists — dead either way.
-- ═══════════════════════════════════════════════════════════════════════════

BEGIN;

-- Any row for a provider the application can no longer construct. A stale
-- oauth_state is a dangling half-finished connect; a stale fitness_connection
-- holds an encrypted token for a provider nothing will ever call again.
DELETE FROM oauth_states        WHERE provider IN ('GARMIN', 'FITBIT');
DELETE FROM fitness_connections WHERE provider IN ('GARMIN', 'FITBIT');

-- Narrow both CHECKs to what the enum now allows, so the database and
-- FitnessProviderType agree on the set of legal values. Dropping by name and
-- recreating is deliberate: ALTER ... DROP CONSTRAINT IF EXISTS keeps this
-- runnable on an environment where an earlier hand-run script named it
-- differently or never added it.
ALTER TABLE oauth_states        DROP CONSTRAINT IF EXISTS chk_oauth_states_provider;
ALTER TABLE fitness_connections DROP CONSTRAINT IF EXISTS chk_fitness_connections_provider;

ALTER TABLE oauth_states
    ADD CONSTRAINT chk_oauth_states_provider
    CHECK (provider IN ('STRAVA'));

ALTER TABLE fitness_connections
    ADD CONSTRAINT chk_fitness_connections_provider
    CHECK (provider IN ('STRAVA'));

COMMIT;
