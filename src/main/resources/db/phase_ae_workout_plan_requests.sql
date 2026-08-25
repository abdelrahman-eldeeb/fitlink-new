-- =====================================================================
-- phase_ae_workout_plan_requests.sql
--
-- A client asking their coach for a workout plan on a booked session,
-- completing the set: diet plans and grocery lists are asked for per
-- day off a package, a workout plan is asked for per session off the
-- booking itself.
--
-- WHY THIS ONE HANGS OFF A BOOKING AND NOT A PACKAGE. workout_plans
-- already does — booking_id NOT NULL UNIQUE, one plan per session. A
-- request is a plan that hasn't been written yet, so it is keyed the
-- same way. That also means it needs no entitlement check of its own:
-- the client already paid for the session, whether with a package, a
-- membership, cash or credit, and the plan is part of coaching it.
-- Nothing here consults coach_packages.
--
-- WHY ONLINE SESSIONS ONLY. In person the coach is standing next to
-- the client and the plan is the session. Online, the client works
-- alone against whatever was written down, so the written plan is the
-- deliverable rather than a nicety — that asymmetry is the whole
-- reason this request type exists. Enforced in the service against
-- availability_slots.delivery_mode / bookings.session_type rather than
-- here: a booking can be moved between modes (see SessionType.inMode),
-- and a CHECK on a column this table doesn't own could not follow it.
--
-- NO decline_reason COLUMN AND NO DECLINED STATUS, unlike the diet and
-- grocery requests. A coach who does not want to write a plan simply
-- does not write one, and the session happens anyway — there is no day
-- being held open and nothing the client must be told to unblock. The
-- request is a nudge with two ends: pending, or answered by a plan
-- appearing.
-- =====================================================================

BEGIN;

CREATE TABLE IF NOT EXISTS workout_plan_requests (
    id                bigserial PRIMARY KEY,
    booking_id        bigint NOT NULL REFERENCES bookings(id) ON DELETE CASCADE,
    client_profile_id bigint NOT NULL REFERENCES client_profiles(id),
    coach_profile_id  bigint NOT NULL REFERENCES coach_profiles(id),
    status            varchar(10) NOT NULL DEFAULT 'PENDING',
    note              varchar(500),
    created_at        timestamp NOT NULL DEFAULT now(),
    responded_at      timestamp,

    CONSTRAINT chk_workout_plan_requests_status CHECK (
        status IN ('PENDING', 'FULFILLED'))
);

-- One request per session, ever. Not partial like the diet and grocery
-- indexes: those exclude DECLINED so a turned-down day can be asked for
-- again, and there is no DECLINED here to exclude. Once a plan exists
-- the request is FULFILLED and asking again would be asking for
-- something the client already has.
CREATE UNIQUE INDEX IF NOT EXISTS uq_workout_plan_requests_booking
    ON workout_plan_requests (booking_id);

-- The coach's badge lookup: every session of theirs still waiting on a
-- plan, so the bookings list can mark them in one query rather than one
-- per card.
CREATE INDEX IF NOT EXISTS idx_workout_plan_requests_coach_status
    ON workout_plan_requests (coach_profile_id, status);

CREATE INDEX IF NOT EXISTS idx_workout_plan_requests_client
    ON workout_plan_requests (client_profile_id, status);

COMMIT;
