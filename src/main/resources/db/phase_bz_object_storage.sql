-- phase_bz — Object storage on Cloudflare R2 (owner brief 2026-09-30).
--
-- Until now every uploaded file lived inline, as a base64 data URL in a TEXT
-- column of the row it belongs to. This adds the `files` table FILE_SECURITY.md
-- §4 designed, and a `*_file_id` column beside each of the nine inline columns.
--
--   coach_certifications.pdf_data            → document_file_id   PRIVATE
--   health_notes.pdf_attachment              → pdf_file_id        PRIVATE
--   coach_portfolio_photos.image_data        → image_file_id      PRIVATE
--   penalty_appeals.evidence                 → evidence_file_id   PRIVATE
--   coach_profiles.photo_image               → photo_file_id      PUBLIC
--   gyms.cover_image                         → cover_file_id      PUBLIC
--   gym_areas.panorama_image                 → panorama_file_id   PUBLIC
--   hero_slides.image                        → image_file_id      PUBLIC
--   banners.image                            → image_file_id      PUBLIC
--
-- New uploads go to R2 and fill only the *_file_id column. The old TEXT
-- columns are kept, not dropped: existing rows are copied to R2 by
-- InlineFileMigrator at startup (idempotent — it only picks rows whose
-- *_file_id is still null), and the inline copy stays until the owner has
-- checked the result, as the rollback path. A later phase clears them.
-- Readers prefer the file and fall back to the inline value.
--
-- The object key in R2 is `<id>.<ext>`: never a user-supplied name. The row is
-- soft-deleted (deleted_at); bytes_removed_at records when the object itself
-- was removed from the bucket, which a certificate never is (FILE_SECURITY §4).
--
-- processing_status has one value today, VALIDATED: the file passed
-- StoredDocumentPolicy (size, type against the file's own signature, PDF
-- trailer, image dimensions, polyglots) and had its metadata stripped. It is
-- NOT malware-scanned — that needs a scanner, which is still open. The column
-- is where PENDING/CLEAN/REJECTED go when one exists.
--
-- Idempotent.

BEGIN;

CREATE TABLE IF NOT EXISTS files (
    id                  UUID         PRIMARY KEY,
    purpose             VARCHAR(30)  NOT NULL,
    visibility          VARCHAR(10)  NOT NULL,
    content_type        VARCHAR(100) NOT NULL,
    size_bytes          BIGINT       NOT NULL,
    sha256              VARCHAR(64)  NOT NULL,
    owner_user_id       BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    uploaded_by_user_id BIGINT       REFERENCES users (id) ON DELETE SET NULL,
    processing_status   VARCHAR(20)  NOT NULL,
    created_at          TIMESTAMP    NOT NULL,
    deleted_at          TIMESTAMP,
    bytes_removed_at    TIMESTAMP,
    CONSTRAINT chk_files_purpose CHECK (purpose IN (
        'COACH_CERTIFICATE', 'HEALTH_NOTE_PDF', 'PORTFOLIO_PHOTO', 'PENALTY_EVIDENCE',
        'COACH_PHOTO', 'GYM_COVER', 'GYM_PANORAMA', 'HERO_SLIDE', 'BANNER')),
    -- Visibility follows from the purpose and nothing else. Stated twice (here
    -- and in FilePurpose) so a bug on one side cannot make a certificate public.
    CONSTRAINT chk_files_visibility CHECK (
        (visibility = 'PRIVATE' AND purpose IN
            ('COACH_CERTIFICATE', 'HEALTH_NOTE_PDF', 'PORTFOLIO_PHOTO', 'PENALTY_EVIDENCE'))
        OR (visibility = 'PUBLIC' AND purpose IN
            ('COACH_PHOTO', 'GYM_COVER', 'GYM_PANORAMA', 'HERO_SLIDE', 'BANNER'))),
    CONSTRAINT chk_files_content_type CHECK (content_type IN
        ('application/pdf', 'image/png', 'image/jpeg', 'image/webp')),
    CONSTRAINT chk_files_size CHECK (size_bytes > 0 AND size_bytes <= 5242880),
    CONSTRAINT chk_files_status CHECK (processing_status IN ('VALIDATED')),
    CONSTRAINT chk_files_bytes_removed CHECK (bytes_removed_at IS NULL OR deleted_at IS NOT NULL)
);

CREATE INDEX IF NOT EXISTS idx_files_owner_user_id       ON files (owner_user_id);
CREATE INDEX IF NOT EXISTS idx_files_uploaded_by_user_id ON files (uploaded_by_user_id);

-- One file belongs to one slot: the unique index is also the FK's index.
ALTER TABLE coach_certifications   ADD COLUMN IF NOT EXISTS document_file_id UUID REFERENCES files (id);
ALTER TABLE health_notes           ADD COLUMN IF NOT EXISTS pdf_file_id      UUID REFERENCES files (id);
ALTER TABLE coach_portfolio_photos ADD COLUMN IF NOT EXISTS image_file_id    UUID REFERENCES files (id);
ALTER TABLE penalty_appeals        ADD COLUMN IF NOT EXISTS evidence_file_id UUID REFERENCES files (id);
ALTER TABLE coach_profiles         ADD COLUMN IF NOT EXISTS photo_file_id    UUID REFERENCES files (id);
ALTER TABLE gyms                   ADD COLUMN IF NOT EXISTS cover_file_id    UUID REFERENCES files (id);
ALTER TABLE gym_areas              ADD COLUMN IF NOT EXISTS panorama_file_id UUID REFERENCES files (id);
ALTER TABLE hero_slides            ADD COLUMN IF NOT EXISTS image_file_id    UUID REFERENCES files (id);
ALTER TABLE banners                ADD COLUMN IF NOT EXISTS image_file_id    UUID REFERENCES files (id);

CREATE UNIQUE INDEX IF NOT EXISTS uq_coach_certifications_document_file_id ON coach_certifications   (document_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_health_notes_pdf_file_id              ON health_notes           (pdf_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_coach_portfolio_photos_image_file_id  ON coach_portfolio_photos (image_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_penalty_appeals_evidence_file_id      ON penalty_appeals        (evidence_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_coach_profiles_photo_file_id          ON coach_profiles         (photo_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_gyms_cover_file_id                    ON gyms                   (cover_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_gym_areas_panorama_file_id            ON gym_areas              (panorama_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_hero_slides_image_file_id             ON hero_slides            (image_file_id);
CREATE UNIQUE INDEX IF NOT EXISTS uq_banners_image_file_id                 ON banners                (image_file_id);

-- The four required inline columns become optional; "one or the other" is
-- what is required now.
ALTER TABLE coach_certifications   ALTER COLUMN pdf_data       DROP NOT NULL;
ALTER TABLE coach_portfolio_photos ALTER COLUMN image_data     DROP NOT NULL;
ALTER TABLE gym_areas              ALTER COLUMN panorama_image DROP NOT NULL;
ALTER TABLE banners                ALTER COLUMN image          DROP NOT NULL;

ALTER TABLE coach_certifications DROP CONSTRAINT IF EXISTS chk_coach_certifications_document;
ALTER TABLE coach_certifications ADD CONSTRAINT chk_coach_certifications_document
    CHECK (pdf_data IS NOT NULL OR document_file_id IS NOT NULL);
ALTER TABLE coach_portfolio_photos DROP CONSTRAINT IF EXISTS chk_coach_portfolio_photos_image;
ALTER TABLE coach_portfolio_photos ADD CONSTRAINT chk_coach_portfolio_photos_image
    CHECK (image_data IS NOT NULL OR image_file_id IS NOT NULL);
ALTER TABLE gym_areas DROP CONSTRAINT IF EXISTS chk_gym_areas_panorama;
ALTER TABLE gym_areas ADD CONSTRAINT chk_gym_areas_panorama
    CHECK (panorama_image IS NOT NULL OR panorama_file_id IS NOT NULL);
ALTER TABLE banners DROP CONSTRAINT IF EXISTS chk_banners_image;
ALTER TABLE banners ADD CONSTRAINT chk_banners_image
    CHECK (image IS NOT NULL OR image_file_id IS NOT NULL);

COMMIT;
