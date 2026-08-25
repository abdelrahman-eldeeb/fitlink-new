-- ═══════════════════════════════════════════════════════════════════════════
-- Real authentication.
--
-- Server-side sessions rather than self-contained JWTs, for one decisive
-- reason: this application suspends people. A suspension cascade that cannot
-- take away an already-issued credential is theatre, and a stateless JWT stays
-- valid until it expires no matter what the database says. A session is a row,
-- so revoking it is an UPDATE and takes effect on the next request.
--
-- The token itself is never stored. Only its SHA-256 goes in the table, exactly
-- as the OAuth state and QR credential tables already do — a stolen database
-- yields hashes, not sessions.
-- ═══════════════════════════════════════════════════════════════════════════

CREATE TABLE IF NOT EXISTS auth_sessions (
    id             bigserial    PRIMARY KEY,

    -- SHA-256 hex of the bearer token. Unique so a collision is a constraint
    -- violation rather than two users sharing a session.
    token_hash     varchar(64)  NOT NULL UNIQUE,

    user_id        bigint       NOT NULL REFERENCES users(id) ON DELETE CASCADE,

    issued_at      timestamp    NOT NULL DEFAULT now(),
    expires_at     timestamp    NOT NULL,
    -- Slides forward as the session is used, so an active user is not logged
    -- out mid-week while an abandoned session still ages out.
    last_used_at   timestamp,

    revoked_at     timestamp,
    revoked_reason varchar(200),

    -- Recorded for the "where am I signed in" list and so an admin can see
    -- whether a compromised account was used from somewhere unexpected. Both
    -- are client-supplied and therefore evidence, not identity.
    user_agent     varchar(300),
    client_ip      varchar(64)
);

CREATE INDEX IF NOT EXISTS idx_auth_sessions_user    ON auth_sessions (user_id);
-- The hot path: find a live session by hash.
CREATE INDEX IF NOT EXISTS idx_auth_sessions_live    ON auth_sessions (expires_at) WHERE revoked_at IS NULL;
