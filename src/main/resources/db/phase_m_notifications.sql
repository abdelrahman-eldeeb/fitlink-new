-- Phase M — Persisted in-app notifications (bell on Home)
--
-- NotificationService used to only write a log line, so nothing a user was
-- "notified" about was ever visible to them. Every existing notify(...) call
-- now lands here instead, read under the bell.
--
-- user_id is a plain FK column, not an entity association: notify(...) is
-- called from inside many other transactions and shouldn't add a User read
-- to each one.

CREATE TABLE notifications (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT       NOT NULL REFERENCES users(id),
    title      VARCHAR(150) NOT NULL,
    body       VARCHAR(1000) NOT NULL,
    is_read    BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP    NOT NULL DEFAULT now()
);

-- Serves both the inbox list (newest first) and the unread-count badge.
CREATE INDEX idx_notifications_user_created ON notifications (user_id, created_at);

-- 4-hour session reminder needs a sent-marker so a restart or a delayed
-- scheduler run can't send the same reminder twice. Existing bookings are
-- left NULL; any already inside the window get one reminder on first run.
ALTER TABLE bookings
    ADD COLUMN reminder_sent_at TIMESTAMP;
