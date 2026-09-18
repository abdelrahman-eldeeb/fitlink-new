-- phase_ba — a split payment is sent share by share; a class place taken again is a new row
--
-- 1. Per-share payout (owner decision 2026-09-19).
--    A card or credit payment split between a coach and a gym used to wait
--    whole while either was suspended, because admin's Send paid both sides in
--    one step. Now Send pays whichever side is not suspended, and the other
--    side's share stays HELD until that party is reinstated.
--
--    coach_released_at / gym_released_at record that ONE side's share left
--    admin credit on its own. They are claimed by a conditional UPDATE
--    ("... AND coach_released_at IS NULL"), so each share is sent exactly once
--    however many Sends race. The payment stays HELD until every share with
--    money in it has gone; the last one flips it to RELEASED with released_at.
--    A payment sent whole in one Send (nobody suspended) sets neither column —
--    released_at speaks for both sides, exactly as before this file.
--
--    Earnings and revenue count a side's share once it reached that side's
--    credit: RELEASED, or that side's column set, dated
--    COALESCE(<side>_released_at, released_at, paid_at).
--
-- 2. A class place taken again is a new class_registrations row (bug fix,
--    2026-09-19). Re-registering reused the cancelled row; a payment is unique
--    per registration, so the second place recorded no payment, and a second
--    cancel refunded out of the first payment again — or handed back the first
--    cancel's kept half, which was already owed to the gym. Bookings already
--    work this way (uq_bookings_slot_client ... WHERE status <> 'CANCELLED').
--    A cancelled place is now history: it keeps its payment, QR code and promo
--    redemption, and at most one place per client per class is not CANCELLED.
--
-- Existing rows: both new columns NULL, which means what every row meant
-- before. No existing pair has two rows, so the new index builds cleanly.

BEGIN;

ALTER TABLE payments ADD COLUMN coach_released_at timestamp without time zone;
ALTER TABLE payments ADD COLUMN gym_released_at timestamp without time zone;

ALTER TABLE class_registrations DROP CONSTRAINT uq_class_registrations_schedule_client;

CREATE UNIQUE INDEX uq_class_registrations_schedule_client_live
    ON class_registrations (class_schedule_id, client_profile_id)
    WHERE status <> 'CANCELLED';

COMMIT;
