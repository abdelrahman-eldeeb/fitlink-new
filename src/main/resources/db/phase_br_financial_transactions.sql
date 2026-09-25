-- phase_br — the financial ledger (owner brief 2026-09-25, "every movement of
-- money must be traceable").
--
-- Balances (credit_balance on clients, coaches, gyms; platform_account for
-- admin credit) say how much somebody has. Until now nothing durable said WHY:
-- the audit log is a log file. This table is one row per movement of money:
--
--   CLIENT_PAYMENT  client  -> FitLink (card/credit: held in admin credit)
--                   client  -> coach/gym directly (cash: settlement RELEASED)
--   COACH_PAYOUT    FitLink -> coach   (admin Send to coach)
--   GYM_PAYOUT      FitLink -> gym     (admin Send to gym)
--   CLIENT_REFUND   FitLink/coach/gym -> client
--
-- The payout OBLIGATION is not a second table: it is the payment's own split
-- (payments.coach_payout_amount / gym_payout_amount, released per share by
-- coach_released_at / gym_released_at), and a membership's price_paid. A row
-- here is written when the money actually moves, in the same transaction.
--
-- Never pay twice, in the database: at most one COACH_PAYOUT and one
-- GYM_PAYOUT per payment, one GYM_PAYOUT per membership, one CLIENT_PAYMENT per
-- payment / membership. Refunds can be partial and repeated (a dispute takes
-- 30%, a later admin refund the rest), so they are not unique here: what stops
-- a double refund is reverseSplit, under the payment's row lock, never taking
-- back more than the split still holds, and flipping the payment to REFUNDED at
-- 100% so no refund path finds it again. The claim
-- UPDATEs in PaymentRepository / ClientMembershipRepository already let one
-- caller win; these indexes are the second, independent guard.
--
-- Idempotent.

BEGIN;

CREATE TABLE IF NOT EXISTS financial_transactions (
    id                       BIGSERIAL PRIMARY KEY,
    type                     VARCHAR(20)  NOT NULL,
    status                   VARCHAR(20)  NOT NULL DEFAULT 'COMPLETED',
    source_type              VARCHAR(12)  NOT NULL,
    amount                   NUMERIC(10,2) NOT NULL,
    coach_amount             NUMERIC(10,2),
    gym_amount               NUMERIC(10,2),
    currency                 VARCHAR(3)   NOT NULL DEFAULT 'EGP',
    reason                   VARCHAR(40)  NOT NULL,
    payment_method           VARCHAR(10),
    settlement_status        VARCHAR(12),
    payment_id               BIGINT REFERENCES payments(id) ON DELETE SET NULL,
    booking_id               BIGINT REFERENCES bookings(id) ON DELETE SET NULL,
    class_registration_id    BIGINT REFERENCES class_registrations(id) ON DELETE SET NULL,
    client_package_id        BIGINT REFERENCES client_packages(id) ON DELETE SET NULL,
    client_membership_id     BIGINT REFERENCES client_memberships(id) ON DELETE SET NULL,
    client_profile_id        BIGINT REFERENCES client_profiles(id) ON DELETE SET NULL,
    coach_profile_id         BIGINT REFERENCES coach_profiles(id) ON DELETE SET NULL,
    gym_id                   BIGINT REFERENCES gyms(id) ON DELETE SET NULL,
    initiated_by_user_id     BIGINT REFERENCES users(id) ON DELETE SET NULL,
    reference                VARCHAR(40)  NOT NULL UNIQUE,
    payment_reference        VARCHAR(100),
    created_at               TIMESTAMP    NOT NULL DEFAULT now(),
    completed_at             TIMESTAMP,
    CONSTRAINT chk_ft_type CHECK (type IN ('CLIENT_PAYMENT', 'COACH_PAYOUT', 'GYM_PAYOUT', 'CLIENT_REFUND')),
    CONSTRAINT chk_ft_status CHECK (status IN ('PENDING', 'COMPLETED', 'FAILED', 'REFUNDED')),
    CONSTRAINT chk_ft_source CHECK (source_type IN ('BOOKING', 'CLASS', 'PACKAGE', 'MEMBERSHIP')),
    CONSTRAINT chk_ft_amount CHECK (amount > 0),
    -- A payout names its recipient; a movement always names its source.
    CONSTRAINT chk_ft_payout_recipient CHECK (
        (type <> 'COACH_PAYOUT' OR coach_profile_id IS NOT NULL)
        AND (type <> 'GYM_PAYOUT' OR gym_id IS NOT NULL)),
    CONSTRAINT chk_ft_has_source CHECK (payment_id IS NOT NULL OR client_membership_id IS NOT NULL
        OR booking_id IS NOT NULL OR class_registration_id IS NOT NULL OR client_package_id IS NOT NULL)
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_ft_payment_payout
    ON financial_transactions (payment_id, type)
    WHERE type IN ('COACH_PAYOUT', 'GYM_PAYOUT', 'CLIENT_PAYMENT') AND payment_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_ft_membership_once
    ON financial_transactions (client_membership_id, type)
    WHERE type IN ('GYM_PAYOUT', 'CLIENT_PAYMENT') AND client_membership_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_ft_created ON financial_transactions (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_ft_payment ON financial_transactions (payment_id);
CREATE INDEX IF NOT EXISTS idx_ft_booking ON financial_transactions (booking_id);
CREATE INDEX IF NOT EXISTS idx_ft_class_registration ON financial_transactions (class_registration_id);
CREATE INDEX IF NOT EXISTS idx_ft_client_package ON financial_transactions (client_package_id);
CREATE INDEX IF NOT EXISTS idx_ft_client_membership ON financial_transactions (client_membership_id);
CREATE INDEX IF NOT EXISTS idx_ft_client ON financial_transactions (client_profile_id);
CREATE INDEX IF NOT EXISTS idx_ft_coach ON financial_transactions (coach_profile_id);
CREATE INDEX IF NOT EXISTS idx_ft_gym ON financial_transactions (gym_id);
CREATE INDEX IF NOT EXISTS idx_ft_initiated_by ON financial_transactions (initiated_by_user_id);

-- Backfill what is already known, so the ledger does not start with a hole:
-- every completed/refunded client payment, and every paid membership.
INSERT INTO financial_transactions (type, status, source_type, amount, coach_amount, gym_amount, reason,
        payment_method, settlement_status, payment_id, booking_id, class_registration_id, client_package_id,
        client_profile_id, coach_profile_id, gym_id, reference, payment_reference, created_at, completed_at)
SELECT 'CLIENT_PAYMENT', 'COMPLETED',
       CASE WHEN p.booking_id IS NOT NULL THEN 'BOOKING'
            WHEN p.class_registration_id IS NOT NULL THEN 'CLASS' ELSE 'PACKAGE' END,
       p.amount, p.coach_payout_amount, p.gym_payout_amount, 'BACKFILL',
       NULL, p.settlement_status, p.id, p.booking_id, p.class_registration_id, p.client_package_id,
       p.client_profile_id, NULL, NULL, 'PAY-BF-' || p.id, p.paymob_transaction_id,
       COALESCE(p.paid_at, p.created_at, now()), COALESCE(p.paid_at, p.created_at, now())
FROM payments p
WHERE p.payer_type = 'CLIENT' AND p.status IN ('COMPLETED', 'REFUNDED') AND p.amount > 0
  AND (p.booking_id IS NOT NULL OR p.class_registration_id IS NOT NULL OR p.client_package_id IS NOT NULL)
ON CONFLICT DO NOTHING;

INSERT INTO financial_transactions (type, status, source_type, amount, gym_amount, reason, payment_method,
        settlement_status, client_membership_id, client_profile_id, gym_id, reference, created_at, completed_at)
SELECT 'CLIENT_PAYMENT', 'COMPLETED', 'MEMBERSHIP', m.price_paid, m.price_paid, 'BACKFILL', m.payment_method,
       m.settlement_status, m.id, m.client_profile_id, m.gym_id, 'PAY-BFM-' || m.id,
       m.purchased_at, m.purchased_at
FROM client_memberships m
WHERE m.payment_confirmation_status = 'CONFIRMED' AND m.price_paid > 0
ON CONFLICT DO NOTHING;

COMMIT;
