-- phase_bv — coach ↔ client messaging on a package (owner brief 2026-09-26,
-- "Feature 6: coach ↔ client package messaging").
--
-- A conversation is always about one purchase: a client_packages row, which
-- already names the client and the coach who sold it. It is not user-to-user
-- chat — there is no way to open one without a package both people are on.
--
-- Tables:
--   package_conversations  one per (purchase, coach). The coach is stored even
--                          though the package names one, because a gym can
--                          reassign a package's coach (ClientPackageService.
--                          assignCoach): the new coach gets a fresh
--                          conversation and the old one keeps its history,
--                          read-only. uq_pkg_conv_package_coach makes the
--                          "open" call safe to race (INSERT … ON CONFLICT).
--                          last_message_* is denormalised for the inbox list;
--                          *_last_read_message_id is each side's read
--                          watermark (unread = the other side's messages with
--                          a higher id).
--   package_messages       append-only. sender_role says which side wrote it;
--                          sender_user_id is always the signed-in account,
--                          never a request field. message_type is TEXT only
--                          for now; the column exists so attachments / system
--                          messages can be added without reshaping the table.
--
-- notifications gains ref_type / ref_id: what a notification is about, so the
-- bell can open it and so opening a conversation can mark its message
-- notifications read in one statement. Nullable — no older row has one.
--
-- Whether a conversation may still be written to is NOT stored: it is derived
-- from the package every time (paid, coach assigned, not expired / refunded /
-- used up, still this coach, neither side suspended), exactly as the other
-- package entitlements are. A stored status would drift from the package.
--
-- Idempotent.

BEGIN;

CREATE TABLE IF NOT EXISTS package_conversations (
    id                           BIGSERIAL  PRIMARY KEY,
    client_package_id            BIGINT     NOT NULL REFERENCES client_packages (id),
    coach_profile_id             BIGINT     NOT NULL REFERENCES coach_profiles (id),
    client_profile_id            BIGINT     NOT NULL REFERENCES client_profiles (id),
    created_at                   TIMESTAMP  NOT NULL DEFAULT now(),
    updated_at                   TIMESTAMP  NOT NULL DEFAULT now(),
    last_message_id              BIGINT,
    last_message_at              TIMESTAMP,
    client_last_read_message_id  BIGINT,
    coach_last_read_message_id   BIGINT,
    CONSTRAINT uq_pkg_conv_package_coach UNIQUE (client_package_id, coach_profile_id)
);

CREATE INDEX IF NOT EXISTS idx_pkg_conv_coach_last  ON package_conversations (coach_profile_id, last_message_at DESC);
CREATE INDEX IF NOT EXISTS idx_pkg_conv_client_last ON package_conversations (client_profile_id, last_message_at DESC);

CREATE TABLE IF NOT EXISTS package_messages (
    id               BIGSERIAL     PRIMARY KEY,
    conversation_id  BIGINT        NOT NULL REFERENCES package_conversations (id),
    sender_user_id   BIGINT        NOT NULL REFERENCES users (id),
    sender_role      VARCHAR(10)   NOT NULL,
    message_type     VARCHAR(10)   NOT NULL DEFAULT 'TEXT',
    content          VARCHAR(2000) NOT NULL,
    created_at       TIMESTAMP     NOT NULL DEFAULT now(),
    CONSTRAINT ck_pkg_msg_sender_role CHECK (sender_role IN ('CLIENT', 'COACH')),
    CONSTRAINT ck_pkg_msg_type CHECK (message_type IN ('TEXT')),
    CONSTRAINT ck_pkg_msg_content CHECK (length(btrim(content)) > 0)
);

-- History pages walk (conversation, id) backwards; unread counts read the same range.
CREATE INDEX IF NOT EXISTS idx_pkg_msg_conversation_id ON package_messages (conversation_id, id DESC);
CREATE INDEX IF NOT EXISTS idx_pkg_msg_sender_user     ON package_messages (sender_user_id);

DO $$ BEGIN
    ALTER TABLE package_conversations
        ADD CONSTRAINT fk_pkg_conv_last_message FOREIGN KEY (last_message_id) REFERENCES package_messages (id);
EXCEPTION WHEN duplicate_object THEN NULL; END $$;

ALTER TABLE notifications ADD COLUMN IF NOT EXISTS ref_type VARCHAR(30);
ALTER TABLE notifications ADD COLUMN IF NOT EXISTS ref_id   BIGINT;

-- Marking a conversation's notifications read: (user, ref) among the unread.
CREATE INDEX IF NOT EXISTS idx_notifications_user_ref_unread
    ON notifications (user_id, ref_type, ref_id) WHERE is_read = false;

COMMIT;
