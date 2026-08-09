-- Phase P — Slot capacity: make availability_slots.max_clients mean something
--
-- max_clients has existed since the working-hours generator was written, but
-- nothing read it: uq_bookings_slot allowed exactly one live booking per slot,
-- so every slot was individual whatever the number said. A gym setting up
-- sessions for its coaches needs real group slots, so the constraint changes
-- from "one booking per slot" to "one booking per client per slot", and the
-- seat count is enforced in BookingServiceImpl against max_clients.
--
-- is_booked keeps its column and its meaning to every existing caller — it is
-- now the derived "no seats left" flag rather than "someone booked it".

-- One live booking per slot -> one live booking per client per slot.
DROP INDEX IF EXISTS uq_bookings_slot;

CREATE UNIQUE INDEX uq_bookings_slot_client
    ON bookings (availability_slot_id, client_profile_id)
    WHERE status <> 'CANCELLED';

-- The seat count runs on every booking attempt and every slot listing.
CREATE INDEX IF NOT EXISTS idx_bookings_slot ON bookings (availability_slot_id);

-- Slots generated before this phase all carry max_clients = 1, which is still
-- correct for them; nothing needs backfilling.
