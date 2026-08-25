-- =====================================================================
-- phase_z_class_revenue_split.sql
--
-- Pays an assigned coach their agreed share of the classes they run.
--
-- Sessions split (phase_s era) and package sales split (phase_y), but a
-- class counted entirely to the gym — so a coach could see a class on
-- their schedule priced at 300 and receive nothing for it. This closes
-- the last stream that didn't pay the coach.
--
-- THE SPLIT RUNS THE OTHER WAY ROUND HERE. A session or a package is the
-- coach's to sell and the gym takes a cut; a class is the GYM's — its
-- room, its schedule, its client — and the coach is staffed onto it. So
-- the coach receives only their agreed percentage and the gym keeps the
-- rest, and a class with no coach assigned stays 100% the gym's. The
-- percentage itself is the same per-coach number every other stream uses
-- (coach_profiles.gym_revenue_share_percentage, stored as the gym's cut).
-- =====================================================================

BEGIN;

ALTER TABLE payments
    ADD COLUMN IF NOT EXISTS class_registration_id bigint REFERENCES class_registrations(id);

-- One payment per registration, and the index is what makes recording it
-- idempotent: a cash place can be confirmed by the gym or by the
-- auto-confirm sweeper, and only one of them can win.
CREATE UNIQUE INDEX IF NOT EXISTS uq_payments_class_registration_id
    ON payments (class_registration_id) WHERE class_registration_id IS NOT NULL;

ALTER TABLE payments DROP CONSTRAINT IF EXISTS chk_payments_purpose;
ALTER TABLE payments
    ADD CONSTRAINT chk_payments_purpose
    CHECK (purpose IN ('BOOKING', 'PENALTY', 'PACKAGE', 'CLASS'));

ALTER TABLE payments DROP CONSTRAINT IF EXISTS chk_payments_shape;
ALTER TABLE payments
    ADD CONSTRAINT chk_payments_shape CHECK (
        (purpose = 'BOOKING' AND booking_id IS NOT NULL AND client_profile_id IS NOT NULL)
     OR (purpose = 'PACKAGE' AND client_package_id IS NOT NULL AND client_profile_id IS NOT NULL)
     OR (purpose = 'CLASS'   AND class_registration_id IS NOT NULL AND client_profile_id IS NOT NULL)
     OR (purpose = 'PENALTY' AND (
            (payer_type = 'CLIENT' AND client_profile_id IS NOT NULL)
         OR (payer_type = 'COACH'  AND coach_profile_id  IS NOT NULL)
         OR (payer_type = 'GYM'    AND gym_id            IS NOT NULL)))
    );

-- ---------------------------------------------------------------------
-- Backfill, so the reports don't show a cliff on the day this ships.
--
-- Only places that were actually paid for: confirmed, not cancelled, and
-- not covered by a membership (that money was counted when the
-- membership was bought — counting it again here would pay the gym
-- twice). The amount is the same one ClassRegistrationServiceImpl
-- .amountDue() resolves: the price recorded at registration, falling
-- back to the class list price for rows taken before that was kept.
--
-- Split on each coach's CURRENT percentage; the rate at the time of an
-- old class was never recorded. From here on it is captured per payment.
-- ---------------------------------------------------------------------
INSERT INTO payments (
    booking_id, client_profile_id, class_registration_id, amount,
    gym_payout_amount, coach_payout_amount, status, paid_at,
    payer_type, purpose, created_at
)
SELECT
    NULL,
    cr.client_profile_id,
    cr.id,
    COALESCE(cr.price_egp, cs.price_egp, 0),
    -- The gym keeps everything the coach isn't owed.
    COALESCE(cr.price_egp, cs.price_egp, 0)
        - CASE WHEN c.id IS NULL OR c.gym_revenue_share_percentage IS NULL THEN 0
               ELSE ROUND(COALESCE(cr.price_egp, cs.price_egp, 0)
                          * (100 - c.gym_revenue_share_percentage) / 100, 2) END,
    CASE WHEN c.id IS NULL OR c.gym_revenue_share_percentage IS NULL THEN 0
         ELSE ROUND(COALESCE(cr.price_egp, cs.price_egp, 0)
                    * (100 - c.gym_revenue_share_percentage) / 100, 2) END,
    'COMPLETED',
    cr.registered_at,
    'CLIENT',
    'CLASS',
    now()
FROM class_registrations cr
JOIN class_schedules cs ON cs.id = cr.class_schedule_id
LEFT JOIN coach_profiles c ON c.id = cs.coach_profile_id
WHERE cr.payment_confirmation_status = 'CONFIRMED'
  AND cr.status NOT IN ('CANCELLED', 'FULL')
  AND cr.client_membership_id IS NULL
  AND COALESCE(cr.price_egp, cs.price_egp, 0) > 0
  AND NOT EXISTS (SELECT 1 FROM payments p WHERE p.class_registration_id = cr.id);

COMMIT;
