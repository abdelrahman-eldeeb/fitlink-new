-- =====================================================================
-- phase_ad_grocery_lists.sql
--
-- Grocery lists: the shopping half of the nutrition service. A client on
-- a package that includes a diet plan may ask their coach for the list
-- of what to buy; every client, packaged or not, may write their own.
-- Structurally this is phase_aa's diet plan again — one list per client
-- per day, a COACH/CLIENT source, the same three derived buckets, the
-- same request/decline handshake — because it is the same transaction
-- between the same two people about the same food.
--
-- WHY IT RIDES ON coach_packages.includes_diet_plan RATHER THAN A
-- SECOND includes_grocery_list FLAG. A grocery list is the shopping
-- half of a diet plan, not a separate thing to sell: a coach who
-- prescribes the food is prescribing what to buy. A second flag would
-- put a checkbox on the package form that no coach has a reason to
-- leave unticked, and would let a package exist that promises a diet
-- plan the client can't shop for. The NUTRITION certificate gates it
-- for the same reason it gates diet plans — telling someone what to eat
-- and telling them what to buy are the same advice.
--
-- WHY THE LIST IS KEYED ON A DAY. Same reason the diet plan is: the
-- client picks a date first and the date holds one list. A "shopping
-- week" would need a second unit of time nothing else in the app uses,
-- and a list for a range can't be UPCOMING or UNUSED without picking
-- one of its days to judge it by anyway. A client who shops weekly puts
-- one list on the day they shop.
--
-- WHY grocery_items CARRIES purchased AND diet_food_items DOESN'T. It
-- is the only column here with no diet-plan counterpart, and it is the
-- point of the feature: a list you can't tick off while walking round
-- the shop is a document, not a list. It is also the one thing a client
-- may change on a list their coach wrote — see the service layer, which
-- lets them tick items without letting them rewrite the list.
-- =====================================================================

BEGIN;

-- ── Grocery lists ────────────────────────────────────────────────────

CREATE TABLE IF NOT EXISTS grocery_lists (
    id                bigserial PRIMARY KEY,
    client_profile_id bigint NOT NULL REFERENCES client_profiles(id),
    -- Null on a client's own list; the author on a coach-written one.
    coach_profile_id  bigint REFERENCES coach_profiles(id),
    -- Which purchase entitled the client to this coach list. Audit only,
    -- and null on a client's own list, which needs no entitlement.
    client_package_id bigint REFERENCES client_packages(id),
    list_date         date NOT NULL,
    source            varchar(10) NOT NULL,
    title             varchar(150) NOT NULL,
    notes             varchar(2000),
    -- "Shopped." Set by the client, never by the coach — the coach knows
    -- what should be bought, only the client knows what was.
    completed_at      timestamp,
    created_at        timestamp NOT NULL DEFAULT now(),
    updated_at        timestamp,

    CONSTRAINT chk_grocery_lists_source CHECK (source IN ('COACH', 'CLIENT')),
    CONSTRAINT chk_grocery_lists_coach_shape CHECK (
        (source = 'COACH'  AND coach_profile_id IS NOT NULL)
     OR (source = 'CLIENT' AND coach_profile_id IS NULL)
    )
);

-- One list per client per day, whoever wrote it — the whole rule in one
-- line, exactly as uq_diet_plans_client_date does for plans. Note this
-- is a separate index on a separate table: a client's diet plan and
-- their grocery list for the same day don't compete for the day.
CREATE UNIQUE INDEX IF NOT EXISTS uq_grocery_lists_client_date
    ON grocery_lists (client_profile_id, list_date);

CREATE INDEX IF NOT EXISTS idx_grocery_lists_coach_date
    ON grocery_lists (coach_profile_id, list_date DESC)
    WHERE coach_profile_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS grocery_items (
    id               bigserial PRIMARY KEY,
    grocery_list_id  bigint NOT NULL REFERENCES grocery_lists(id) ON DELETE CASCADE,
    -- The aisle, roughly. Grouping the list by category is what makes it
    -- shoppable in one lap instead of four, so it is required rather than
    -- optional — OTHER is the escape hatch, not a NULL.
    category         varchar(16) NOT NULL,
    name             varchar(150) NOT NULL,
    -- Same reason diet_food_items carries one: 'Juhayna' skim milk and
    -- whole milk are different purchases.
    brand            varchar(120),
    quantity         numeric(8,2),
    -- Same closed set diet_food_items.portion_unit uses, so a coach can
    -- move a food from a plan onto a list without re-picking the unit.
    unit             varchar(10),
    notes            varchar(500),
    purchased        boolean NOT NULL DEFAULT false,
    order_index      integer NOT NULL DEFAULT 0,

    CONSTRAINT chk_grocery_items_category CHECK (
        category IN ('PRODUCE', 'DAIRY', 'PROTEIN', 'BAKERY', 'GRAINS',
                     'PANTRY', 'FROZEN', 'BEVERAGES', 'SUPPLEMENTS', 'OTHER')),
    CONSTRAINT chk_grocery_items_unit CHECK (
        unit IS NULL
     OR unit IN ('GRAM', 'ML', 'PIECE', 'SERVING', 'CUP', 'TBSP', 'TSP', 'OZ'))
);

CREATE INDEX IF NOT EXISTS idx_grocery_items_list
    ON grocery_items (grocery_list_id, order_index);

-- ── Requests for a coach list ────────────────────────────────────────

CREATE TABLE IF NOT EXISTS grocery_list_requests (
    id                bigserial PRIMARY KEY,
    client_profile_id bigint NOT NULL REFERENCES client_profiles(id),
    coach_profile_id  bigint NOT NULL REFERENCES coach_profiles(id),
    client_package_id bigint NOT NULL REFERENCES client_packages(id),
    list_date         date NOT NULL,
    status            varchar(10) NOT NULL DEFAULT 'PENDING',
    note              varchar(500),
    decline_reason    varchar(300),
    created_at        timestamp NOT NULL DEFAULT now(),
    responded_at      timestamp,

    CONSTRAINT chk_grocery_list_requests_status CHECK (
        status IN ('PENDING', 'FULFILLED', 'DECLINED'))
);

-- One live request per day; DECLINED excluded so a day turned down can
-- be asked for again. Same shape and same reasoning as
-- uq_diet_plan_requests_client_date.
CREATE UNIQUE INDEX IF NOT EXISTS uq_grocery_list_requests_client_date
    ON grocery_list_requests (client_profile_id, list_date)
    WHERE status <> 'DECLINED';

CREATE INDEX IF NOT EXISTS idx_grocery_list_requests_coach_status
    ON grocery_list_requests (coach_profile_id, status, list_date);

-- ── Coach templates ──────────────────────────────────────────────────
-- Separate table from grocery_items for the reason phase_ab spells out
-- for diet templates: grocery_items.grocery_list_id is NOT NULL and
-- cascades, which is right for a list and wrong for a template whose
-- purpose is to outlive any particular day.

CREATE TABLE IF NOT EXISTS grocery_templates (
    id               bigserial PRIMARY KEY,
    coach_profile_id bigint NOT NULL REFERENCES coach_profiles(id) ON DELETE CASCADE,
    name             varchar(150) NOT NULL,
    notes            varchar(2000),
    created_at       timestamp NOT NULL DEFAULT now()
);

CREATE INDEX IF NOT EXISTS idx_grocery_templates_coach
    ON grocery_templates (coach_profile_id, created_at DESC);

CREATE TABLE IF NOT EXISTS grocery_template_items (
    id                  bigserial PRIMARY KEY,
    grocery_template_id bigint NOT NULL REFERENCES grocery_templates(id) ON DELETE CASCADE,
    category            varchar(16) NOT NULL,
    name                varchar(150) NOT NULL,
    brand               varchar(120),
    quantity            numeric(8,2),
    unit                varchar(10),
    notes               varchar(500),
    -- No `purchased` here: a template has never been shopped. Copying it
    -- onto a real list is what gives its rows something to tick.
    order_index         integer NOT NULL DEFAULT 0,

    CONSTRAINT chk_grocery_template_items_category CHECK (
        category IN ('PRODUCE', 'DAIRY', 'PROTEIN', 'BAKERY', 'GRAINS',
                     'PANTRY', 'FROZEN', 'BEVERAGES', 'SUPPLEMENTS', 'OTHER')),
    CONSTRAINT chk_grocery_template_items_unit CHECK (
        unit IS NULL
     OR unit IN ('GRAM', 'ML', 'PIECE', 'SERVING', 'CUP', 'TBSP', 'TSP', 'OZ'))
);

CREATE INDEX IF NOT EXISTS idx_grocery_template_items_template
    ON grocery_template_items (grocery_template_id, order_index);

COMMIT;
