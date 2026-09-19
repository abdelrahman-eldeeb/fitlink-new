-- phase_bh — a scan refused because the scanner's own account is suspended.
--
-- Owner decision 2026-09-19: a suspended coach or gym signs in to the QR
-- scanner and nothing else, and the scanner serves only their clients'
-- existing packages (coach) or memberships (gym). A session or class code, or
-- any scan while they have no such client, is refused with its own outcome,
-- SCANNER_SUSPENDED (QrVerificationService) — not NOT_AUTHORIZED, which the
-- QR dashboard flags as a stranger presenting somebody else's code.
--
-- Additive: widens the allowed set, touches no rows. Idempotent.

BEGIN;

ALTER TABLE qr_scan_events DROP CONSTRAINT IF EXISTS ck_qr_scan_outcome;
ALTER TABLE qr_scan_events ADD CONSTRAINT ck_qr_scan_outcome CHECK (outcome IN (
    'VALID', 'EXPIRED', 'ALREADY_USED', 'REVOKED', 'INVALID',
    'NOT_AUTHORIZED', 'RATE_LIMITED', 'CLIENT_IN_DEBT', 'SCANNER_SUSPENDED'));

COMMIT;
