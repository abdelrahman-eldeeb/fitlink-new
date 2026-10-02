-- phase_cc — clients pick a FitLink avatar instead of showing their initial
-- (owner brief 2026-10-02, trainee profile redesign).
--
-- avatar_key names one of the illustrated avatars the app ships (e.g.
-- "a03"); the artwork lives in the frontend, so only the key is stored. Null
-- means none chosen yet — the profile shows the default avatar. The service
-- validates the key's shape; it is never shown to anyone but the client.
--
-- Idempotent.

BEGIN;

ALTER TABLE client_profiles ADD COLUMN IF NOT EXISTS avatar_key VARCHAR(32);

COMMIT;
