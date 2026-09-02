-- phase_ap — promo redemption limits, and a lock to make them mean something
--
-- Two separate holes, found by the 2026-09-02 audit (HANDOFF §0.2a 5).
--
-- 1. `single_use` was enforced by reading `existsByPromoCodeId(...)` and then
--    inserting. Classic check-then-act: two concurrent redemptions of the same
--    code both see zero rows and both insert. `promo_code_redemptions` carried
--    a primary key and two foreign keys and nothing else, so the database had
--    no opinion either. This is the same bug DuplicatePurchaseConcurrencyIT
--    was written for, in a table nobody had put through it.
--
-- 2. There was no cap of any kind beyond `single_use`. A code that was not
--    single-use could be redeemed by the same client on every booking they
--    ever made, forever, until an admin noticed and deactivated it.
--
-- The fix for (1) is a row lock on the promo code itself rather than a unique
-- index, because the caps below are "at most N", and a unique index can only
-- say "at most 1". Serialising on the code row makes count-then-insert correct
-- for any N — the same mechanism platform_account already uses for the money
-- balance (see EarningsCreditService.movePlatform).
--
-- BEHAVIOUR CHANGE, deliberate: max_per_client defaults to 1, so an existing
-- reusable code becomes once-per-client. That is what "promo code" means to
-- most people and it closes hole (2) by default rather than on request. An
-- admin who genuinely wants a repeatable code sets max_per_client higher (or
-- NULL for unlimited). If that default is wrong for this business, this line
-- is the only thing to change.

BEGIN;

-- NULL = unlimited, which is what every existing row gets: this migration must
-- not retroactively cap a campaign somebody is in the middle of running.
ALTER TABLE promo_codes
    ADD COLUMN max_redemptions integer;

-- 1 for existing rows (the DEFAULT backfills them) and for new ones. Nullable,
-- because NULL is how "unlimited for this client" is said — an admin who wants
-- a genuinely repeatable code needs a way to express it, and a NOT NULL column
-- has none. The CHECK below already assumed this; the column did not.
ALTER TABLE promo_codes
    ADD COLUMN max_per_client integer DEFAULT 1;

ALTER TABLE promo_codes
    ADD CONSTRAINT ck_promo_codes_max_redemptions
        CHECK (max_redemptions IS NULL OR max_redemptions > 0);

ALTER TABLE promo_codes
    ADD CONSTRAINT ck_promo_codes_max_per_client
        CHECK (max_per_client IS NULL OR max_per_client > 0);

-- single_use is now shorthand for "max_redemptions = 1 across everyone", and
-- the service treats it that way. Kept as its own column rather than migrated
-- away because ReferralServiceImpl writes it by name when it mints a welcome
-- code, and one flag reads better there than a magic number.

-- Both counting queries in checkEligible run per redemption attempt, and both
-- were sequential scans. Small table today; not a reason to leave it that way.
CREATE INDEX idx_promo_redemptions_code
    ON promo_code_redemptions (promo_code_id);

CREATE INDEX idx_promo_redemptions_code_client
    ON promo_code_redemptions (promo_code_id, client_profile_id);

COMMIT;
