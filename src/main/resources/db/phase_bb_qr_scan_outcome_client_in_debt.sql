-- phase_bb — a scan refused because the client owes FitLink money.
--
-- Owner rule 2026-09-19: a client in debt cannot use what they already paid
-- for — membership entry, package visits, booked sessions and class places.
-- The in-app scanner refuses their code with its own outcome, CLIENT_IN_DEBT
-- (QrVerificationService), and every scan attempt is written to
-- qr_scan_events, whose CHECK lists the outcomes it accepts.
--
-- Additive: widens the allowed set, touches no rows. Idempotent.

BEGIN;

ALTER TABLE qr_scan_events DROP CONSTRAINT IF EXISTS ck_qr_scan_outcome;
ALTER TABLE qr_scan_events ADD CONSTRAINT ck_qr_scan_outcome CHECK (outcome IN (
    'VALID', 'EXPIRED', 'ALREADY_USED', 'REVOKED', 'INVALID',
    'NOT_AUTHORIZED', 'RATE_LIMITED', 'CLIENT_IN_DEBT'));

COMMIT;
