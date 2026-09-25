-- phase_bs — a session-count package loses a session when a scanned session is
-- COMPLETED, not when it is scanned (owner brief 2026-09-25; supersedes the
-- 2026-09-12 "a scan takes a session").
--
--   booked:  scan -> ATTENDED (nothing taken) -> coach completes -> -1
--   walk-in: package pass scan -> a package_visits row, ATTENDED (nothing
--            taken) -> the package's coach completes it -> -1
--   time-based packages: a scan is attendance + points, never a session.
--
-- bookings.package_session_used_at says THIS booking took its session. Set by
-- one conditional UPDATE (… WHERE package_session_used_at IS NULL), so a
-- repeated completion, an admin re-completing, or two taps at once take one
-- session, never two; cleared when that session is handed back.
--
-- Carry-over: a booking that was scanned under the old rule already had its
-- session taken at the scan. Those are stamped here, so they are not taken a
-- second time when completed.
--
-- Idempotent.

BEGIN;

ALTER TABLE bookings ADD COLUMN IF NOT EXISTS package_session_used_at TIMESTAMP;

UPDATE bookings b
SET package_session_used_at = COALESCE(b.attended_at, b.completed_at, now())
FROM client_packages cp
WHERE b.client_package_id = cp.id
  AND cp.sessions_remaining IS NOT NULL
  AND b.package_session_used_at IS NULL
  AND b.package_session_forfeited = false
  AND EXISTS (SELECT 1 FROM qr_credentials q WHERE q.booking_id = b.id AND q.status = 'USED');

CREATE TABLE IF NOT EXISTS package_visits (
    id                     BIGSERIAL PRIMARY KEY,
    client_package_id      BIGINT      NOT NULL REFERENCES client_packages(id),
    coach_profile_id       BIGINT      REFERENCES coach_profiles(id) ON DELETE SET NULL,
    qr_credential_id       BIGINT      UNIQUE REFERENCES qr_credentials(id) ON DELETE SET NULL,
    scanned_by_user_id     BIGINT      REFERENCES users(id) ON DELETE SET NULL,
    status                 VARCHAR(12) NOT NULL,
    attended_at            TIMESTAMP   NOT NULL,
    completed_at           TIMESTAMP,
    completed_by_user_id   BIGINT      REFERENCES users(id) ON DELETE SET NULL,
    cancelled_at           TIMESTAMP,
    session_used           BOOLEAN     NOT NULL DEFAULT false,
    points_awarded         INTEGER     NOT NULL DEFAULT 0,
    CONSTRAINT chk_package_visits_status CHECK (status IN ('ATTENDED', 'COMPLETED', 'CANCELLED'))
);

CREATE INDEX IF NOT EXISTS idx_package_visits_client_package ON package_visits (client_package_id);
CREATE INDEX IF NOT EXISTS idx_package_visits_coach_status ON package_visits (coach_profile_id, status);
CREATE INDEX IF NOT EXISTS idx_package_visits_scanned_by ON package_visits (scanned_by_user_id);
CREATE INDEX IF NOT EXISTS idx_package_visits_completed_by ON package_visits (completed_by_user_id);

COMMIT;
