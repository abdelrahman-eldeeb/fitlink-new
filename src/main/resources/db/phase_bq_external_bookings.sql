-- phase_bq — external bookings: someone the coach or gym booked directly,
-- outside FitLink, holding one place (owner request 2026-09-24).
--
-- Not a second booking system. An external booking is a row in the same
-- table as a FitLink one — bookings for a coach's slot, class_registrations
-- for a gym's class — so every seat count that already reads those tables
-- (SlotCapacityService, class_schedules.available_slots) counts it with no
-- second source of occupancy.
--
-- What makes it external:
--   booking_source = 'EXTERNAL'  (every existing row is 'FITLINK')
--   client_profile_id IS NULL    — there is no FitLink account, and none is made
--   external_client_name / external_client_phone — all the coach or gym enters
--   payment_confirmation_status = 'NOT_APPLICABLE' — FitLink took no money and
--     settles none; every money path keys off PENDING or CONFIRMED and so
--     passes it by
--   no package, no membership, no payment method.
-- The shape checks below hold the two kinds apart in the database, so a
-- FitLink booking can never lose its client and an external one can never
-- pick up an entitlement.
--
-- Idempotent.

BEGIN;

-- ── bookings (a coach's session slot) ───────────────────────────────────────

ALTER TABLE bookings ADD COLUMN IF NOT EXISTS booking_source character varying(10) NOT NULL DEFAULT 'FITLINK';
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS external_client_name character varying(100);
ALTER TABLE bookings ADD COLUMN IF NOT EXISTS external_client_phone character varying(20);
ALTER TABLE bookings ALTER COLUMN client_profile_id DROP NOT NULL;

-- 'NOT_APPLICABLE' is 14 characters; the column was sized for 'CONFIRMED'.
ALTER TABLE bookings ALTER COLUMN payment_confirmation_status TYPE character varying(20);
ALTER TABLE bookings DROP CONSTRAINT IF EXISTS chk_bookings_payment_confirmation;
ALTER TABLE bookings ADD CONSTRAINT chk_bookings_payment_confirmation CHECK (
    payment_confirmation_status IN ('PENDING', 'CONFIRMED', 'REJECTED', 'NOT_APPLICABLE'));

ALTER TABLE bookings DROP CONSTRAINT IF EXISTS chk_bookings_source_shape;
ALTER TABLE bookings ADD CONSTRAINT chk_bookings_source_shape CHECK (
    (booking_source = 'FITLINK'
        AND client_profile_id IS NOT NULL
        AND external_client_name IS NULL AND external_client_phone IS NULL
        AND payment_confirmation_status <> 'NOT_APPLICABLE')
 OR (booking_source = 'EXTERNAL'
        AND client_profile_id IS NULL
        AND external_client_name IS NOT NULL AND external_client_phone IS NOT NULL
        AND payment_confirmation_status = 'NOT_APPLICABLE'
        AND payment_method IS NULL
        AND client_package_id IS NULL AND client_membership_id IS NULL
        AND price = 0));

-- ── class_registrations (a gym's class) ─────────────────────────────────────

ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS booking_source character varying(10) NOT NULL DEFAULT 'FITLINK';
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS external_client_name character varying(100);
ALTER TABLE class_registrations ADD COLUMN IF NOT EXISTS external_client_phone character varying(20);
ALTER TABLE class_registrations ALTER COLUMN client_profile_id DROP NOT NULL;
-- An external place was paid for (if at all) outside FitLink: no method.
ALTER TABLE class_registrations ALTER COLUMN payment_method DROP NOT NULL;

ALTER TABLE class_registrations ALTER COLUMN payment_confirmation_status TYPE character varying(20);
ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS chk_class_reg_payment_confirmation;
ALTER TABLE class_registrations ADD CONSTRAINT chk_class_reg_payment_confirmation CHECK (
    payment_confirmation_status IN ('PENDING', 'CONFIRMED', 'REJECTED', 'NOT_APPLICABLE'));

-- Was (payment_method = 'MEMBERSHIP') = (client_membership_id IS NOT NULL),
-- which a NULL method turns into NULL — i.e. passes. Spelled out instead.
ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS chk_class_reg_membership_shape;
ALTER TABLE class_registrations ADD CONSTRAINT chk_class_reg_membership_shape CHECK (
    (payment_method IS NOT DISTINCT FROM 'MEMBERSHIP') = (client_membership_id IS NOT NULL));

ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS chk_class_reg_source_shape;
ALTER TABLE class_registrations ADD CONSTRAINT chk_class_reg_source_shape CHECK (
    (booking_source = 'FITLINK'
        AND client_profile_id IS NOT NULL
        AND payment_method IS NOT NULL
        AND external_client_name IS NULL AND external_client_phone IS NULL
        AND payment_confirmation_status <> 'NOT_APPLICABLE')
 OR (booking_source = 'EXTERNAL'
        AND client_profile_id IS NULL
        AND external_client_name IS NOT NULL AND external_client_phone IS NOT NULL
        AND payment_confirmation_status = 'NOT_APPLICABLE'
        AND payment_method IS NULL
        AND client_membership_id IS NULL
        AND COALESCE(price_egp, 0) = 0));

COMMIT;
