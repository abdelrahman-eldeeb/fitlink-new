-- phase_bo — the booking lifecycle: UPCOMING → ACTIVE → ATTENDED → COMPLETED,
-- plus the admin's CANCELLED and NO_SHOW (owner decision 2026-09-23).
--
-- What is stored and what is derived:
--   bookings.status stays the stored state — CONFIRMED (live), COMPLETED,
--   CANCELLED — and gains NO_SHOW. UPCOMING / ACTIVE / ATTENDED are all
--   CONFIRMED rows told apart on the server by the start time and attended_at
--   (BookingLifecycleStatus). Nothing needs a job to flip them, so a booking is
--   ACTIVE the instant its start time passes, on every device.
--
--   bookings.attended_at        when the booking's own QR was scanned (or an
--                               admin corrected it to attended). Backfilled
--                               from qr_credentials.used_at.
--   bookings.completed_at       when it was marked completed.
--   bookings.cancelled_at/_by   CLIENT | COACH | ADMIN | SYSTEM. Null on
--                               cancellations from before this phase.
--   bookings.no_show_at         when admin marked it a no-show.
--   bookings.package_session_forfeited
--                               a no-show on a package booking whose code was
--                               never scanned takes the session it reserved;
--                               this says so, so an admin refund or correction
--                               can give exactly that one back.
--   bookings.admin_refunded_at/_amount
--                               the admin's manual refund of a cancelled or
--                               no-show booking — once, and never auto.
--   client_profiles.no_show_strikes
--                               one per booking marked NO_SHOW (the client
--                               counterpart of coach_profiles.cancellation_strikes).
--   booking_status_changes      each admin status change and refund, for the
--                               admin booking screen's history. The audit log
--                               (fitlink.audit) gets the same event.
--
-- completed_by gains "ADMIN" (its check constraint is widened below). The auto-completion job that
-- wrote "SYSTEM" is removed: a session's end time no longer completes it.
--
-- Idempotent.

BEGIN;

ALTER TABLE bookings DROP CONSTRAINT IF EXISTS bookings_status_check;
ALTER TABLE bookings ADD CONSTRAINT bookings_status_check
    CHECK (status::text = ANY (ARRAY['CONFIRMED', 'CANCELLED', 'COMPLETED', 'NO_SHOW']::text[]));

ALTER TABLE bookings ADD COLUMN IF NOT EXISTS attended_at timestamp without time zone;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS completed_at timestamp without time zone;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS cancelled_at timestamp without time zone;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS cancelled_by character varying(10);
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS no_show_at timestamp without time zone;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS package_session_forfeited boolean NOT NULL DEFAULT false;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS admin_refunded_at timestamp without time zone;
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS admin_refund_amount numeric(10,2);

-- completed_by was checked to COACH | CLIENT | SYSTEM; an admin correction writes ADMIN.
ALTER TABLE bookings DROP CONSTRAINT IF EXISTS bookings_completed_by_check;
ALTER TABLE bookings ADD CONSTRAINT bookings_completed_by_check
    CHECK (completed_by IS NULL OR completed_by::text = ANY (ARRAY['COACH', 'CLIENT', 'SYSTEM', 'ADMIN']::text[]));

ALTER TABLE bookings DROP CONSTRAINT IF EXISTS chk_bookings_cancelled_by;
ALTER TABLE bookings ADD CONSTRAINT chk_bookings_cancelled_by
    CHECK (cancelled_by IS NULL OR cancelled_by::text = ANY (ARRAY['CLIENT', 'COACH', 'ADMIN', 'SYSTEM']::text[]));

-- A scanned booking has been attended; say when.
UPDATE bookings b SET attended_at = q.used_at
  FROM qr_credentials q
 WHERE q.booking_id = b.id AND q.status = 'USED' AND q.used_at IS NOT NULL
   AND b.attended_at IS NULL;

ALTER TABLE client_profiles ADD COLUMN IF NOT EXISTS no_show_strikes integer NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS booking_status_changes (
    id              bigserial PRIMARY KEY,
    booking_id      bigint NOT NULL REFERENCES bookings(id),
    from_status     character varying(12) NOT NULL,
    to_status       character varying(12) NOT NULL,
    actor_user_id   bigint REFERENCES users(id),
    reason          character varying(500),
    changed_at      timestamp without time zone NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_booking_status_changes_booking ON booking_status_changes (booking_id);
CREATE INDEX IF NOT EXISTS idx_booking_status_changes_actor ON booking_status_changes (actor_user_id);

-- The admin list filters and sorts by start time.
CREATE INDEX IF NOT EXISTS idx_bookings_scheduled_start ON bookings (scheduled_start);

COMMIT;
