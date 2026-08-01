-- Backfill: late-cancellation compensation that was charged but never paid out.
--
-- Before 2026-07-30, PenaltyServiceImpl.charge() debited the client for a late
-- cancellation and recorded the coach/gym as the beneficiary on the charge row,
-- but never credited that beneficiary's credit_balance. The fee was collected
-- and went nowhere. This script pays out the backlog.
--
-- RUN EXACTLY ONCE. It is not idempotent — running it twice double-credits.
-- The cutoff below excludes anything created on or after 2026-07-30, since the
-- fixed code credits those beneficiaries at charge time.
--
-- Expected effect on the dev DB as of 2026-07-30:
--   Omar Fouad   (coach 1)  -335.00 -> +15.00   (2 charges, 350.00)
--   Karim Hassan (coach 2)     0.00 -> +175.00  (2 charges, 175.00)
--   no gyms affected
--
-- Transaction control lives in the runner (backfill_late_cancellation_compensation.sh)
-- so the same file can be dry-run under a ROLLBACK. If you run this by hand in
-- a GUI client, wrap it in BEGIN; ... COMMIT; yourself.

-- Amounts are net of appeal reversals: a reversed fee was refunded to the
-- client, so the beneficiary is not owed that portion.
CREATE TEMP TABLE compensation_backlog ON COMMIT DROP AS
SELECT coach_profile_id,
       gym_id,
       SUM(amount - COALESCE(reversed_amount, 0)) AS net_due
FROM penalty_charges
WHERE payer_type = 'CLIENT'
  AND created_at < TIMESTAMP '2026-07-30 00:00:00'
GROUP BY coach_profile_id, gym_id
HAVING SUM(amount - COALESCE(reversed_amount, 0)) > 0;

-- Review this before committing.
SELECT 'coach' AS beneficiary_type, cp.id, u.full_name,
       cp.credit_balance AS before, b.net_due,
       cp.credit_balance + b.net_due AS after
FROM compensation_backlog b
JOIN coach_profiles cp ON cp.id = b.coach_profile_id
JOIN users u ON u.id = cp.user_id
WHERE b.coach_profile_id IS NOT NULL
UNION ALL
SELECT 'gym', g.id, g.business_name,
       g.credit_balance, b.net_due, g.credit_balance + b.net_due
FROM compensation_backlog b
JOIN gyms g ON g.id = b.gym_id
WHERE b.gym_id IS NOT NULL;

UPDATE coach_profiles cp
SET credit_balance = cp.credit_balance + b.net_due
FROM compensation_backlog b
WHERE b.coach_profile_id = cp.id;

UPDATE gyms g
SET credit_balance = g.credit_balance + b.net_due
FROM compensation_backlog b
WHERE b.gym_id = g.id;

-- Resulting balances — coach 1 should read 15.00, coach 2 should read 175.00.
SELECT cp.id, u.full_name, cp.credit_balance AS new_balance
FROM coach_profiles cp
JOIN users u ON u.id = cp.user_id
WHERE cp.id IN (SELECT coach_profile_id FROM compensation_backlog WHERE coach_profile_id IS NOT NULL)
ORDER BY cp.id;
