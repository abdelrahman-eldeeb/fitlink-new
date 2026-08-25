-- ═══════════════════════════════════════════════════════════════════════════
-- QR settlement credentials.
--
-- The security model is NOT "this QR cannot be photographed" — it can be, and
-- any claim otherwise would be false. The model is that photographing the image
-- yields nothing usable: the credential behind it is random, signed, single-use,
-- short-lived, bound to a specific transaction and a specific authorised
-- scanner, and settled server-side. A copy presented a second time, after the
-- window, or by anyone else is refused.
-- ═══════════════════════════════════════════════════════════════════════════

-- ── The platform's own holding account ──────────────────────────────────────
-- Card money lands here first and stays until the QR is scanned, at which point
-- it moves to whoever earned it. One row, enforced by the PK check — this is an
-- account, not a table of accounts.
CREATE TABLE IF NOT EXISTS platform_account (
    id             smallint      PRIMARY KEY DEFAULT 1 CHECK (id = 1),
    credit_balance numeric(12,2) NOT NULL DEFAULT 0,
    updated_at     timestamp     NOT NULL DEFAULT now()
);
INSERT INTO platform_account (id, credit_balance)
VALUES (1, 0) ON CONFLICT (id) DO NOTHING;

-- ── Where a recorded payment's money currently sits ─────────────────────────
-- HELD  = counted as revenue, but the earner cannot spend it yet.
-- RELEASED = in the earner's balance. Cash is born RELEASED: it is recorded at
-- the moment the QR confirms it, and the notes are already in their hand.
ALTER TABLE payments ADD COLUMN IF NOT EXISTS settlement_status varchar(12) NOT NULL DEFAULT 'RELEASED';
ALTER TABLE payments ADD COLUMN IF NOT EXISTS released_at timestamp;
ALTER TABLE payments DROP CONSTRAINT IF EXISTS ck_payments_settlement_status;
ALTER TABLE payments ADD CONSTRAINT ck_payments_settlement_status
    CHECK (settlement_status IN ('HELD', 'RELEASED'));

-- ── The credentials themselves ──────────────────────────────────────────────
CREATE TABLE IF NOT EXISTS qr_credentials (
    id                          bigserial     PRIMARY KEY,

    -- The admin-facing handle. A UUID rather than the bigserial id because it
    -- travels in URLs and logs; exposing `id` would leak how many credentials
    -- exist and let one be guessed from another.
    public_id                   uuid          NOT NULL UNIQUE,

    -- SHA-256 of the raw token, hex. The ONLY thing verification looks at.
    -- The raw token is never stored in the clear anywhere.
    token_hash                  varchar(64)   NOT NULL UNIQUE,

    -- The same token under AES-GCM, so the image can be redrawn for the holder
    -- without the server keeping a plaintext credential. A stolen database is
    -- not a stack of working QR codes unless the signing/crypto keys went too,
    -- and those live outside the database.
    token_encrypted             text          NOT NULL,

    purpose                     varchar(24)   NOT NULL,

    -- What a successful scan DOES, which is the only thing the credential needs
    -- to know about how the client paid. Card and credit are already collected
    -- and sitting in platform_account, so scanning RELEASES them to whoever
    -- earned them. Cash is not collected at all until somebody says it is, so
    -- scanning CONFIRMS it — and only then is a payment recorded. Naming it for
    -- the effect rather than mirroring the payment method keeps the two from
    -- drifting when a new way to pay appears.
    settlement_mode             varchar(16)   NOT NULL,

    -- Exactly one subject, mirroring disputes' ck_disputes_one_source.
    booking_id                  bigint        REFERENCES bookings(id),
    class_registration_id       bigint        REFERENCES class_registrations(id),
    client_package_id           bigint        REFERENCES client_packages(id),
    client_membership_id        bigint        REFERENCES client_memberships(id),

    -- Holder binding: whose credential this is.
    subject_user_id             bigint        NOT NULL REFERENCES users(id),
    -- Scanner binding: who is allowed to consume it. Null means "derive from
    -- the transaction at verify time" (the coach, or the gym's manager).
    authorized_scanner_user_id  bigint        REFERENCES users(id),

    single_use                  boolean       NOT NULL DEFAULT true,
    expires_at                  timestamp     NOT NULL,

    status                      varchar(12)   NOT NULL DEFAULT 'ACTIVE',
    used_at                     timestamp,
    used_by_user_id             bigint        REFERENCES users(id),
    use_count                   integer       NOT NULL DEFAULT 0,

    revoked_at                  timestamp,
    revoked_reason              varchar(200),

    -- Regeneration chain, so a reissued credential can be traced to the one it
    -- replaced rather than appearing from nowhere in the audit log.
    rotated_from_id             bigint        REFERENCES qr_credentials(id),

    created_at                  timestamp     NOT NULL DEFAULT now(),
    -- Optimistic lock. This is what makes single-use atomic: two scans racing
    -- for the same credential both read version N, and only one write wins.
    version                     integer       NOT NULL DEFAULT 0,

    CONSTRAINT ck_qr_one_subject CHECK (
        (CASE WHEN booking_id            IS NOT NULL THEN 1 ELSE 0 END)
      + (CASE WHEN class_registration_id IS NOT NULL THEN 1 ELSE 0 END)
      + (CASE WHEN client_package_id     IS NOT NULL THEN 1 ELSE 0 END)
      + (CASE WHEN client_membership_id  IS NOT NULL THEN 1 ELSE 0 END) = 1),
    CONSTRAINT ck_qr_status  CHECK (status IN ('ACTIVE', 'USED', 'REVOKED')),
    CONSTRAINT ck_qr_purpose CHECK (purpose IN ('SESSION', 'CLASS', 'PACKAGE', 'MEMBERSHIP')),
    CONSTRAINT ck_qr_mode    CHECK (settlement_mode IN ('RELEASE_HELD', 'CONFIRM_CASH'))
);

CREATE INDEX IF NOT EXISTS idx_qr_status_expires ON qr_credentials (status, expires_at);
CREATE INDEX IF NOT EXISTS idx_qr_subject       ON qr_credentials (subject_user_id);
-- One live credential per thing. Regenerating revokes the old one first, so
-- this also stops two valid QRs for one payment ever coexisting.
CREATE UNIQUE INDEX IF NOT EXISTS uq_qr_active_booking
    ON qr_credentials (booking_id) WHERE status = 'ACTIVE' AND booking_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_qr_active_class
    ON qr_credentials (class_registration_id) WHERE status = 'ACTIVE' AND class_registration_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_qr_active_package
    ON qr_credentials (client_package_id) WHERE status = 'ACTIVE' AND client_package_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uq_qr_active_membership
    ON qr_credentials (client_membership_id) WHERE status = 'ACTIVE' AND client_membership_id IS NOT NULL;

-- ── Append-only audit log ───────────────────────────────────────────────────
-- Every verification attempt, including the ones that failed and the ones whose
-- token resolved to nothing. The failures are the interesting half: a run of
-- INVALID from one address is somebody guessing.
CREATE TABLE IF NOT EXISTS qr_scan_events (
    id               bigserial   PRIMARY KEY,
    qr_credential_id bigint      REFERENCES qr_credentials(id),
    public_id        uuid,
    outcome          varchar(24) NOT NULL,
    scanner_user_id  bigint      REFERENCES users(id),
    client_ip        varchar(64),
    user_agent       varchar(300),
    -- Internal only. Never returned to a scanner: telling an attacker *why*
    -- their token failed is telling them what to fix.
    detail           varchar(300),
    suspicious       boolean     NOT NULL DEFAULT false,
    suspicion_reason varchar(200),
    scanned_at       timestamp   NOT NULL DEFAULT now(),
    CONSTRAINT ck_qr_scan_outcome CHECK (outcome IN (
        'VALID', 'EXPIRED', 'ALREADY_USED', 'REVOKED',
        'INVALID', 'NOT_AUTHORIZED', 'RATE_LIMITED'))
);

CREATE INDEX IF NOT EXISTS idx_qr_scan_credential ON qr_scan_events (qr_credential_id, scanned_at DESC);
CREATE INDEX IF NOT EXISTS idx_qr_scan_suspicious ON qr_scan_events (scanned_at DESC) WHERE suspicious;
CREATE INDEX IF NOT EXISTS idx_qr_scan_time       ON qr_scan_events (scanned_at DESC);

-- Append-only in the sense that matters: the application never updates or
-- deletes a row here, and nothing in the schema offers it a way to.
REVOKE UPDATE, DELETE ON qr_scan_events FROM PUBLIC;

-- ── Memberships hold their money too ────────────────────────────────────────
-- A membership writes no `payments` row (the gym keeps the whole fee, so there
-- is nothing to split), which means it needs its own copy of the same flag. A
-- card membership's fee waits in platform_account until the first entry scan.
ALTER TABLE client_memberships ADD COLUMN IF NOT EXISTS settlement_status varchar(12) NOT NULL DEFAULT 'RELEASED';
ALTER TABLE client_memberships ADD COLUMN IF NOT EXISTS released_at timestamp;
ALTER TABLE client_memberships DROP CONSTRAINT IF EXISTS ck_memberships_settlement_status;
ALTER TABLE client_memberships ADD CONSTRAINT ck_memberships_settlement_status
    CHECK (settlement_status IN ('HELD', 'RELEASED'));
