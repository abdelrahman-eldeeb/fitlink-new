-- phase_cd — coaches give their Egyptian national ID at sign-up (owner brief
-- 2026-10-05, five-step coach sign-up).
--
-- Identity data: the column holds only the TokenCipher (AES-GCM) ciphertext,
-- base64 of iv || ciphertext || tag, never the 14 digits. It is read back in
-- one place, the admin's single-coach reveal. Nullable: coaches who signed up
-- before this keep no value; the sign-up API requires it from now on.
--
-- No uniqueness constraint: GCM uses a fresh IV per write, so equal numbers
-- encrypt differently, and whether one person may hold two coach accounts is
-- an owner decision not yet made.
--
-- Idempotent.

BEGIN;

ALTER TABLE coach_profiles ADD COLUMN IF NOT EXISTS national_id_encrypted VARCHAR(255);

COMMIT;
