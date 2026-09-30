-- phase_ca — Certificates of rejected coaches are deleted 30 days after the
-- rejection (owner decision 2026-09-30).
--
-- Coach sign-up is anonymous and certificates are kept in R2 for good, because
-- an approval rests on them (phase_bz). A rejected one has no approval to
-- support, so its bytes go 30 days after the rejection — long enough for the
-- coach to see why and for admin to change their mind. Two rules, either one:
--   - the certificate itself was rejected by admin (coach_certifications),
--   - the coach's account was rejected (coach_profiles) — all their certificates.
-- Pending sign-ups are never touched: they are waiting on admin, not abandoned.
-- The certificate row and the files row stay, with files.bytes_removed_at set,
-- so the history of what was decided remains; only the document goes.
--
-- Neither table recorded WHEN a rejection happened. rejected_at does now: set
-- on reject, cleared on approve. Rows already rejected get today, so their 30
-- days start now rather than being purged on the first run.
--
-- Idempotent.

BEGIN;

ALTER TABLE coach_profiles       ADD COLUMN IF NOT EXISTS rejected_at TIMESTAMP;
ALTER TABLE coach_certifications ADD COLUMN IF NOT EXISTS rejected_at TIMESTAMP;

UPDATE coach_profiles       SET rejected_at = now() WHERE approval_status = 'REJECTED' AND rejected_at IS NULL;
UPDATE coach_certifications SET rejected_at = now() WHERE status = 'REJECTED' AND rejected_at IS NULL;

COMMIT;
