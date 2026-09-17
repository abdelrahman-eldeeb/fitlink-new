-- phase_at — a promo code's expiry date is its last valid day
--
-- Owner decision, 2026-09-14 (HANDOFF §0.0): a code an admin sets to expire on
-- 31 December works until the end of 31 December, Cairo time.
--
-- The admin form sent midnight at the START of the picked day, and redemption
-- refuses a code once expires_at is before now, so every such code died a day
-- early. The form now sends 23:59:59 on the picked day. This moves codes
-- already saved at midnight onto the same rule.
--
-- Scope: codes whose expiry is exactly midnight and that no client owns.
-- Referral welcome codes (owner_client_profile_id set) expire at now() + N
-- days, to the second, and are left alone.
--
-- Data only, no schema change, so the baseline is untouched. Re-runnable: a
-- moved code is no longer at midnight, so a second run changes nothing.

BEGIN;

SET LOCAL TIME ZONE 'Africa/Cairo';

UPDATE promo_codes
   SET expires_at = expires_at + interval '1 day' - interval '1 second'
 WHERE expires_at IS NOT NULL
   AND expires_at::time = time '00:00:00'
   AND owner_client_profile_id IS NULL;

COMMIT;
