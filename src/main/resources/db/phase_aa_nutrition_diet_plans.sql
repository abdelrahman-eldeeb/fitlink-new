-- =====================================================================
-- phase_aa_nutrition_diet_plans.sql
--
-- Diet plans: a coach who holds an APPROVED nutrition certification may
-- sell packages that include a diet plan, and the clients who buy one
-- may ask that coach for a plan for a given day. Every client, packaged
-- or not, may log their own food instead.
--
-- WHY NUTRITION RIDES ON coach_certifications RATHER THAN ITS OWN TABLE.
-- The certification pipeline already exists end to end — the coach
-- uploads a PDF, it lands PENDING, admin reviews it in the documents
-- queue, it becomes APPROVED or REJECTED with a reason. A nutrition
-- certificate is that same object reviewed by the same person against a
-- different qualification, so it gets a `kind` discriminator instead of
-- a parallel table with a parallel review screen to keep in sync. The
-- capability is then derived, never stored: a coach "can apply diet
-- plans" exactly when they have at least one kind='NUTRITION' cert at
-- status='APPROVED'. Nothing to backfill and nothing to unset when
-- admin later revokes the document.
--
-- ONE PLAN PER CLIENT PER DAY, WHOEVER WROTE IT. A day is the unit the
-- whole feature is keyed on: the client picks a date first, then that
-- date holds a single plan — the coach's or their own, never both. The
-- unique index on (client_profile_id, plan_date) is what enforces it,
-- so "already have a plan that day" is a database fact rather than a
-- service-layer race.
--
-- THE THREE BUCKETS ARE DERIVED FROM plan_date AND completed_at, not
-- stored. completed_at set => COMPLETED. Otherwise plan_date in the
-- past => UNUSED, plan_date today or later => UPCOMING. Storing a
-- status column would mean a nightly job to walk yesterday's plans into
-- UNUSED, and any window where that job had not run would show a stale
-- bucket; a derived read is always correct at the moment it is asked.
-- UNUSED is terminal — the row stays readable (the client can copy it
-- onto a future day) but its completed_at can never be set.
-- =====================================================================

BEGIN;

-- ── Nutrition certification ──────────────────────────────────────────

ALTER TABLE coach_certifications
    ADD COLUMN IF NOT EXISTS kind varchar(20) NOT NULL DEFAULT 'TRAINING';

ALTER TABLE coach_certifications DROP CONSTRAINT IF EXISTS chk_coach_certifications_kind;
ALTER TABLE coach_certifications
    ADD CONSTRAINT chk_coach_certifications_kind
    CHECK (kind IN ('TRAINING', 'NUTRITION'));

-- Every eligibility check is this exact three-column lookup, and it runs
-- on package creation, on every diet-plan write and on page load.
CREATE INDEX IF NOT EXISTS idx_coach_certifications_coach_kind_status
    ON coach_certifications (coach_profile_id, kind, status);

-- ── Packages that include a diet plan ────────────────────────────────

-- Set at package-creation time and never re-checked afterwards on the
-- client's side: a client who bought a diet-plan package keeps it for
-- the life of the package even if the coach's certificate is later
-- revoked. Revocation stops new sales, it does not void a purchase.
ALTER TABLE coach_packages
    ADD COLUMN IF NOT EXISTS includes_diet_plan boolean NOT NULL DEFAULT false;

-- ── Diet plans ───────────────────────────────────────────────────────

CREATE TABLE IF NOT EXISTS diet_plans (
    id                bigserial PRIMARY KEY,
    client_profile_id bigint NOT NULL REFERENCES client_profiles(id),
    -- Null on a client's own log; the author on a coach-written plan.
    coach_profile_id  bigint REFERENCES coach_profiles(id),
    -- Which purchase entitled the client to this coach plan. Kept for the
    -- audit trail — "why did this coach write for this client" — and null
    -- on own-logs, which need no entitlement at all.
    client_package_id bigint REFERENCES client_packages(id),
    plan_date         date NOT NULL,
    source            varchar(10) NOT NULL,
    title             varchar(150) NOT NULL,
    notes             varchar(2000),
    completed_at      timestamp,
    created_at        timestamp NOT NULL DEFAULT now(),
    updated_at        timestamp,

    CONSTRAINT chk_diet_plans_source CHECK (source IN ('COACH', 'CLIENT')),
    -- A COACH plan without an author would be unattributable; a CLIENT
    -- log with one would be a coach plan wearing the wrong label.
    CONSTRAINT chk_diet_plans_coach_shape CHECK (
        (source = 'COACH'  AND coach_profile_id IS NOT NULL)
     OR (source = 'CLIENT' AND coach_profile_id IS NULL)
    )
);

-- The whole one-plan-per-day rule, in one line.
CREATE UNIQUE INDEX IF NOT EXISTS uq_diet_plans_client_date
    ON diet_plans (client_profile_id, plan_date);

-- The coach's own screen reads their written plans newest-first.
CREATE INDEX IF NOT EXISTS idx_diet_plans_coach_date
    ON diet_plans (coach_profile_id, plan_date DESC)
    WHERE coach_profile_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS diet_food_items (
    id             bigserial PRIMARY KEY,
    diet_plan_id   bigint NOT NULL REFERENCES diet_plans(id) ON DELETE CASCADE,
    meal_type      varchar(12) NOT NULL,
    name           varchar(150) NOT NULL,
    -- "brand types" from the requirement: 'Juhayna' skim milk is not the
    -- same food as whole milk, and a client logging what they actually
    -- ate needs to say which. Optional — home-cooked food has no brand.
    brand          varchar(120),
    portion_amount numeric(8,2),
    portion_unit   varchar(10),
    calories       integer,
    protein_grams  numeric(6,2),
    carbs_grams    numeric(6,2),
    fat_grams      numeric(6,2),
    notes          varchar(500),
    order_index    integer NOT NULL DEFAULT 0,

    CONSTRAINT chk_diet_food_items_meal CHECK (
        meal_type IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK')),
    CONSTRAINT chk_diet_food_items_unit CHECK (
        portion_unit IS NULL
     OR portion_unit IN ('GRAM', 'ML', 'PIECE', 'SERVING', 'CUP', 'TBSP', 'TSP', 'OZ'))
);

CREATE INDEX IF NOT EXISTS idx_diet_food_items_plan
    ON diet_food_items (diet_plan_id, order_index);

-- ── Requests for a coach plan ────────────────────────────────────────

CREATE TABLE IF NOT EXISTS diet_plan_requests (
    id                bigserial PRIMARY KEY,
    client_profile_id bigint NOT NULL REFERENCES client_profiles(id),
    coach_profile_id  bigint NOT NULL REFERENCES coach_profiles(id),
    client_package_id bigint NOT NULL REFERENCES client_packages(id),
    plan_date         date NOT NULL,
    status            varchar(10) NOT NULL DEFAULT 'PENDING',
    note              varchar(500),
    decline_reason    varchar(300),
    created_at        timestamp NOT NULL DEFAULT now(),
    responded_at      timestamp,

    CONSTRAINT chk_diet_plan_requests_status CHECK (
        status IN ('PENDING', 'FULFILLED', 'DECLINED'))
);

-- One live request per day. DECLINED is excluded so a client turned down
-- for a day can ask again for it — the coach may have been unavailable
-- when they first asked, not unwilling forever.
CREATE UNIQUE INDEX IF NOT EXISTS uq_diet_plan_requests_client_date
    ON diet_plan_requests (client_profile_id, plan_date)
    WHERE status <> 'DECLINED';

-- The coach's inbox: everything still waiting on them, soonest day first.
CREATE INDEX IF NOT EXISTS idx_diet_plan_requests_coach_status
    ON diet_plan_requests (coach_profile_id, status, plan_date);

COMMIT;
