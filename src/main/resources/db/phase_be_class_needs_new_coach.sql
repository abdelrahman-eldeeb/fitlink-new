-- phase_be — a class taken off a suspended coach waits for a new one.
--
-- Owner decision 2026-09-19: when a coach is suspended, every upcoming class
-- they teach is unassigned (coach_profile_id and coach_assignment_status
-- cleared, as the gym's own unassign does) and hidden from clients until the
-- gym assigns somebody else (SuspensionCascadeService).
--
-- A coach-less class is otherwise a valid state the gym chose, and stays on
-- sale, so "no coach" alone cannot mean "hidden". This flag is what marks the
-- ones the suspension emptied. Assigning a coach clears it; reinstating the
-- suspended coach does not.
--
-- Additive: every existing row gets false. Idempotent.

BEGIN;

ALTER TABLE class_schedules
    ADD COLUMN IF NOT EXISTS needs_new_coach boolean DEFAULT false NOT NULL;

-- Waiting for a coach and having one are exclusive.
ALTER TABLE class_schedules DROP CONSTRAINT IF EXISTS ck_class_schedules_needs_new_coach;
ALTER TABLE class_schedules ADD CONSTRAINT ck_class_schedules_needs_new_coach
    CHECK (NOT needs_new_coach OR coach_profile_id IS NULL);

COMMIT;
