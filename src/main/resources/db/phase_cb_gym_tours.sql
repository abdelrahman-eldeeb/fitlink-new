-- phase_cb — the 360° gym tour becomes a real tour (owner brief 2026-09-30,
-- "360° gym virtual tour implementation").
--
-- Before this, a gym's tour was just its gym_areas rows (one R2 panorama each)
-- and gym_area_links, one per FORWARD/RIGHT/BACK/LEFT, drawn at a fixed yaw.
-- Every area was visible to everyone the moment it was uploaded.
--
-- gym_tours        one row per gym that has a tour: DRAFT until an admin
--                  publishes it, and only a PUBLISHED tour is shown to clients
--                  and coaches (the gym's own manager and admin see a draft).
--                  start_area_id is where a visitor lands; SET NULL if that
--                  area is deleted (the service then picks the next one).
-- gym_areas        initial_yaw / initial_pitch: the direction a visitor faces
--                  on arrival, in radians, set by the admin from the viewer.
--                  thumbnail_file_id: a small copy of the panorama for lists
--                  and the area picker (public, like the panorama).
-- gym_area_links   now a hotspot: yaw / pitch (radians) where the arrow sits,
--                  placed by clicking the panorama, and an optional label.
--                  direction stays for rows drawn before this (backfilled into
--                  yaw) and is no longer written. One arrow per destination
--                  replaces one arrow per direction.
--
-- No gym has tour data in any database at the time of writing; the backfills
-- are here for completeness and to keep this idempotent.
--
-- Idempotent.

BEGIN;

CREATE TABLE IF NOT EXISTS gym_tours (
    id             BIGSERIAL    PRIMARY KEY,
    gym_id         BIGINT       NOT NULL REFERENCES gyms(id),
    status         VARCHAR(10)  NOT NULL DEFAULT 'DRAFT',
    start_area_id  BIGINT       REFERENCES gym_areas(id) ON DELETE SET NULL,
    published_at   TIMESTAMP,
    created_at     TIMESTAMP    NOT NULL DEFAULT now(),
    updated_at     TIMESTAMP    NOT NULL DEFAULT now(),
    CONSTRAINT uq_gym_tours_gym     UNIQUE (gym_id),
    CONSTRAINT chk_gym_tours_status CHECK (status IN ('DRAFT', 'PUBLISHED')),
    -- A published tour always has somewhere to land.
    CONSTRAINT chk_gym_tours_published_start CHECK (status <> 'PUBLISHED' OR start_area_id IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_gym_tours_start_area_id ON gym_tours (start_area_id);

ALTER TABLE gym_areas ADD COLUMN IF NOT EXISTS initial_yaw       DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE gym_areas ADD COLUMN IF NOT EXISTS initial_pitch     DOUBLE PRECISION NOT NULL DEFAULT 0;
ALTER TABLE gym_areas ADD COLUMN IF NOT EXISTS thumbnail_file_id UUID REFERENCES files(id);
ALTER TABLE gym_areas ADD COLUMN IF NOT EXISTS updated_at        TIMESTAMP NOT NULL DEFAULT now();
CREATE UNIQUE INDEX IF NOT EXISTS uq_gym_areas_thumbnail_file_id ON gym_areas (thumbnail_file_id);
DO $$ BEGIN
    ALTER TABLE gym_areas ADD CONSTRAINT chk_gym_areas_view
        CHECK (initial_yaw >= 0 AND initial_yaw < 6.2832 AND initial_pitch BETWEEN -1.5708 AND 1.5708);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

ALTER TABLE gym_area_links ADD COLUMN IF NOT EXISTS yaw        DOUBLE PRECISION;
ALTER TABLE gym_area_links ADD COLUMN IF NOT EXISTS pitch      DOUBLE PRECISION;
ALTER TABLE gym_area_links ADD COLUMN IF NOT EXISTS label      VARCHAR(60);
ALTER TABLE gym_area_links ADD COLUMN IF NOT EXISTS updated_at TIMESTAMP NOT NULL DEFAULT now();
-- The yaw the old fixed-direction arrows were drawn at, slightly below the horizon.
UPDATE gym_area_links SET
    yaw = CASE direction WHEN 'FORWARD' THEN 0 WHEN 'RIGHT' THEN pi() / 2
                         WHEN 'BACK' THEN pi() ELSE 3 * pi() / 2 END,
    pitch = -0.35
WHERE yaw IS NULL;
ALTER TABLE gym_area_links ALTER COLUMN yaw   SET NOT NULL;
ALTER TABLE gym_area_links ALTER COLUMN pitch SET NOT NULL;
ALTER TABLE gym_area_links ALTER COLUMN direction DROP NOT NULL;
ALTER TABLE gym_area_links DROP CONSTRAINT IF EXISTS gym_area_links_unique_direction;
DO $$ BEGIN
    ALTER TABLE gym_area_links ADD CONSTRAINT uq_gym_area_links_target UNIQUE (from_area_id, to_area_id);
EXCEPTION WHEN duplicate_object OR duplicate_table THEN NULL; END $$;
DO $$ BEGIN
    ALTER TABLE gym_area_links ADD CONSTRAINT chk_gym_area_links_position
        CHECK (yaw >= 0 AND yaw < 6.2832 AND pitch BETWEEN -1.5708 AND 1.5708);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

-- Tours that were already visible stay visible: any gym with areas gets a
-- PUBLISHED tour starting at its first area.
INSERT INTO gym_tours (gym_id, status, start_area_id, published_at)
SELECT a.gym_id, 'PUBLISHED',
       (SELECT a2.id FROM gym_areas a2 WHERE a2.gym_id = a.gym_id ORDER BY a2.order_index, a2.id LIMIT 1),
       now()
FROM gym_areas a
GROUP BY a.gym_id
ON CONFLICT (gym_id) DO NOTHING;

COMMIT;
