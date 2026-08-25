-- =====================================================================
-- phase_y_package_revenue_split.sql
--
-- Splits an affiliated coach's package sales with their gym, the same
-- way a direct session payment has always been split.
--
-- Until now only per-session bookings produced a `payments` row, so a
-- gym got its agreed percentage of a session but nothing at all of a
-- package sold by the same coach — and the coach's earnings report
-- credited them the full sticker price of a package they only keep part
-- of. The percentage is the one already agreed per coach
-- (coach_profiles.gym_revenue_share_percentage); nothing new is asked of
-- anyone, the existing number is simply applied to a second revenue
-- stream.
--
-- A package payment carries no booking, so it reuses the nullable
-- booking_id opened up by phase_s and points at the purchase instead.
-- =====================================================================

BEGIN;

ALTER TABLE payments
    ADD COLUMN IF NOT EXISTS client_package_id bigint REFERENCES client_packages(id);

-- One payment per purchase. This is also what makes recording it
-- idempotent: a cash package can be confirmed by the coach, the gym, or
-- the sweeper, and only one of them can win this index.
CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_client_package_id
    ON payments (client_package_id) WHERE client_package_id IS NOT NULL;

ALTER TABLE payments DROP CONSTRAINT IF EXISTS chk_payments_purpose;
ALTER TABLE payments
    ADD CONSTRAINT chk_payments_purpose
    CHECK (purpose IN ('BOOKING', 'PENALTY', 'PACKAGE'));

-- A package payment needs the purchase it settles and the client who
-- made it; who receives the split is read off the package's coach, the
-- same way a booking payment reads it off the booking.
ALTER TABLE payments DROP CONSTRAINT IF EXISTS chk_payments_shape;
ALTER TABLE payments
    ADD CONSTRAINT chk_payments_shape CHECK (
        (purpose = 'BOOKING' AND booking_id IS NOT NULL AND client_profile_id IS NOT NULL)
     OR (purpose = 'PACKAGE' AND client_package_id IS NOT NULL AND client_profile_id IS NOT NULL)
     OR (purpose = 'PENALTY' AND (
            (payer_type = 'CLIENT' AND client_profile_id IS NOT NULL)
         OR (payer_type = 'COACH'  AND coach_profile_id  IS NOT NULL)
         OR (payer_type = 'GYM'    AND gym_id            IS NOT NULL)))
    );

-- ---------------------------------------------------------------------
-- Backfill: every package already paid for gets its row, so the earnings
-- and revenue reports don't show a cliff on the day this ships.
--
-- The split uses each coach's CURRENT agreed percentage. The percentage
-- at the moment of an old sale wasn't recorded anywhere, so this is the
-- best available answer rather than an exact one; from here on the value
-- is captured per payment at the time of sale.
-- ---------------------------------------------------------------------
INSERT INTO payments (
    booking_id, client_profile_id, client_package_id, amount,
    gym_payout_amount, coach_payout_amount, status, paid_at,
    payer_type, purpose, created_at
)
SELECT
    NULL,
    cp.client_profile_id,
    cp.id,
    cp.price_paid,
    CASE WHEN c.affiliated_gym_id IS NULL OR c.gym_revenue_share_percentage IS NULL
         THEN NULL
         ELSE ROUND(cp.price_paid * c.gym_revenue_share_percentage / 100, 2) END,
    CASE WHEN c.affiliated_gym_id IS NULL OR c.gym_revenue_share_percentage IS NULL
         THEN cp.price_paid
         ELSE cp.price_paid - ROUND(cp.price_paid * c.gym_revenue_share_percentage / 100, 2) END,
    'COMPLETED',
    cp.purchased_at,
    'CLIENT',
    'PACKAGE',
    now()
FROM client_packages cp
JOIN coach_profiles c ON c.id = cp.coach_profile_id
WHERE cp.payment_confirmation_status = 'CONFIRMED'
  AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.client_package_id = cp.id);

COMMIT;
