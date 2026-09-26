-- phase_bw — home-page banners (owner brief 2026-09-26, "FitLink banner
-- management system"; owner decision the same day: banners are per home page —
-- client, coach and gym each have their own, nobody sees another role's).
--
-- banners   one row per banner; an audience holds any number of them, ordered
--           by display_order within that audience only.
--   image            base64 data URL (TEXT), like hero_slides.image,
--                    gyms.cover_image and coach_profiles.photo_image — there is
--                    no object store yet. It belongs to this row alone, so
--                    deleting the banner (a real DELETE) removes the image.
--   destination_type what the button opens (BannerDestination); NONE = no button.
--   destination_id   the coach profile / gym / class schedule for the four
--                    destinations that open one record, else NULL. No foreign
--                    key: it points into one of three tables. The service
--                    checks it on write and hides the banner on read once the
--                    record stops being open to clients.
--   language         EN / AR (owner decision 2026-09-26): the owner writes the
--                    Arabic banners separately; an Arabic app shows only AR,
--                    an English one only EN. display_order is per audience
--                    AND language.
--   status           ACTIVE / INACTIVE, the admin's switch. starts_at / ends_at
--                    (Africa/Cairo wall time, NULL = no limit) are separate: an
--                    ACTIVE banner outside its window is not shown.
--
-- The home-page read is "one audience and language, ACTIVE, in order", which
-- idx_banners_audience_order serves; the window test runs over the handful of
-- rows that leaves, so starts_at / ends_at are not indexed.
--
-- Idempotent.

BEGIN;

CREATE TABLE IF NOT EXISTS banners (
    id                BIGSERIAL     PRIMARY KEY,
    audience          VARCHAR(10)   NOT NULL,
    language          VARCHAR(2)    NOT NULL DEFAULT 'EN',
    title             VARCHAR(80)   NOT NULL,
    description       VARCHAR(200),
    image             TEXT          NOT NULL,
    cta_text          VARCHAR(30),
    destination_type  VARCHAR(30)   NOT NULL,
    destination_id    BIGINT,
    display_order     INTEGER       NOT NULL,
    status            VARCHAR(10)   NOT NULL,
    starts_at         TIMESTAMP,
    ends_at           TIMESTAMP,
    created_at        TIMESTAMP     NOT NULL DEFAULT now(),
    updated_at        TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT chk_banners_audience CHECK (audience IN ('CLIENT', 'COACH', 'GYM')),
    CONSTRAINT chk_banners_language CHECK (language IN ('EN', 'AR')),
    CONSTRAINT chk_banners_status   CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT chk_banners_window   CHECK (starts_at IS NULL OR ends_at IS NULL OR ends_at >= starts_at),
    CONSTRAINT chk_banners_order    CHECK (display_order >= 1)
);

-- A database that ran the first cut of this file (before language existed).
ALTER TABLE banners ADD COLUMN IF NOT EXISTS language VARCHAR(2) NOT NULL DEFAULT 'EN';
DO $$ BEGIN
    ALTER TABLE banners ADD CONSTRAINT chk_banners_language CHECK (language IN ('EN', 'AR'));
EXCEPTION WHEN duplicate_object THEN NULL; END $$;
DROP INDEX IF EXISTS idx_banners_audience_order;

CREATE INDEX IF NOT EXISTS idx_banners_audience_lang_order ON banners (audience, language, status, display_order);

COMMIT;
