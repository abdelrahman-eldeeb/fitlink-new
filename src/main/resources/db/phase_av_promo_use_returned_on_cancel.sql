-- phase_av — a cancelled booking can give its promo use back
--
-- Owner decision 2026-09-18 (PRODUCTION_READINESS_REPORT.md, round-1 answer 3).
-- Until now a redemption row was spent forever: cancelling the booking or class
-- place it paid for, for any reason, left the use counted. The rule now:
--
--   client cancels more than 2 h ahead (the client-refund boundary) -> use back
--   client cancels inside 2 h                                       -> use spent
--   coach cancels, gym cancels the class, suspension cancels it     -> use back
--
-- The row is kept either way — it is the audit trail — and closed instead:
-- cancelled_at says the thing it paid for was cancelled, use_returned says
-- whether that gave the use back. Every limit (single_use, max_redemptions,
-- max_per_client) counts only rows with use_returned = false, so the global cap
-- follows the same rule as the per-client one.
--
-- Closing is "UPDATE ... WHERE cancelled_at IS NULL", so a second cancel, a
-- retry or two cancels at once close the row once and give back one use.
-- It also matters because a class registration row is reused when a client
-- re-takes a place: the old, already-closed redemption is not touched again.
--
-- Existing rows get cancelled_at NULL and use_returned false — exactly what
-- they meant before this file. Rows for bookings that were already cancelled
-- stay counted; nobody can say now who cancelled them, or when.

BEGIN;

ALTER TABLE promo_code_redemptions
    ADD COLUMN cancelled_at timestamp without time zone;

ALTER TABLE promo_code_redemptions
    ADD COLUMN use_returned boolean DEFAULT false NOT NULL;

ALTER TABLE promo_code_redemptions
    ADD CONSTRAINT ck_promo_redemptions_returned_when_cancelled
        CHECK (NOT use_returned OR cancelled_at IS NOT NULL);

-- Every cancellation looks its redemption up by what it paid for.
CREATE INDEX idx_promo_redemptions_context
    ON promo_code_redemptions (context_type, context_id);

COMMIT;
