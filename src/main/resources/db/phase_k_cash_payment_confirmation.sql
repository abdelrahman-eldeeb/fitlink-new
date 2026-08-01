-- Phase K — Cash package purchases need confirmation before they activate (US-16d)
--
-- A CASH purchase starts PENDING and is unusable: it can't fund a booking and
-- isn't listed as one of the client's packages. The coach — or the gym, for a
-- gym-affiliated coach — confirms the money arrived (CONFIRMED) or says it
-- never did (REJECTED, terminal, frees the client to buy again).
--
-- VISA purchases are CONFIRMED on creation, which is also why the backfill
-- below marks every existing row CONFIRMED: they all predate the cash flow.
-- Depends on Phase J having added payment_method.

ALTER TABLE client_packages
    ADD COLUMN payment_confirmation_status VARCHAR(10);

UPDATE client_packages
SET payment_confirmation_status = 'CONFIRMED'
WHERE payment_confirmation_status IS NULL;

ALTER TABLE client_packages
    ALTER COLUMN payment_confirmation_status SET NOT NULL;

ALTER TABLE client_packages
    ADD CONSTRAINT ck_client_packages_payment_confirmation
        CHECK (payment_confirmation_status IN ('PENDING', 'CONFIRMED', 'REJECTED'));
