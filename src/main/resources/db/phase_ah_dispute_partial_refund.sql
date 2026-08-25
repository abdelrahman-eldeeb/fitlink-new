-- Admin-controlled partial dispute refunds.
--
-- refund_percentage is the admin's ruling (0 < p <= 100); refund_amount is the
-- exact EGP it resolved to and is what the client is credited on redemption;
-- paid_amount is what the client had actually handed over, snapshotted at the
-- ruling because a fully refunded payment stops being countable afterwards.
--
-- All three are nullable: disputes resolved before this existed keep NULLs, and
-- redeem() falls back to refunding the whole paid amount for those, which is
-- what those rulings meant.
ALTER TABLE disputes ADD COLUMN IF NOT EXISTS paid_amount       numeric(10,2);
ALTER TABLE disputes ADD COLUMN IF NOT EXISTS refund_percentage numeric(5,2);
ALTER TABLE disputes ADD COLUMN IF NOT EXISTS refund_amount     numeric(10,2);

ALTER TABLE disputes DROP CONSTRAINT IF EXISTS ck_disputes_refund_percentage;
ALTER TABLE disputes ADD CONSTRAINT ck_disputes_refund_percentage
    CHECK (refund_percentage IS NULL
           OR (refund_percentage > 0 AND refund_percentage <= 100));

ALTER TABLE disputes DROP CONSTRAINT IF EXISTS ck_disputes_refund_amounts;
ALTER TABLE disputes ADD CONSTRAINT ck_disputes_refund_amounts
    CHECK ((refund_amount IS NULL OR refund_amount >= 0)
       AND (paid_amount   IS NULL OR paid_amount   >= 0));
