-- phase_ce — a coach with no FitLink gym is independent (owner brief
-- 2026-10-05, coach sign-up location rules).
--
-- Every writer of is_independent except sign-up already kept it equal to
-- "affiliated_gym_id IS NULL": hiring sets false with the gym, removal sets
-- true and clears it. Sign-up used to store the coach's yes/no answer instead,
-- so a coach whose gym is not on FitLink (affiliated_gym_name only) was saved
-- as not independent — hidden from gym job offers and shown a gym share on
-- their bookings. Sign-up now stores is_independent = (no FitLink gym); this
-- brings the rows written before that into line. affiliated_gym_name is kept:
-- it is the "trains at" text, not a relationship.
--
-- Data only, no schema change. Idempotent.

BEGIN;

UPDATE coach_profiles
   SET is_independent = true
 WHERE affiliated_gym_id IS NULL
   AND is_independent = false;

COMMIT;
