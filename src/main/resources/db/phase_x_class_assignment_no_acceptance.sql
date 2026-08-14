-- =====================================================================
-- phase_x_class_assignment_no_acceptance.sql
--
-- Coach class assignment no longer has an acceptance step. A gym
-- scheduling its own staff is not making an offer: the class lands in
-- the coach's upcoming list and they are notified, and that is all.
--
-- The accept/reject endpoints are gone, so any row left at PENDING has
-- no way to ever leave that state — the coach would see "Needs reply"
-- on a class with nothing to reply to. Those rows are the same thing
-- ACCEPTED now means: assigned.
--
-- The column and the enum value both stay. class_schedules.
-- coach_assignment_status is still what distinguishes an assigned class
-- from an unassigned one (NULL), and dropping PENDING from the check
-- constraint would break any row written by an older build mid-deploy.
-- It is simply never written any more.
-- =====================================================================

BEGIN;

UPDATE class_schedules
   SET coach_assignment_status = 'ACCEPTED'
 WHERE coach_assignment_status = 'PENDING'
   AND coach_profile_id IS NOT NULL;

-- A status without a coach was never valid; clear any that exist so the
-- two columns agree.
UPDATE class_schedules
   SET coach_assignment_status = NULL
 WHERE coach_profile_id IS NULL
   AND coach_assignment_status IS NOT NULL;

COMMIT;
