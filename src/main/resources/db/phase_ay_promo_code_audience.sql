-- phase_ay — a promo code for a list of clients
--
-- Owner decision 2026-09-18: the admin picks who a code is for —
--
--   PLATFORM     any client, any purchase (unchanged, the default)
--   CLIENT_LIST  only the clients listed in promo_code_clients   (new)
--   COACH        any client, paying that coach                   (unchanged column)
--   GYM          any client, paying that gym                     (unchanged column)
--   CLIENT       one client's personal referral welcome code     (unchanged,
--                minted by the referral flow, never by the admin)
--
-- CLIENT_LIST is a scope of its own rather than CLIENT with a list: a CLIENT
-- code is the owner's to show in "My codes", keyed on owner_client_profile_id;
-- an admin's list code belongs to nobody in particular.
--
-- No column changes: "no limit per client" is max_per_client IS NULL, which
-- ck_promo_codes_max_per_client already allows.

BEGIN;

CREATE TABLE promo_code_clients (
    promo_code_id     bigint NOT NULL REFERENCES promo_codes(id) ON DELETE CASCADE,
    client_profile_id bigint NOT NULL REFERENCES client_profiles(id) ON DELETE CASCADE,
    PRIMARY KEY (promo_code_id, client_profile_id)
);

-- The PK leads with the code; this serves the FK from the client side.
CREATE INDEX idx_promo_code_clients_client ON promo_code_clients (client_profile_id);

ALTER TABLE promo_codes DROP CONSTRAINT promo_codes_scope_check;
ALTER TABLE promo_codes ADD CONSTRAINT promo_codes_scope_check
    CHECK (scope::text = ANY (ARRAY['PLATFORM', 'COACH', 'GYM', 'CLIENT', 'CLIENT_LIST']));

ALTER TABLE promo_codes DROP CONSTRAINT chk_promo_codes_scope_fields;
ALTER TABLE promo_codes ADD CONSTRAINT chk_promo_codes_scope_fields CHECK (
       (scope::text IN ('PLATFORM', 'CLIENT_LIST')
            AND coach_profile_id IS NULL AND gym_id IS NULL AND owner_client_profile_id IS NULL)
    OR (scope::text = 'COACH'
            AND coach_profile_id IS NOT NULL AND gym_id IS NULL AND owner_client_profile_id IS NULL)
    OR (scope::text = 'GYM'
            AND gym_id IS NOT NULL AND coach_profile_id IS NULL AND owner_client_profile_id IS NULL)
    OR (scope::text = 'CLIENT'
            AND owner_client_profile_id IS NOT NULL AND coach_profile_id IS NULL AND gym_id IS NULL));

COMMIT;
