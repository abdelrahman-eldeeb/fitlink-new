-- Phase O — Training Background: multiple trainers and multiple gyms per client
--
-- client_profiles held exactly one trainer and one gym
-- (previous_coach_profile_id / previous_trainer_other, trains_at_gym_id /
-- trains_at_gym_other). Clients routinely have several of each, so those move
-- to their own tables. Each row is either a platform record (coach_profile_id /
-- gym_id) or free text (other_name) for someone not on FitLink.
--
-- The old columns are NOT dropped here. They are backfilled into the new tables
-- and then left alone, so this is reversible and nothing is lost if the new
-- surface needs rolling back. Drop them once you're happy:
--     ALTER TABLE client_profiles
--         DROP COLUMN previous_coach_profile_id, DROP COLUMN previous_trainer_other,
--         DROP COLUMN trains_at_gym_id,          DROP COLUMN trains_at_gym_other;

CREATE TABLE client_previous_trainers (
    id                BIGSERIAL PRIMARY KEY,
    client_profile_id BIGINT NOT NULL REFERENCES client_profiles(id),
    coach_profile_id  BIGINT REFERENCES coach_profiles(id),
    other_name        VARCHAR(150),
    CONSTRAINT ck_client_previous_trainers_one_source CHECK (
        (coach_profile_id IS NOT NULL AND other_name IS NULL)
     OR (coach_profile_id IS NULL     AND other_name IS NOT NULL)
    )
);

CREATE TABLE client_training_gyms (
    id                BIGSERIAL PRIMARY KEY,
    client_profile_id BIGINT NOT NULL REFERENCES client_profiles(id),
    gym_id            BIGINT REFERENCES gyms(id),
    other_name        VARCHAR(150),
    CONSTRAINT ck_client_training_gyms_one_source CHECK (
        (gym_id IS NOT NULL AND other_name IS NULL)
     OR (gym_id IS NULL     AND other_name IS NOT NULL)
    )
);

CREATE INDEX idx_client_previous_trainers_client ON client_previous_trainers (client_profile_id);
CREATE INDEX idx_client_training_gyms_client     ON client_training_gyms (client_profile_id);

-- Backfill whatever each client already had, so nobody's existing answer is lost.
INSERT INTO client_previous_trainers (client_profile_id, coach_profile_id, other_name)
SELECT id, previous_coach_profile_id, NULL
FROM client_profiles WHERE previous_coach_profile_id IS NOT NULL;

INSERT INTO client_previous_trainers (client_profile_id, coach_profile_id, other_name)
SELECT id, NULL, previous_trainer_other
FROM client_profiles
WHERE previous_trainer_other IS NOT NULL AND TRIM(previous_trainer_other) <> '';

INSERT INTO client_training_gyms (client_profile_id, gym_id, other_name)
SELECT id, trains_at_gym_id, NULL
FROM client_profiles WHERE trains_at_gym_id IS NOT NULL;

INSERT INTO client_training_gyms (client_profile_id, gym_id, other_name)
SELECT id, NULL, trains_at_gym_other
FROM client_profiles
WHERE trains_at_gym_other IS NOT NULL AND TRIM(trains_at_gym_other) <> '';
