-- phase_ao — every webhook a provider has sent us
--
-- Separate from idempotency_keys on purpose, and the reason is worth stating
-- because reusing that table was the obvious move.
--
-- idempotency_keys is scoped to a user: `user_id NOT NULL REFERENCES users(id)`,
-- and the unique index is on (user_id, idempotency_key). That scoping is
-- load-bearing — a global key would let one client replay another's response by
-- guessing one. A webhook has no user, so reusing the table would mean making
-- user_id nullable, which quietly weakens the exact property that table exists
-- to hold. (It would also break the dedupe: Postgres treats NULLs as distinct
-- in a unique index, so two webhooks with the same event id would both insert.)
--
-- The two also want different lives. An idempotency key stores a response body
-- to replay and can be swept after a day. A provider event stores no response —
-- the answer to a webhook is always 200 — and is an audit record of money
-- moving that should be kept.
--
-- So: two tables, one mechanism. The insert is the claim, exactly as it is
-- there and in claimForRelease.

BEGIN;

CREATE TABLE provider_events (
    id                  bigserial PRIMARY KEY,
    -- Which gateway. Two providers could conceivably issue the same event id,
    -- and a unique index on the id alone would have one silently swallow the
    -- other's event.
    provider            varchar(40)  NOT NULL,
    event_id            varchar(200) NOT NULL,
    provider_reference  varchar(200),
    -- The body's hash, not the body. Enough to prove later that what was acted
    -- on is what arrived, without keeping a payload that may carry cardholder
    -- fragments or personal data indefinitely.
    payload_sha256      char(64)     NOT NULL,
    outcome             varchar(32)  NOT NULL,
    detail              varchar(500),
    received_at         timestamp    NOT NULL DEFAULT now(),
    CONSTRAINT ck_provider_events_outcome CHECK (outcome IN (
        'PROCESSED',            -- verified, matched, acted on
        'IGNORED_NOT_PAID',     -- genuine event, but the charge did not succeed
        'REJECTED_NO_MATCH',    -- no payment in this application by that reference
        'REJECTED_AMOUNT'       -- the provider charged something we did not expect
    ))
);

-- Replay protection and idempotent handling, in one index. A gateway WILL
-- resend — that is normal operation, not an attack — and a replayed callback
-- must be recognised whether it was sent twice by the provider or captured and
-- replayed by somebody else.
CREATE UNIQUE INDEX uq_provider_events_provider_event
    ON provider_events (provider, event_id);

CREATE INDEX idx_provider_events_received_at ON provider_events (received_at);

COMMIT;
