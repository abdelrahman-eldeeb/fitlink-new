-- phase_bj — a suspended gym's hiring is withdrawn.
--
-- Owner decision 2026-09-19: a suspended gym interacts with no one. On a gym's
-- suspension its open positions are closed (CLOSED already exists), and its
-- pending invitations to coaches and the pending applications to its
-- positions become WITHDRAWN, so the coach is not left holding an invitation
-- or application nobody can ever answer (SuspensionCascadeService).
--
-- WITHDRAWN is new on both tables. It is not DECLINED (the coach said no) nor
-- REJECTED (the gym said no — and a rejected application is deleted, not kept):
-- nobody decided, the gym just left. A withdrawn row is final; reinstating the
-- gym reopens none of it.
--
-- Additive: widens two CHECK constraints, touches no row. Idempotent.

BEGIN;

ALTER TABLE gym_invitations DROP CONSTRAINT IF EXISTS gym_invitations_status_check;
ALTER TABLE gym_invitations ADD CONSTRAINT gym_invitations_status_check
    CHECK (status::text = ANY (ARRAY['PENDING', 'ACCEPTED', 'DECLINED', 'WITHDRAWN']::text[]));

ALTER TABLE coach_applications DROP CONSTRAINT IF EXISTS coach_applications_status_check;
ALTER TABLE coach_applications ADD CONSTRAINT coach_applications_status_check
    CHECK (status::text = ANY (ARRAY['PENDING', 'ACCEPTED', 'REJECTED', 'WITHDRAWN']::text[]));

COMMIT;
