-- phase_bl — a class still waiting for a new coach 2 hours before it starts
-- is cancelled, and admin decides on the refunds.
--
-- Owner decision 2026-09-20, on top of phase_be: a class taken off a suspended
-- coach (needs_new_coach) is listed to clients as "coach being replaced", and
-- if the gym has not assigned a coach by start − 2h a scheduled job
-- (ClassNoCoachCancellationScheduler) cancels it. Its payments are NOT
-- refunded automatically: they stay HELD in admin credit, unsendable, and
-- admin refunds them from "Classes cancelled for no coach".
--
-- class_schedules.cancelled_no_coach_at — when the job cancelled it. Set
-- once, never cleared. The CHECK makes the owner's "once cancelled it can't be
-- reassigned or reopened" a property of the row: it stays inactive and keeps
-- needs_new_coach, and ck_class_schedules_needs_new_coach (phase_be) already
-- forbids a coach while that flag is set.
--
-- class_registrations.no_coach_refunded_at — when admin refunded this place
-- from that queue. Tells a place refunded there apart from one refunded
-- earlier some other way (an early client cancel), which the queue leaves out.
--
-- Additive: two nullable columns, every existing row NULL. Idempotent.

BEGIN;

ALTER TABLE class_schedules
    ADD COLUMN IF NOT EXISTS cancelled_no_coach_at timestamp without time zone;

ALTER TABLE class_schedules DROP CONSTRAINT IF EXISTS ck_class_schedules_cancelled_no_coach;
ALTER TABLE class_schedules ADD CONSTRAINT ck_class_schedules_cancelled_no_coach
    CHECK (cancelled_no_coach_at IS NULL OR (NOT is_active AND needs_new_coach));

-- What the job sweeps every five minutes: few rows, so a partial index.
CREATE INDEX IF NOT EXISTS ix_class_schedules_awaiting_coach
    ON class_schedules (class_date, start_time)
    WHERE needs_new_coach AND is_active;

ALTER TABLE class_registrations
    ADD COLUMN IF NOT EXISTS no_coach_refunded_at timestamp without time zone;

COMMIT;
