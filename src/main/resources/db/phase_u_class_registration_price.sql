-- =====================================================================
-- phase_u_class_registration_price.sql
--
-- What a client actually owes for a class place, as opposed to what the
-- class lists at.
--
--   class_registrations.price_egp
--
-- A promo code was already redeemed against a class registration, but
-- nothing read the result: the gym's pending-cash queue, the unpaid-cash
-- penalty and the revenue reports all read the schedule's list price, so
-- a discounted place was collected and counted at full price.
--
-- Null on rows that predate this, and those fall back to the schedule
-- price — which is what they were charged at the time.
-- =====================================================================

BEGIN;

ALTER TABLE class_registrations
    ADD COLUMN IF NOT EXISTS price_egp NUMERIC(10, 2);

ALTER TABLE class_registrations
    DROP CONSTRAINT IF EXISTS chk_class_reg_price_non_negative;
ALTER TABLE class_registrations
    ADD CONSTRAINT chk_class_reg_price_non_negative
        CHECK (price_egp IS NULL OR price_egp >= 0);

COMMIT;
