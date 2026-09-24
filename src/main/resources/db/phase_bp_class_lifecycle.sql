-- phase_bp — class places follow the booking lifecycle (owner, 2026-09-24:
-- "extend to classes too, the exact same rules"; phase_bo did sessions).
--
--   UPCOMING → ACTIVE (class start) → ATTENDED (the place's QR scanned) →
--   COMPLETED (the class's coach marks it — or the gym, for a class with no
--   coach). Admin: any state to any state; CANCELLED / NO_SHOW hidden from
--   client, coach and gym.
--
-- class_registrations.status:
--   ATTENDED used to be stored and meant "done" — set by the coach, the gym,
--   the client rating the class, or a job 30 minutes after the end. Those
--   rows become COMPLETED, which is what every reader of ATTENDED meant
--   (ratings, the gym's access to the client, reports). ATTENDED is no longer
--   stored: it is REGISTERED + attended_at, derived on the server like a
--   session's. NO_SHOW is new. FULL (a failed attempt, not a place) stays.
--
-- New columns mirror bookings (phase_bo): attended_at (backfilled from used
-- QR codes), completed_at / completed_by (COACH | GYM | ADMIN | SYSTEM —
-- SYSTEM for places the old job or earlier paths completed), cancelled_at /
-- cancelled_by (CLIENT | GYM | ADMIN | SYSTEM), no_show_at, and the admin's
-- manual refund.
--
-- booking_status_changes also records admin changes to class places: exactly
-- one of booking_id / class_registration_id is set.
--
-- Idempotent.

BEGIN;

ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS class_registrations_status_check;

ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS attended_at timestamp without time zone;
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS completed_at timestamp without time zone;
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS completed_by character varying(10);
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS cancelled_at timestamp without time zone;
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS cancelled_by character varying(10);
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS no_show_at timestamp without time zone;
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS admin_refunded_at timestamp without time zone;
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS admin_refund_amount numeric(10,2);

-- A scanned place was attended; say when.
UPDATE class_registrations r SET attended_at = q.used_at
  FROM qr_credentials q
 WHERE q.class_registration_id = r.id AND q.status = 'USED' AND q.used_at IS NOT NULL
   AND r.attended_at IS NULL;

-- The old "attended" was the finished state.
UPDATE class_registrations SET status = 'COMPLETED', completed_by = COALESCE(completed_by, 'SYSTEM')
 WHERE status = 'ATTENDED';

ALTER TABLE class_registrations ADD CONSTRAINT class_registrations_status_check
    CHECK (status::text = ANY (ARRAY['REGISTERED', 'CANCELLED', 'COMPLETED', 'NO_SHOW', 'FULL']::text[]));

ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS chk_class_reg_completed_by;
ALTER TABLE class_registrations ADD CONSTRAINT chk_class_reg_completed_by
    CHECK (completed_by IS NULL OR completed_by::text = ANY (ARRAY['COACH', 'GYM', 'ADMIN', 'SYSTEM']::text[]));

ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS chk_class_reg_cancelled_by;
ALTER TABLE class_registrations ADD CONSTRAINT chk_class_reg_cancelled_by
    CHECK (cancelled_by IS NULL OR cancelled_by::text = ANY (ARRAY['CLIENT', 'GYM', 'ADMIN', 'SYSTEM']::text[]));

ALTER TABLE booking_status_changes ALTER COLUMN booking_id DROP NOT NULL;
ALTER TABLE booking_status_changes ADD COLUMN IF NOT EXISTS class_registration_id bigint
    REFERENCES class_registrations(id);
ALTER TABLE booking_status_changes DROP CONSTRAINT IF EXISTS chk_status_change_one_subject;
ALTER TABLE booking_status_changes ADD CONSTRAINT chk_status_change_one_subject
    CHECK ((booking_id IS NULL) <> (class_registration_id IS NULL));
CREATE INDEX IF NOT EXISTS idx_booking_status_changes_class_reg
    ON booking_status_changes (class_registration_id);

COMMIT;
