-- phase_bu — FitLink Tokens, and the end of cash (owner brief 2026-09-25,
-- "token currency + Visa-only payments").
--
-- A client pays for a session, class place, package or membership by card or
-- with Tokens. Tokens are bought by card (a Token package) or granted by admin,
-- are whole numbers, never expire and are never cashed out. Owner decisions:
--   * a product's Token cost is its EGP price converted and rounded UP to a
--     whole Token;
--   * the value of a Token is locked when it is bought: each purchase (or admin
--     grant) is a LOT carrying the Token value in force at the time, and
--     spending takes the oldest lots first, one Token at a time, until the
--     Tokens taken are worth at least the price;
--   * the client's EGP "My Credit" stays, for refunds of card purchases; a
--     refund of a Token purchase goes back as Tokens.
--
-- Tables:
--   token_settings       one row: the Token value new purchases lock in.
--   token_packages       what the Token store sells (Tokens for EGP).
--   token_purchases      a card checkout for a package: PENDING until the
--                        server has confirmed the charge with the provider,
--                        then PAID exactly once (the conditional UPDATE, plus
--                        uq_tt_purchase_once on the ledger).
--   token_wallets        the balance, one row per client, locked FOR UPDATE by
--                        every movement; CHECK balance >= 0.
--   token_lots           Tokens at one locked value; units_remaining 0..total.
--   token_transactions   the append-only Token ledger: every movement with the
--                        balance before and after. A PAYMENT row is once per
--                        purchase it paid for (uq_tt_payment_once).
--   token_lot_movements  which lots a ledger row took from / gave back to, so a
--                        refund restores the very Tokens that were spent.
--
-- Cash: the database keeps accepting the historical value on old rows, so they
-- stay readable; the application refuses CASH for anything new.
--
-- Idempotent.

BEGIN;

CREATE TABLE IF NOT EXISTS token_settings (
    id               SMALLINT      PRIMARY KEY DEFAULT 1,
    token_value_egp  NUMERIC(10,2) NOT NULL,
    updated_at       TIMESTAMP     NOT NULL DEFAULT now(),
    updated_by       BIGINT        REFERENCES users (id),
    CONSTRAINT chk_token_settings_single CHECK (id = 1),
    CONSTRAINT chk_token_settings_value CHECK (token_value_egp > 0)
);

INSERT INTO token_settings (id, token_value_egp) VALUES (1, 100.00) ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS token_packages (
    id          BIGSERIAL     PRIMARY KEY,
    tokens      INTEGER       NOT NULL,
    price_egp   NUMERIC(10,2) NOT NULL,
    is_active   BOOLEAN       NOT NULL DEFAULT TRUE,
    sort_order  INTEGER       NOT NULL DEFAULT 0,
    created_at  TIMESTAMP     NOT NULL DEFAULT now(),
    updated_at  TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_token_packages_tokens CHECK (tokens > 0 AND tokens <= 100000),
    CONSTRAINT chk_token_packages_price CHECK (price_egp > 0)
);

INSERT INTO token_packages (tokens, price_egp, sort_order)
SELECT t, t * 100.00, t
  FROM (VALUES (10), (25), (50), (100)) AS v(t)
 WHERE NOT EXISTS (SELECT 1 FROM token_packages);

CREATE TABLE IF NOT EXISTS token_purchases (
    id                  BIGSERIAL     PRIMARY KEY,
    client_profile_id   BIGINT        NOT NULL REFERENCES client_profiles (id),
    token_package_id    BIGINT        REFERENCES token_packages (id),
    tokens              INTEGER       NOT NULL,
    price_egp           NUMERIC(10,2) NOT NULL,
    unit_value_egp      NUMERIC(10,2) NOT NULL,
    currency            VARCHAR(3)    NOT NULL DEFAULT 'EGP',
    status              VARCHAR(12)   NOT NULL DEFAULT 'PENDING',
    provider            VARCHAR(20)   NOT NULL,
    provider_reference  VARCHAR(100),
    failure_reason      VARCHAR(500),
    created_at          TIMESTAMP     NOT NULL DEFAULT now(),
    paid_at             TIMESTAMP,
    CONSTRAINT chk_token_purchases_tokens CHECK (tokens > 0),
    CONSTRAINT chk_token_purchases_price CHECK (price_egp > 0),
    CONSTRAINT chk_token_purchases_value CHECK (unit_value_egp > 0),
    CONSTRAINT chk_token_purchases_status CHECK (status IN ('PENDING', 'PAID', 'FAILED')),
    CONSTRAINT chk_token_purchases_paid CHECK ((status = 'PAID') = (paid_at IS NOT NULL))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_token_purchases_provider_ref
    ON token_purchases (provider, provider_reference) WHERE provider_reference IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_token_purchases_client ON token_purchases (client_profile_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_token_purchases_package ON token_purchases (token_package_id);

CREATE TABLE IF NOT EXISTS token_wallets (
    client_profile_id  BIGINT     PRIMARY KEY REFERENCES client_profiles (id),
    balance            INTEGER    NOT NULL DEFAULT 0,
    created_at         TIMESTAMP  NOT NULL DEFAULT now(),
    updated_at         TIMESTAMP  NOT NULL DEFAULT now(),
    CONSTRAINT chk_token_wallets_balance CHECK (balance >= 0)
);

CREATE TABLE IF NOT EXISTS token_lots (
    id                 BIGSERIAL     PRIMARY KEY,
    client_profile_id  BIGINT        NOT NULL REFERENCES client_profiles (id),
    source             VARCHAR(12)   NOT NULL,
    token_purchase_id  BIGINT        REFERENCES token_purchases (id),
    units_total        INTEGER       NOT NULL,
    units_remaining    INTEGER       NOT NULL,
    unit_value_egp     NUMERIC(10,2) NOT NULL,
    created_at         TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_token_lots_source CHECK (source IN ('PURCHASE', 'ADMIN_CREDIT')),
    CONSTRAINT chk_token_lots_units CHECK (units_total > 0 AND units_remaining >= 0
                                           AND units_remaining <= units_total),
    CONSTRAINT chk_token_lots_value CHECK (unit_value_egp > 0),
    CONSTRAINT chk_token_lots_purchase CHECK ((source = 'PURCHASE') = (token_purchase_id IS NOT NULL))
);

CREATE UNIQUE INDEX IF NOT EXISTS uq_token_lots_purchase ON token_lots (token_purchase_id)
    WHERE token_purchase_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_token_lots_client ON token_lots (client_profile_id, id);

CREATE TABLE IF NOT EXISTS token_transactions (
    id                    BIGSERIAL     PRIMARY KEY,
    client_profile_id     BIGINT        NOT NULL REFERENCES client_profiles (id),
    type                  VARCHAR(14)   NOT NULL,
    amount                INTEGER       NOT NULL,
    balance_before        INTEGER       NOT NULL,
    balance_after         INTEGER       NOT NULL,
    egp_amount            NUMERIC(10,2),
    reference_type        VARCHAR(20),
    reference_id          BIGINT,
    payment_id            BIGINT        REFERENCES payments (id),
    client_membership_id  BIGINT        REFERENCES client_memberships (id),
    token_purchase_id     BIGINT        REFERENCES token_purchases (id),
    description           VARCHAR(500),
    created_by            BIGINT        REFERENCES users (id),
    created_at            TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_tt_type CHECK (type IN ('PURCHASE', 'PAYMENT', 'REFUND', 'ADMIN_CREDIT',
                                           'ADMIN_DEBIT', 'ADJUSTMENT')),
    CONSTRAINT chk_tt_reference_type CHECK (reference_type IS NULL OR reference_type IN
        ('BOOKING', 'CLASS_REGISTRATION', 'CLIENT_PACKAGE', 'CLIENT_MEMBERSHIP', 'TOKEN_PURCHASE')),
    CONSTRAINT chk_tt_balance CHECK (balance_before >= 0 AND balance_after >= 0
                                     AND balance_after = balance_before + amount),
    -- The sign says the direction; only a refund may be for nothing (a late
    -- cancellation's kept part can leave no whole Token to return).
    CONSTRAINT chk_tt_sign CHECK (
        (type IN ('PURCHASE', 'ADMIN_CREDIT') AND amount > 0)
     OR (type IN ('PAYMENT', 'ADMIN_DEBIT') AND amount < 0)
     OR (type = 'REFUND' AND amount >= 0)
     OR (type = 'ADJUSTMENT' AND amount <> 0)),
    CONSTRAINT chk_tt_reason CHECK (type NOT IN ('ADMIN_CREDIT', 'ADMIN_DEBIT', 'ADJUSTMENT')
                                    OR (created_by IS NOT NULL AND description IS NOT NULL)),
    CONSTRAINT chk_tt_spend_ref CHECK (type NOT IN ('PAYMENT', 'REFUND')
                                       OR (reference_type IS NOT NULL AND reference_id IS NOT NULL
                                           AND egp_amount IS NOT NULL)),
    CONSTRAINT chk_tt_purchase_ref CHECK (type <> 'PURCHASE' OR token_purchase_id IS NOT NULL)
);

-- The database's own guard behind the wallet lock: one Token payment per thing
-- bought, one credit per card purchase.
CREATE UNIQUE INDEX IF NOT EXISTS uq_tt_payment_once ON token_transactions (reference_type, reference_id)
    WHERE type = 'PAYMENT';
CREATE UNIQUE INDEX IF NOT EXISTS uq_tt_purchase_once ON token_transactions (token_purchase_id)
    WHERE type = 'PURCHASE';
CREATE INDEX IF NOT EXISTS idx_tt_client ON token_transactions (client_profile_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_tt_reference ON token_transactions (reference_type, reference_id);
CREATE INDEX IF NOT EXISTS idx_tt_payment ON token_transactions (payment_id);
CREATE INDEX IF NOT EXISTS idx_tt_membership ON token_transactions (client_membership_id);
CREATE INDEX IF NOT EXISTS idx_tt_created_by ON token_transactions (created_by);

CREATE TABLE IF NOT EXISTS token_lot_movements (
    id              BIGSERIAL PRIMARY KEY,
    transaction_id  BIGINT    NOT NULL REFERENCES token_transactions (id),
    lot_id          BIGINT    NOT NULL REFERENCES token_lots (id),
    units           INTEGER   NOT NULL,
    CONSTRAINT chk_tlm_units CHECK (units <> 0)
);

CREATE INDEX IF NOT EXISTS idx_tlm_transaction ON token_lot_movements (transaction_id);
CREATE INDEX IF NOT EXISTS idx_tlm_lot ON token_lot_movements (lot_id);

CREATE OR REPLACE FUNCTION token_ledger_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION '% is append-only', TG_TABLE_NAME;
END;
$$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_token_transactions_append_only ON token_transactions;
CREATE TRIGGER trg_token_transactions_append_only
    BEFORE UPDATE OR DELETE ON token_transactions
    FOR EACH ROW EXECUTE FUNCTION token_ledger_append_only();

DROP TRIGGER IF EXISTS trg_token_lot_movements_append_only ON token_lot_movements;
CREATE TRIGGER trg_token_lot_movements_append_only
    BEFORE UPDATE OR DELETE ON token_lot_movements
    FOR EACH ROW EXECUTE FUNCTION token_ledger_append_only();

-- ── TOKENS as a way to pay ──────────────────────────────────────────────────
ALTER TABLE bookings DROP CONSTRAINT IF EXISTS ck_bookings_payment_method;
ALTER TABLE bookings ADD CONSTRAINT ck_bookings_payment_method CHECK (payment_method IS NULL
    OR payment_method IN ('VISA', 'TOKENS', 'CASH', 'CREDIT', 'PACKAGE', 'MEMBERSHIP'));

ALTER TABLE class_registrations DROP CONSTRAINT IF EXISTS chk_class_reg_payment_method;
ALTER TABLE class_registrations ADD CONSTRAINT chk_class_reg_payment_method
    CHECK (payment_method IN ('VISA', 'TOKENS', 'CASH', 'MEMBERSHIP'));

ALTER TABLE client_packages DROP CONSTRAINT IF EXISTS ck_client_packages_payment_method;
ALTER TABLE client_packages ADD CONSTRAINT ck_client_packages_payment_method
    CHECK (payment_method IS NULL OR payment_method IN ('VISA', 'TOKENS', 'CASH'));

ALTER TABLE client_memberships DROP CONSTRAINT IF EXISTS ck_client_memberships_payment_method;
ALTER TABLE client_memberships ADD CONSTRAINT ck_client_memberships_payment_method
    CHECK (payment_method IS NULL OR payment_method IN ('VISA', 'TOKENS', 'CASH'));

-- ── Token sales in the financial ledger ─────────────────────────────────────
ALTER TABLE financial_transactions ADD COLUMN IF NOT EXISTS token_purchase_id BIGINT
    REFERENCES token_purchases (id);
CREATE INDEX IF NOT EXISTS idx_ft_token_purchase ON financial_transactions (token_purchase_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_ft_token_purchase_once ON financial_transactions (token_purchase_id)
    WHERE type = 'TOKEN_PURCHASE';

ALTER TABLE financial_transactions DROP CONSTRAINT IF EXISTS chk_ft_type;
ALTER TABLE financial_transactions ADD CONSTRAINT chk_ft_type
    CHECK (type IN ('CLIENT_PAYMENT', 'COACH_PAYOUT', 'GYM_PAYOUT', 'CLIENT_REFUND', 'TOKEN_PURCHASE'));
ALTER TABLE financial_transactions DROP CONSTRAINT IF EXISTS chk_ft_source;
ALTER TABLE financial_transactions ADD CONSTRAINT chk_ft_source
    CHECK (source_type IN ('BOOKING', 'CLASS', 'PACKAGE', 'MEMBERSHIP', 'TOKENS'));
ALTER TABLE financial_transactions DROP CONSTRAINT IF EXISTS chk_ft_has_source;
ALTER TABLE financial_transactions ADD CONSTRAINT chk_ft_has_source
    CHECK (payment_id IS NOT NULL OR client_membership_id IS NOT NULL OR booking_id IS NOT NULL
           OR class_registration_id IS NOT NULL OR client_package_id IS NOT NULL
           OR token_purchase_id IS NOT NULL);

-- ── No cash waiting to be confirmed ─────────────────────────────────────────
-- There is nobody left to confirm it: a pending cash package or membership was
-- never usable and no money moved, so it is closed as rejected. (None existed
-- on any database when this was written.)
UPDATE client_packages SET payment_confirmation_status = 'REJECTED'
 WHERE payment_method = 'CASH' AND payment_confirmation_status = 'PENDING';
UPDATE client_memberships SET payment_confirmation_status = 'REJECTED'
 WHERE payment_method = 'CASH' AND payment_confirmation_status = 'PENDING';

COMMIT;
