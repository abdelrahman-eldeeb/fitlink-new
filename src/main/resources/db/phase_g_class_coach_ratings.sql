-- Phase G — Class ratings also credit the coach who ran the class (US-57c)
--
-- A coach_ratings row previously always belonged to a 1:1 booking. It can now
-- instead belong to a class registration, so the star value a client gives a
-- class counts toward that class's coach as well as the gym.
-- Exactly one of booking_id / class_registration_id is set on any row.

ALTER TABLE coach_ratings ALTER COLUMN booking_id DROP NOT NULL;

ALTER TABLE coach_ratings
    ADD COLUMN class_registration_id BIGINT REFERENCES class_registrations(id);

-- Mirrors uq_coach_ratings_booking: one coach rating per class registration.
ALTER TABLE coach_ratings
    ADD CONSTRAINT uq_coach_ratings_class_registration UNIQUE (class_registration_id);

-- Guards the "exactly one source" rule at the database level.
ALTER TABLE coach_ratings
    ADD CONSTRAINT ck_coach_ratings_one_source CHECK (
        (booking_id IS NOT NULL AND class_registration_id IS NULL)
     OR (booking_id IS NULL AND class_registration_id IS NOT NULL)
    );
