-- =====================================================================
-- phase_r_session_and_class_cash_confirmation.sql
--
-- Extends the cash-confirmation flow that phases K and L gave packages
-- and memberships to the two places still missing it:
--
--   bookings             individual sessions — confirmed by the coach,
--                        or by the gym when the coach is gym-affiliated
--   class_registrations  gym classes — confirmed by the gym
--
-- A VISA payment settles immediately, so it is CONFIRMED on creation.
-- A CASH payment starts PENDING and only counts once whoever took the
-- money says it arrived. REJECTED is terminal.
--
-- Existing rows are backfilled to CONFIRMED: they were made before this
-- flow existed and were treated as paid, so leaving them PENDING would
-- retroactively invalidate live bookings.
-- =====================================================================

BEGIN;

-- ── bookings ─────────────────────────────────────────────────────────
-- payment_method already exists here (phase N); only the confirmation
-- state is new.
ALTER TABLE bookings
    ADD COLUMN IF NOT EXISTS payment_confirmation_status varchar(10);

UPDATE bookings SET payment_confirmation_status = 'CONFIRMED'
 WHERE payment_confirmation_status IS NULL;

ALTER TABLE bookings
    ALTER COLUMN payment_confirmation_status SET NOT NULL,
    ALTER COLUMN payment_confirmation_status SET DEFAULT 'CONFIRMED';

ALTER TABLE bookings DROP CONSTRAINT IF EXISTS chk_bookings_payment_confirmation;
ALTER TABLE bookings
    ADD CONSTRAINT chk_bookings_payment_confirmation
    CHECK (payment_confirmation_status IN ('PENDING', 'CONFIRMED', 'REJECTED'));

-- ── class_registrations ──────────────────────────────────────────────
-- Neither column existed: class registration had no notion of how it was
-- paid for at all.
ALTER TABLE class_registrations
    ADD COLUMN IF NOT EXISTS payment_method varchar(10),
    ADD COLUMN IF NOT EXISTS payment_confirmation_status varchar(10);

UPDATE class_registrations SET payment_method = 'VISA'
 WHERE payment_method IS NULL;
UPDATE class_registrations SET payment_confirmation_status = 'CONFIRMED'
 WHERE payment_confirmation_status IS NULL;

ALTER TABLE class_registrations
    ALTER COLUMN payment_method SET NOT NULL,
    ALTER COLUMN payment_method SET DEFAULT 'VISA',
    ALTER COLUMN payment_confirmation_status SET NOT NULL,
    ALTER COLUMN payment_confirmation_status SET DEFAULT 'CONFIRMED';

ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS chk_class_reg_payment_method;
ALTER TABLE class_registrations
    ADD CONSTRAINT chk_class_reg_payment_method
    CHECK (payment_method IN ('VISA', 'CASH'));

ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS chk_class_reg_payment_confirmation;
ALTER TABLE class_registrations
    ADD CONSTRAINT chk_class_reg_payment_confirmation
    CHECK (payment_confirmation_status IN ('PENDING', 'CONFIRMED', 'REJECTED'));

COMMIT;
