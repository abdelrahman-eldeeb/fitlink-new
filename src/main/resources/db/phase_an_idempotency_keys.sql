-- phase_an — idempotency keys
--
-- A double-tapped Buy button creates two packages and two payments today.
-- §6n put a lock on the client's row so the *business rule* ("one active
-- package per coach") can no longer be raced, but that is a different
-- guarantee: it stops two purchases that the rules forbid. It does not stop a
-- retried request from doing legitimate work twice — two bookings on two
-- different slots, two class places, two payments — and it never could.
--
-- This is the general answer: the client names its attempt, and the same name
-- is executed once whatever happens to the network.
--
-- Not Paymob-specific. The store and the replay are ordinary HTTP
-- infrastructure and protect endpoints that exist today; only pulling an event
-- id out of a webhook payload waits for the provider.

BEGIN;

CREATE TABLE idempotency_keys (
    id                   bigserial PRIMARY KEY,
    idempotency_key      varchar(200) NOT NULL,
    -- Scoped to the user, not global. A key alone would let one client replay
    -- another's response by guessing a key — a data leak dressed as a retry.
    user_id              bigint       NOT NULL REFERENCES users(id),
    endpoint             varchar(200) NOT NULL,
    -- SHA-256 of the request body, hex. The same key with a *different* body is
    -- a client bug, and answering it with the stored response would hand back
    -- the result of an operation nobody asked for. It gets 422 instead.
    request_fingerprint  char(64)     NOT NULL,
    state                varchar(20)  NOT NULL DEFAULT 'IN_PROGRESS',
    response_status      int,
    response_body        text,
    created_at           timestamp    NOT NULL DEFAULT now(),
    completed_at         timestamp,
    CONSTRAINT ck_idempotency_state
        CHECK (state IN ('IN_PROGRESS', 'COMPLETED'))
);

-- The atomic claim, and the whole mechanism. Same trick as claimForRelease:
-- the INSERT either wins or conflicts, evaluated by the database, so two
-- concurrent duplicates cannot both proceed. The loser reads the row it
-- collided with and learns whether to replay or to wait.
CREATE UNIQUE INDEX uq_idempotency_key_user
    ON idempotency_keys (user_id, idempotency_key);

-- For the eventual sweep of old keys. Nothing prunes this table yet; see the
-- note in IdempotencyService.
CREATE INDEX idx_idempotency_created_at ON idempotency_keys (created_at);

COMMIT;
