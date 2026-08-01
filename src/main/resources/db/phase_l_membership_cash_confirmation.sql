-- Phase L — Cash membership purchases need confirmation before they activate
--
-- Mirrors Phase K, for memberships. A CASH purchase starts PENDING and is
-- unusable: it can't cover a booking and isn't listed as one of the client's
-- memberships. The gym confirms the money arrived (CONFIRMED) or says it never
-- did (REJECTED, terminal, frees the client to buy again).
--
-- VISA purchases are CONFIRMED on creation, which is also why the backfill
-- marks every existing row CONFIRMED: they all predate the cash flow.
-- Depends on Phase J having added payment_method.

ALTER TABLE client_memberships
    ADD COLUMN payment_confirmation_status VARCHAR(10);

UPDATE client_memberships
SET payment_confirmation_status = 'CONFIRMED'
WHERE payment_confirmation_status IS NULL;

ALTER TABLE client_memberships
    ALTER COLUMN payment_confirmation_status SET NOT NULL;

ALTER TABLE client_memberships
    ADD CONSTRAINT ck_client_memberships_payment_confirmation
        CHECK (payment_confirmation_status IN ('PENDING', 'CONFIRMED', 'REJECTED'));
