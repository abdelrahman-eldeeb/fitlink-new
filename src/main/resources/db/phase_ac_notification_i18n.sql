-- =====================================================================
-- phase_ac_notification_i18n.sql
--
-- Makes notifications translatable.
--
-- Until now a notification was a pair of baked English strings written at
-- the moment the event happened. Nothing downstream could translate them:
-- by the time the client renders the bell, "Your session with Ahmed
-- starts at 18:00" is one opaque sentence, and the Arabic UI showed it in
-- English next to a fully translated screen.
--
-- WHY THE KEY LIVES ON THE ROW RATHER THAN THE SERVER PICKING A LANGUAGE.
-- The app's language is a client-side toggle (react-i18next) and is not
-- stored against the user, so the server has no locale to render into at
-- the moment a notification is created. It also should not: a user who
-- switches to Arabic expects their whole inbox to switch, including the
-- messages that arrived last week. Storing the key and its parameters
-- and translating at render time is the only version where that works.
--
-- WHY title/body STAY. Every row written before this migration has no
-- key, and there is no way to recover one from prose. Those rows keep
-- rendering exactly as they do today, and the frontend falls back to
-- them whenever message_key is null. New rows carry both: the key for
-- rendering, the English for logs, for any non-i18n surface, and as the
-- backstop if a key is ever missing from the translation files.
-- =====================================================================

BEGIN;

ALTER TABLE notifications
    ADD COLUMN IF NOT EXISTS message_key varchar(100);

-- The interpolation values only — {"coach":"Ahmed","time":"18:00"} — never
-- the sentence. Stored as JSON text rather than a side table because they
-- are read only as a unit, by exactly one consumer, at render time.
ALTER TABLE notifications
    ADD COLUMN IF NOT EXISTS params_json text;

COMMIT;
