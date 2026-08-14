-- =====================================================================
-- phase_t_membership_class_access.sql
--
-- Lets a gym sell a membership that covers its classes, not just its
-- in-person sessions.
--
--   membership_tiers.includes_classes   the gym's toggle, per tier
--   class_registrations.client_membership_id
--                                       which membership covered a place
--
-- A membership-covered registration pays nothing at the door, so it takes
-- a third payment_method rather than pretending to be a zero VISA charge:
-- the money was already taken when the membership was bought, and class
-- revenue has to skip these rows to avoid counting it twice.
--
-- Existing tiers default to FALSE — a membership that was sold as
-- sessions-only must not silently start covering classes too.
-- =====================================================================

BEGIN;

ALTER TABLE membership_tiers
    ADD COLUMN IF NOT EXISTS includes_classes BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE class_registrations
    ADD COLUMN IF NOT EXISTS client_membership_id BIGINT;

ALTER TABLE class_registrations
    DROP CONSTRAINT IF EXISTS fk_class_registrations_membership;
ALTER TABLE class_registrations
    ADD CONSTRAINT fk_class_registrations_membership
        FOREIGN KEY (client_membership_id) REFERENCES client_memberships(id);

-- MEMBERSHIP joins VISA and CASH as a way a place can be paid for.
ALTER TABLE class_registrations
    DROP CONSTRAINT IF EXISTS chk_class_reg_payment_method;
ALTER TABLE class_registrations
    ADD CONSTRAINT chk_class_reg_payment_method
        CHECK (payment_method IN ('VISA', 'CASH', 'MEMBERSHIP'));

-- The two fields are one fact stated twice, so the DB keeps them agreeing:
-- a membership-covered row names its membership, and only those rows do.
ALTER TABLE class_registrations
    DROP CONSTRAINT IF EXISTS chk_class_reg_membership_shape;
ALTER TABLE class_registrations
    ADD CONSTRAINT chk_class_reg_membership_shape
        CHECK ((payment_method = 'MEMBERSHIP') = (client_membership_id IS NOT NULL));

CREATE INDEX IF NOT EXISTS idx_class_registrations_membership
    ON class_registrations (client_membership_id);

COMMIT;
