-- =====================================================================
-- phase_w_package_membership_disputes.sql
--
-- Lets a client report a problem with a package or a membership, the way
-- they can already report one on a session booking or a class.
--
--   disputes.client_package_id
--   disputes.client_membership_id
--
-- Two more sources on the existing disputes table rather than tables of
-- their own: the admin queue, the resolve/refund flow, the redeem-to-
-- credit path and the report-count auto-suspend all key off this table,
-- and a separate table would need every one of them duplicated.
--
-- Exactly one source is set per row, enforced below. The old check only
-- required booking_id OR class_registration_id, so it is replaced rather
-- than added to.
-- =====================================================================

BEGIN;

ALTER TABLE disputes
    ADD COLUMN IF NOT EXISTS client_package_id BIGINT;
ALTER TABLE disputes
    ADD COLUMN IF NOT EXISTS client_membership_id BIGINT;

ALTER TABLE disputes
    DROP CONSTRAINT IF EXISTS fk_disputes_client_package;
ALTER TABLE disputes
    ADD CONSTRAINT fk_disputes_client_package
        FOREIGN KEY (client_package_id) REFERENCES client_packages(id) ON DELETE CASCADE;

ALTER TABLE disputes
    DROP CONSTRAINT IF EXISTS fk_disputes_client_membership;
ALTER TABLE disputes
    ADD CONSTRAINT fk_disputes_client_membership
        FOREIGN KEY (client_membership_id) REFERENCES client_memberships(id) ON DELETE CASCADE;

-- One open-or-resolved dispute per thing, matching what the booking and
-- class cards already assume when they decide whether to offer the report
-- link at all.
DROP INDEX IF EXISTS uq_disputes_client_package;
CREATE UNIQUE INDEX uq_disputes_client_package
    ON disputes (client_package_id)
    WHERE client_package_id IS NOT NULL;

DROP INDEX IF EXISTS uq_disputes_client_membership;
CREATE UNIQUE INDEX uq_disputes_client_membership
    ON disputes (client_membership_id)
    WHERE client_membership_id IS NOT NULL;

-- A dispute hangs off exactly one of the four sources.
ALTER TABLE disputes
    DROP CONSTRAINT IF EXISTS disputes_target_check;
ALTER TABLE disputes
    DROP CONSTRAINT IF EXISTS ck_disputes_one_source;
ALTER TABLE disputes
    ADD CONSTRAINT ck_disputes_one_source
        CHECK (
            (CASE WHEN booking_id            IS NOT NULL THEN 1 ELSE 0 END)
          + (CASE WHEN class_registration_id IS NOT NULL THEN 1 ELSE 0 END)
          + (CASE WHEN client_package_id     IS NOT NULL THEN 1 ELSE 0 END)
          + (CASE WHEN client_membership_id  IS NOT NULL THEN 1 ELSE 0 END)
          = 1
        );

COMMIT;
