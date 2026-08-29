-- ═══════════════════════════════════════════════════════════════════════════
-- Email becomes case- and whitespace-insensitive, at the database.
--
-- The bug this finishes closing: findByEmail compiled to "WHERE email = ?",
-- and Postgres compares varchar exactly, while nothing normalised the address
-- on its way in — the login form posts the field verbatim and a phone keyboard
-- capitalises the first letter by itself. A correct password typed against a
-- correctly-remembered address returned "Incorrect email or password", which is
-- indistinguishable from a wrong password because that message is deliberately
-- identical for both.
--
-- The application half is already done (UserRepository now matches on
-- LOWER(TRIM(...))). That alone is enough to log in, but it leaves two things
-- wrong that only the database can fix:
--
--   1. uq_users_email is a plain unique index on the raw column, so it still
--      considers ali@x.com and Ali@x.com to be two different addresses. The
--      app rejects the duplicate, but the app is not the only writer, and a
--      check-then-insert in application code is a race by construction.
--   2. A case-insensitive lookup cannot use a plain btree index on the column,
--      so every login is a sequential scan. Irrelevant at ten users; not
--      something to discover later.
--
-- Both are the same fix: canonicalise what is stored, then make the uniqueness
-- rule itself case-insensitive.
-- ═══════════════════════════════════════════════════════════════════════════

BEGIN;

-- ── 1. Refuse to run if canonicalising would collide ──────────────────────
--
-- If two accounts already differ only by case, lower-casing both violates
-- uniqueness. There is no correct automatic answer to that — which of the two
-- real people keeps the address is a support decision, not a migration's — so
-- this stops rather than guessing. Nothing has changed when it does; resolve
-- the duplicates and run it again.
DO $$
DECLARE
    collisions text;
BEGIN
    SELECT string_agg(DISTINCT lower(btrim(email)), ', ')
      INTO collisions
      FROM users
     GROUP BY lower(btrim(email))
    HAVING count(*) > 1;

    IF collisions IS NOT NULL THEN
        RAISE EXCEPTION
            'Cannot normalise: these addresses exist more than once ignoring case/whitespace: %. '
            'Merge or rename the duplicate accounts, then re-run this migration.', collisions;
    END IF;
END $$;

-- ── 2. Canonicalise what is stored ────────────────────────────────────────
--
-- Trim as well as lower: a trailing space from a copy-paste is the same class
-- of invisible mismatch, and the application's lookup already trims.
UPDATE users
   SET email = lower(btrim(email))
 WHERE email <> lower(btrim(email));

-- ── 3. Make uniqueness itself case-insensitive ────────────────────────────
--
-- Replaces the raw-column index rather than sitting alongside it. Keeping both
-- would not be harmful, but the raw one then enforces a weaker rule that is
-- implied by the stronger one — two indexes to maintain, one of them dead
-- weight. The functional index is also what the new LOWER(email) lookups in
-- UserRepository can actually use.
-- uq_users_email arrived as a table constraint, not a bare index, so DROP
-- INDEX will not touch it ("constraint uq_users_email requires it"). Dropping
-- the constraint takes its index with it. Handled both ways, because the
-- schema was built by hand-run scripts and other environments may differ.
ALTER TABLE users DROP CONSTRAINT IF EXISTS uq_users_email;
DROP INDEX IF EXISTS uq_users_email;

CREATE UNIQUE INDEX uq_users_email_lower ON users (lower(email));

COMMIT;

-- ── Note for whoever adds the next email-bearing table ────────────────────
--
-- password_reset_tokens and oauth_accounts key off user_id, not off an address
-- of their own, so they need nothing here. A future table that stores an email
-- directly should follow this same shape: store it canonical, index it
-- lower(), and never compare it with a bare "=".
