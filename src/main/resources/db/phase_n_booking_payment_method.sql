-- Phase N — Record how a session was funded, so cancelling refunds correctly
--
-- A coach cancellation used to refund booking.price to My Credit for every
-- non-package booking, including cash ones where no money was ever collected.
-- Recording the method makes the refund match what the client actually paid:
--
--   VISA / CREDIT  -> price returns to My Credit
--   CASH           -> nothing returns (never collected)
--   PACKAGE        -> nothing in money; the reserved session frees itself once
--                     the booking stops counting as CONFIRMED
--   MEMBERSHIP     -> same, the membership is unaffected
--
-- Nullable with no backfill: older bookings predate the choice, and the code
-- treats a null as "refund", which is exactly what used to happen to them.

ALTER TABLE bookings
    ADD COLUMN payment_method VARCHAR(12);

ALTER TABLE bookings
    ADD CONSTRAINT ck_bookings_payment_method
        CHECK (payment_method IS NULL
               OR payment_method IN ('VISA', 'CASH', 'CREDIT', 'PACKAGE', 'MEMBERSHIP'));
