-- phase_as — package and membership passes rotate on the device that shows them
--
-- Owner decisions, 2026-09-12 (HANDOFF §0.0):
--   * a package or membership pass is available until the package or
--     membership ends. Each code drawn for it lives 30 seconds, is minted on
--     demand in the signed-in app, and every refresh revokes the last;
--   * each code is bound to the auth session that minted it: refused once that
--     session is signed out, revoked or expired, and its image served to no
--     other session. A copy sent anywhere is dead within 30 seconds, or at once;
--   * a session-count package loses a session only when a code is scanned —
--     the package pass for a walk-in, or a booked session's own code.
--     Completing a booking no longer subtracts.
--
-- Schema: one nullable column, its FK and its index (the phase_aq convention).
-- ON DELETE SET NULL because the session sweeper deletes dead sessions long
-- after any 30-second pass bound to them has died. A rotating pass with a null
-- binding is refused (QrCredentialService.deviceBindingBroken), never read as
-- "unbound, so fine". The baseline carries this part.
--
-- Data, for databases that already exist:
--   1. ACTIVE package and membership codes predate binding. Revoke them; the
--      app mints a bound one the next time the pass is opened.
--   2. Booked package sessions scanned under the old rule (which subtracted at
--      completion, not at the scan) but not yet completed would now never be
--      subtracted. Subtract each once.

BEGIN;

SET LOCAL TIME ZONE 'Africa/Cairo';

ALTER TABLE qr_credentials
    ADD COLUMN IF NOT EXISTS auth_session_id bigint;

ALTER TABLE qr_credentials
    ADD CONSTRAINT qr_credentials_auth_session_id_fkey
    FOREIGN KEY (auth_session_id) REFERENCES auth_sessions (id) ON DELETE SET NULL;

CREATE INDEX IF NOT EXISTS idx_qr_credentials_auth_session_id
    ON qr_credentials (auth_session_id);

UPDATE qr_credentials
   SET status = 'REVOKED',
       revoked_at = LOCALTIMESTAMP,
       revoked_reason = 'Passes are now drawn on the device that shows them'
 WHERE purpose IN ('PACKAGE', 'MEMBERSHIP')
   AND status = 'ACTIVE';

UPDATE client_packages p
   SET sessions_remaining = GREATEST(0, p.sessions_remaining - s.scanned)
  FROM (SELECT b.client_package_id, COUNT(*) AS scanned
          FROM bookings b
          JOIN qr_credentials q ON q.booking_id = b.id AND q.status = 'USED'
         WHERE b.client_package_id IS NOT NULL
           AND b.status = 'CONFIRMED'
         GROUP BY b.client_package_id) s
 WHERE p.id = s.client_package_id
   AND p.sessions_remaining IS NOT NULL;

COMMIT;
