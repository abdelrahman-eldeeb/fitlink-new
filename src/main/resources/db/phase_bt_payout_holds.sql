-- phase_bt — admin payout control: hold / release, override sends, send to
-- client (owner brief 2026-09-25, "additional payout control & admin manual
-- override").
--
-- Eligible is not sent. A share of held money can now also be ON HOLD: admin
-- parked it on purpose ("coach payment details need verifying"), and Send
-- refuses it until admin releases the hold. The hold lives on the row that
-- holds the money — per share on payments, whole on client_memberships (a
-- membership fee has only the gym's share) — so the send's own lock / claim
-- sees it.
--
-- payout_events is the append-only history of every admin payout action:
-- HOLD, RELEASE_HOLD, SEND_TO_COACH, SEND_TO_GYM, SEND_TO_CLIENT. A send is an
-- attempt: a PROCESSING row committed on its own before any money moves, then
-- SENT (same transaction as the money) or FAILED (committed on its own after
-- the money rolled back, with failure_reason). A PROCESSING row with no outcome
-- after two minutes is read as FAILED — nothing moved. Who, when,
-- which source, which recipient, how much, the state before and after, the
-- reason, and whether the send was an override (before the normal lifecycle
-- stage). financial_transactions stays "one row per movement of money": a
-- hold moves nothing, so it is not a ledger row; a send or a refund is both —
-- its ledger row, and its event pointing at that row's reference.
--
-- No foreign keys on payout_events, on purpose: it is a record of what
-- happened, and must not block (or be rewritten by) the deletion of anything it
-- names. A trigger refuses UPDATE and DELETE; TRUNCATE (test resets) is not a
-- row operation and is unaffected.
--
-- client_memberships.admin_refunded_amount: what admin sent back to the client
-- out of a still-held fee ("Send to client"). QrPayoutService sends the gym only
-- what is left after it and any dispute refund.
--
-- Idempotent.

BEGIN;

ALTER TABLE payments ADD COLUMN IF NOT EXISTS coach_payout_held_at     TIMESTAMP;
ALTER TABLE payments ADD COLUMN IF NOT EXISTS coach_payout_held_by     BIGINT;
ALTER TABLE payments ADD COLUMN IF NOT EXISTS coach_payout_hold_reason VARCHAR(500);
ALTER TABLE payments ADD COLUMN IF NOT EXISTS gym_payout_held_at       TIMESTAMP;
ALTER TABLE payments ADD COLUMN IF NOT EXISTS gym_payout_held_by       BIGINT;
ALTER TABLE payments ADD COLUMN IF NOT EXISTS gym_payout_hold_reason   VARCHAR(500);

ALTER TABLE client_memberships ADD COLUMN IF NOT EXISTS payout_held_at     TIMESTAMP;
ALTER TABLE client_memberships ADD COLUMN IF NOT EXISTS payout_held_by     BIGINT;
ALTER TABLE client_memberships ADD COLUMN IF NOT EXISTS payout_hold_reason VARCHAR(500);
ALTER TABLE client_memberships ADD COLUMN IF NOT EXISTS admin_refunded_amount NUMERIC(10,2) NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS payout_events (
    id                    BIGSERIAL PRIMARY KEY,
    action                VARCHAR(20)   NOT NULL,
    override_payout       BOOLEAN       NOT NULL DEFAULT FALSE,
    source_type           VARCHAR(12)   NOT NULL,
    source_id             BIGINT,
    payment_id            BIGINT,
    client_membership_id  BIGINT,
    recipient_type        VARCHAR(10)   NOT NULL,
    client_profile_id     BIGINT,
    coach_profile_id      BIGINT,
    gym_id                BIGINT,
    amount                NUMERIC(10,2) NOT NULL,
    previous_state        VARCHAR(20),
    new_state             VARCHAR(20),
    source_status         VARCHAR(20),
    reason                VARCHAR(500),
    failure_reason        VARCHAR(500),
    admin_user_id         BIGINT,
    payment_reference     VARCHAR(100),
    payout_reference      VARCHAR(40),
    created_at            TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_pe_action CHECK (action IN ('HOLD', 'RELEASE_HOLD', 'SEND_TO_COACH', 'SEND_TO_GYM', 'SEND_TO_CLIENT')),
    CONSTRAINT chk_pe_source CHECK (source_type IN ('BOOKING', 'CLASS', 'PACKAGE', 'MEMBERSHIP')),
    CONSTRAINT chk_pe_recipient CHECK (recipient_type IN ('CLIENT', 'COACH', 'GYM')),
    CONSTRAINT chk_pe_amount CHECK (amount >= 0),
    CONSTRAINT chk_pe_has_source CHECK (payment_id IS NOT NULL OR client_membership_id IS NOT NULL)
);

-- Databases that ran an earlier draft of this file.
ALTER TABLE payout_events ADD COLUMN IF NOT EXISTS failure_reason VARCHAR(500);

CREATE INDEX IF NOT EXISTS idx_pe_created    ON payout_events (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_pe_payment    ON payout_events (payment_id);
CREATE INDEX IF NOT EXISTS idx_pe_membership ON payout_events (client_membership_id);
CREATE INDEX IF NOT EXISTS idx_pe_action     ON payout_events (action);

CREATE OR REPLACE FUNCTION payout_events_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'payout_events is append-only';
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_payout_events_append_only ON payout_events;
CREATE TRIGGER trg_payout_events_append_only
    BEFORE UPDATE OR DELETE ON payout_events
    FOR EACH ROW EXECUTE FUNCTION payout_events_append_only();

COMMIT;
