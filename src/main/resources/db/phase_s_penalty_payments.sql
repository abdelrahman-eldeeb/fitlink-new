-- =====================================================================
-- phase_s_penalty_payments.sql
--
-- Lets the payments table record a penalty settlement, not just a
-- booking.
--
-- Settling My Credit used to be a flag flip: penalty_charges.paid went
-- true and the balance was clamped to zero, with no record that money
-- ever changed hands — no amount, no transaction reference, nothing to
-- reconcile against. Every other payment in the app lands in `payments`
-- with a Paymob transaction id, and settling a debt should too.
--
-- Two columns become nullable because a penalty payment has no booking,
-- and the payer may be a coach or a gym rather than a client.
-- =====================================================================

BEGIN;

ALTER TABLE payments
    ALTER COLUMN booking_id DROP NOT NULL,
    ALTER COLUMN client_profile_id DROP NOT NULL;

ALTER TABLE payments
    ADD COLUMN IF NOT EXISTS payer_type varchar(10),
    ADD COLUMN IF NOT EXISTS purpose varchar(20),
    ADD COLUMN IF NOT EXISTS coach_profile_id bigint REFERENCES coach_profiles(id),
    ADD COLUMN IF NOT EXISTS gym_id bigint REFERENCES gyms(id);

-- Everything already in the table is a client paying for a booking.
UPDATE payments SET payer_type = 'CLIENT' WHERE payer_type IS NULL;
UPDATE payments SET purpose    = 'BOOKING' WHERE purpose    IS NULL;

ALTER TABLE payments
    ALTER COLUMN payer_type SET NOT NULL,
    ALTER COLUMN payer_type SET DEFAULT 'CLIENT',
    ALTER COLUMN purpose SET NOT NULL,
    ALTER COLUMN purpose SET DEFAULT 'BOOKING';

ALTER TABLE payments DROP CONSTRAINT IF EXISTS chk_payments_payer_type;
ALTER TABLE payments
    ADD CONSTRAINT chk_payments_payer_type
    CHECK (payer_type IN ('CLIENT', 'COACH', 'GYM'));

ALTER TABLE payments DROP CONSTRAINT IF EXISTS chk_payments_purpose;
ALTER TABLE payments
    ADD CONSTRAINT chk_payments_purpose
    CHECK (purpose IN ('BOOKING', 'PENALTY'));

-- A booking payment still needs its booking and its client; a penalty
-- payment needs whoever owed it. Enforced here so neither shape can be
-- written half-formed.
ALTER TABLE payments DROP CONSTRAINT IF EXISTS chk_payments_shape;
ALTER TABLE payments
    ADD CONSTRAINT chk_payments_shape CHECK (
        (purpose = 'BOOKING' AND booking_id IS NOT NULL AND client_profile_id IS NOT NULL)
     OR (purpose = 'PENALTY' AND (
            (payer_type = 'CLIENT' AND client_profile_id IS NOT NULL)
         OR (payer_type = 'COACH'  AND coach_profile_id  IS NOT NULL)
         OR (payer_type = 'GYM'    AND gym_id            IS NOT NULL)))
    );

COMMIT;
