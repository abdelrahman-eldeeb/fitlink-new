-- =====================================================================
-- phase_q_slot_duration_and_delivery_mode.sql
--
-- Two related changes to how a coach's availability is described.
--
-- 1. SLOT DURATION replaces SLOTS PER HOUR.
--    slots_per_hour could only express durations that divide 60 exactly
--    (60/30/20/15/12/10...), so a 45-minute session was unrepresentable.
--    A duration in minutes says the same thing without that constraint.
--    Existing rows are converted: 60 / slots_per_hour.
--
-- 2. DELIVERY MODE splits online from in-person.
--    A coach now keeps two separate schedules. Existing rows become
--    IN_PERSON, which is what they effectively were.
--
--    Slots carry the mode too, so a client browsing knows which they are
--    booking. Note there is deliberately NO per-mode uniqueness added:
--    a coach still cannot hold two slots at the same start time, because
--    they cannot be online and in a gym simultaneously.
-- =====================================================================

BEGIN;

-- ── 1. working_hours ─────────────────────────────────────────────────
ALTER TABLE working_hours
    ADD COLUMN IF NOT EXISTS slot_duration_minutes integer,
    ADD COLUMN IF NOT EXISTS delivery_mode varchar(20);

-- Convert existing schedules, guarding against a 0 that would divide by zero.
UPDATE working_hours
   SET slot_duration_minutes = COALESCE(60 / NULLIF(slots_per_hour, 0), 60)
 WHERE slot_duration_minutes IS NULL;

UPDATE working_hours
   SET delivery_mode = 'IN_PERSON'
 WHERE delivery_mode IS NULL;

ALTER TABLE working_hours
    ALTER COLUMN slot_duration_minutes SET NOT NULL,
    ALTER COLUMN slot_duration_minutes SET DEFAULT 60,
    ALTER COLUMN delivery_mode SET NOT NULL,
    ALTER COLUMN delivery_mode SET DEFAULT 'IN_PERSON';

ALTER TABLE working_hours
    DROP CONSTRAINT IF EXISTS chk_working_hours_delivery_mode;
ALTER TABLE working_hours
    ADD CONSTRAINT chk_working_hours_delivery_mode
    CHECK (delivery_mode IN ('ONLINE', 'IN_PERSON'));

ALTER TABLE working_hours
    DROP CONSTRAINT IF EXISTS chk_working_hours_slot_duration;
ALTER TABLE working_hours
    ADD CONSTRAINT chk_working_hours_slot_duration
    CHECK (slot_duration_minutes BETWEEN 5 AND 480);

-- slots_per_hour is now fully derived from the duration; drop it so the two
-- can never disagree.
ALTER TABLE working_hours DROP COLUMN IF EXISTS slots_per_hour;

-- The old uniqueness was (coach, day), i.e. one shift per coach per weekday.
-- That is exactly what splitting online from in-person has to break: a coach
-- may now work Monday morning at a gym and Monday evening online. Widening the
-- key to include the mode keeps one shift per mode per day, which still stops a
-- coach from filing two competing in-person schedules for the same weekday.
-- The two shifts are additionally prevented from overlapping in time by
-- WorkingHoursService.validateNoOverlap — nobody is in two places at once.
ALTER TABLE working_hours DROP CONSTRAINT IF EXISTS uq_working_hours_day;
ALTER TABLE working_hours
    DROP CONSTRAINT IF EXISTS uq_working_hours_day_mode;
ALTER TABLE working_hours
    ADD CONSTRAINT uq_working_hours_day_mode
    UNIQUE (coach_profile_id, day_of_week, delivery_mode);

-- ── 2. availability_slots ────────────────────────────────────────────
ALTER TABLE availability_slots
    ADD COLUMN IF NOT EXISTS delivery_mode varchar(20);

UPDATE availability_slots
   SET delivery_mode = 'IN_PERSON'
 WHERE delivery_mode IS NULL;

ALTER TABLE availability_slots
    ALTER COLUMN delivery_mode SET NOT NULL,
    ALTER COLUMN delivery_mode SET DEFAULT 'IN_PERSON';

ALTER TABLE availability_slots
    DROP CONSTRAINT IF EXISTS chk_availability_slots_delivery_mode;
ALTER TABLE availability_slots
    ADD CONSTRAINT chk_availability_slots_delivery_mode
    CHECK (delivery_mode IN ('ONLINE', 'IN_PERSON'));

COMMIT;
