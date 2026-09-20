-- phase_bn — suspension appeals: every suspension has a reason and a date, and
-- an appeal records what it was against.
--
-- Owner decision 2026-09-20: a suspended client, coach or gym can appeal the
-- reason they were suspended, and an admin decides whether to reinstate. The
-- appeals table (US-36) already existed but no suspended account could reach
-- it; this adds what the appeal screen and the admin queue need.
--
--   users.suspended_at        when the current suspension began ("suspended
--                             since"). Null while ACTIVE, and on suspensions
--                             from before this phase — nobody wrote it down.
--   appeals.suspension_reason the reason the account was suspended at the time
--                             of the appeal, copied, so a history of appeals
--                             still says what each one was against after the
--                             account is reinstated and suspended again.
--   appeals.status            gains CLOSED: the suspension ended some other way
--                             (lifted by an admin from the user list, or timed
--                             out) while the appeal was open. Nobody decided it.
--   one PENDING per account   a partial unique index — the service checks
--                             first, this makes two racing submits impossible.
--
-- Suspended accounts with no recorded reason get one, so the screen never
-- shows a suspension without a why (none existed locally when this was written).
--
-- Idempotent.

BEGIN;

ALTER TABLE users ADD COLUMN IF NOT EXISTS suspended_at timestamp without time zone;

ALTER TABLE appeals ADD COLUMN IF NOT EXISTS suspension_reason character varying(500);

UPDATE users SET suspension_reason = 'Suspended by an admin (no reason was recorded).'
 WHERE status = 'SUSPENDED' AND suspension_reason IS NULL;

ALTER TABLE appeals DROP CONSTRAINT IF EXISTS appeals_status_check;
ALTER TABLE appeals ADD CONSTRAINT appeals_status_check
    CHECK (status::text = ANY (ARRAY['PENDING', 'APPROVED', 'REJECTED', 'CLOSED']::text[]));

CREATE UNIQUE INDEX IF NOT EXISTS uq_appeals_one_pending_per_user
    ON appeals (user_id) WHERE status = 'PENDING';

COMMIT;
