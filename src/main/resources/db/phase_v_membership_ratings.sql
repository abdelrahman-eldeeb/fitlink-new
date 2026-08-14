-- =====================================================================
-- phase_v_membership_ratings.sql
--
-- Lets a client rate a membership once it has run out, the way they can
-- already rate a coach's package.
--
--   gym_ratings.client_membership_id
--
-- A second source on the existing table rather than a table of its own —
-- the same shape coach_ratings already uses for its booking/class pair.
-- A membership is a gym product, so its stars belong in the gym's
-- average, and putting them here means the gym profile, search ranking
-- and blended score pick them up with no further wiring.
--
-- Exactly one source is set per row, enforced below.
-- =====================================================================

BEGIN;

ALTER TABLE gym_ratings
    ALTER COLUMN class_registration_id DROP NOT NULL;

ALTER TABLE gym_ratings
    ADD COLUMN IF NOT EXISTS client_membership_id BIGINT;

ALTER TABLE gym_ratings
    DROP CONSTRAINT IF EXISTS fk_gym_ratings_membership;
ALTER TABLE gym_ratings
    ADD CONSTRAINT fk_gym_ratings_membership
        FOREIGN KEY (client_membership_id) REFERENCES client_memberships(id);

-- One rating per membership, matching the one-per-class-registration rule.
DROP INDEX IF EXISTS uq_gym_ratings_membership;
CREATE UNIQUE INDEX uq_gym_ratings_membership
    ON gym_ratings (client_membership_id)
    WHERE client_membership_id IS NOT NULL;

-- A rating comes from a class or from a membership, never both and never
-- neither.
ALTER TABLE gym_ratings
    DROP CONSTRAINT IF EXISTS ck_gym_ratings_one_source;
ALTER TABLE gym_ratings
    ADD CONSTRAINT ck_gym_ratings_one_source
        CHECK ((class_registration_id IS NOT NULL) <> (client_membership_id IS NOT NULL));

COMMIT;
