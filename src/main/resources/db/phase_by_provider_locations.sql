-- phase_by — Location-aware discovery (owner brief 2026-09-29, "LOCATION-AWARE
-- DISCOVERY + MAP FEATURE").
--
-- A client's position is search input only: it arrives as query parameters on
-- the discovery endpoints, is used to compute distances, and is never stored.
-- What is stored here is the other side — each provider's FIXED registered
-- location, set by the provider on their own profile (a pin on a map) and
-- never by anything a client sends.
--
-- gyms.latitude / gyms.longitude   already existed (phase 0, never filled in:
--   sign-up sent nulls). Kept as the gym's location; only constrained here.
-- coach_profiles.latitude / .longitude   new. Where the coach trains. A
--   gym-employed coach who has not set one is shown at their gym's location
--   (derived at read time, not copied, so there is one source of truth).
--
-- Both columns of a pair are set together or not at all, and within WGS84
-- range. Existing rows have no coordinates and keep none: nothing is guessed
-- from an address. A provider without a location still appears in discovery,
-- just without a distance or a map pin.
--
-- No spatial index: FitLink is Alexandria-only and discovery already reads the
-- approved-provider list in one query; the distance is computed over that list
-- in one pass (GeoDistance). Revisit (bounding-box index or PostGIS) if the
-- provider count grows into the thousands.
--
-- Idempotent.

BEGIN;

ALTER TABLE coach_profiles ADD COLUMN IF NOT EXISTS latitude  DOUBLE PRECISION;
ALTER TABLE coach_profiles ADD COLUMN IF NOT EXISTS longitude DOUBLE PRECISION;

ALTER TABLE gyms DROP CONSTRAINT IF EXISTS chk_gyms_location;
ALTER TABLE gyms ADD CONSTRAINT chk_gyms_location CHECK (
    (latitude IS NULL AND longitude IS NULL)
    OR (latitude IS NOT NULL AND longitude IS NOT NULL
        AND latitude  BETWEEN -90  AND 90
        AND longitude BETWEEN -180 AND 180));

ALTER TABLE coach_profiles DROP CONSTRAINT IF EXISTS chk_coach_profiles_location;
ALTER TABLE coach_profiles ADD CONSTRAINT chk_coach_profiles_location CHECK (
    (latitude IS NULL AND longitude IS NULL)
    OR (latitude IS NOT NULL AND longitude IS NOT NULL
        AND latitude  BETWEEN -90  AND 90
        AND longitude BETWEEN -180 AND 180));

COMMIT;
