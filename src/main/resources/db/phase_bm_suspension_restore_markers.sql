-- phase_bm — reinstatement puts back what the suspension changed.
--
-- Owner decision 2026-09-20: once a suspended coach or gym is reinstated
-- (admin, or a timed suspension running out), everything goes back to normal.
-- To give back exactly what the suspension took, and nothing its owner did,
-- each change the suspension makes is marked (SuspensionCascadeService):
--
--   gym_positions.closed_by_suspension          an OPEN position the gym's
--                                                suspension closed; reopens.
--   gym_invitations.withdrawn_by_suspension     a PENDING invitation the gym's
--   coach_applications.withdrawn_by_suspension  suspension WITHDREW (phase_bj),
--                                                and the same for applications;
--                                                pending again.
--   class_schedules.unassigned_suspended_coach_id
--                                                the coach whose suspension
--                                                took the class off them
--                                                (phase_be); it goes back to
--                                                them while it still waits.
--
-- Reinstatement clears every marker it looks at, whether or not it restored
-- the row, so each suspension is restored once. Rows withdrawn or unassigned
-- before this phase carry no marker and stay as they are.
--
-- The invitation's uniqueness (gym, coach, position) now ignores WITHDRAWN
-- rows: a withdrawal the reinstatement could not give back (the coach had
-- joined another gym) must not stop the gym inviting that coach again.
--
-- Additive: four columns (false / NULL on every existing row), one FK index,
-- and a unique constraint swapped for the partial unique index. Idempotent.

BEGIN;

ALTER TABLE gym_positions
    ADD COLUMN IF NOT EXISTS closed_by_suspension boolean DEFAULT false NOT NULL;

ALTER TABLE gym_invitations
    ADD COLUMN IF NOT EXISTS withdrawn_by_suspension boolean DEFAULT false NOT NULL;

ALTER TABLE coach_applications
    ADD COLUMN IF NOT EXISTS withdrawn_by_suspension boolean DEFAULT false NOT NULL;

ALTER TABLE class_schedules
    ADD COLUMN IF NOT EXISTS unassigned_suspended_coach_id bigint;
ALTER TABLE class_schedules DROP CONSTRAINT IF EXISTS fk_class_schedules_unassigned_suspended_coach;
ALTER TABLE class_schedules ADD CONSTRAINT fk_class_schedules_unassigned_suspended_coach
    FOREIGN KEY (unassigned_suspended_coach_id) REFERENCES coach_profiles(id) ON DELETE SET NULL;
-- Every foreign key is indexed (phase_aq).
CREATE INDEX IF NOT EXISTS idx_class_schedules_unassigned_suspended_coach_id
    ON class_schedules (unassigned_suspended_coach_id);

ALTER TABLE gym_invitations DROP CONSTRAINT IF EXISTS uq_gym_invitation;
DROP INDEX IF EXISTS uq_gym_invitation;
CREATE UNIQUE INDEX uq_gym_invitation
    ON gym_invitations (gym_id, coach_profile_id, position_id)
    WHERE status::text <> 'WITHDRAWN';

COMMIT;
