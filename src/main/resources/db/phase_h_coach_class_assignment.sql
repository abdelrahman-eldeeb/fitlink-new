-- Phase H — Coach accept/reject for assigned classes (US-57d)
--
-- A class with a coach now tracks whether that coach has agreed to run it.
-- There is no REJECTED value: declining clears class_schedules.coach_profile_id,
-- so the class drops off the coach's list and returns to the gym's pool.
--
-- Order matters: the column and its backfill come first, because the pairing
-- constraint at the bottom is violated by any already-assigned class until
-- that backfill has run.

ALTER TABLE class_schedules
    ADD COLUMN coach_assignment_status VARCHAR(10);

-- Classes that already had a coach predate accept/reject, so treat them as
-- agreed rather than surfacing stale approval requests to those coaches.
UPDATE class_schedules
SET coach_assignment_status = 'ACCEPTED'
WHERE coach_profile_id IS NOT NULL;

ALTER TABLE class_schedules
    ADD CONSTRAINT ck_class_schedules_assignment_status
        CHECK (coach_assignment_status IS NULL
               OR coach_assignment_status IN ('PENDING', 'ACCEPTED'));

-- Status and coach must agree in both directions: a coach implies a status,
-- and no coach implies no status.
ALTER TABLE class_schedules
    ADD CONSTRAINT ck_class_schedules_assignment_pairing
        CHECK ((coach_profile_id IS NULL     AND coach_assignment_status IS NULL)
            OR (coach_profile_id IS NOT NULL AND coach_assignment_status IS NOT NULL));
