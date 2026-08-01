-- Phase J — Visa/Cash on package and membership purchases (US-16c/US-15d)
--
-- Records how a purchase was paid for. VISA is the simulated Paymob charge;
-- CASH is settled in person, so the coach or gym knows they are still owed it.
-- Nullable: existing rows predate the choice and are left unset rather than
-- being claimed as either method.

ALTER TABLE client_packages
    ADD COLUMN payment_method VARCHAR(10);

ALTER TABLE client_memberships
    ADD COLUMN payment_method VARCHAR(10);

ALTER TABLE client_packages
    ADD CONSTRAINT ck_client_packages_payment_method
        CHECK (payment_method IS NULL OR payment_method IN ('VISA', 'CASH'));

ALTER TABLE client_memberships
    ADD CONSTRAINT ck_client_memberships_payment_method
        CHECK (payment_method IS NULL OR payment_method IN ('VISA', 'CASH'));
