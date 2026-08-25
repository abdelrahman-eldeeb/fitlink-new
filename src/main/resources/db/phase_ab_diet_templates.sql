-- =====================================================================
-- phase_ab_diet_templates.sql
--
-- Reusable diet blueprints owned by a coach, the nutrition counterpart to
-- workout_templates: a day's food with no client and no date attached,
-- copied into a real diet_plan when the coach writes for someone.
--
-- WHY THE ITEMS ARE A SEPARATE TABLE FROM diet_food_items RATHER THAN A
-- NULLABLE diet_plan_id ON THAT ONE. They carry the same columns, so
-- sharing the table is tempting. But diet_food_items.diet_plan_id is NOT
-- NULL and ON DELETE CASCADE — the food dies with the day it belongs to,
-- which is exactly right for a plan and exactly wrong for a template,
-- whose whole purpose is to outlive any particular day. Making that
-- column nullable to hold both would drop the guarantee that every food
-- row belongs to something, and every query on either side would then
-- need a "…AND the other id IS NULL" clause it doesn't need today.
-- Same call workout_templates/template_exercises already made.
-- =====================================================================

BEGIN;

CREATE TABLE IF NOT EXISTS diet_templates (
    id               bigserial PRIMARY KEY,
    coach_profile_id bigint NOT NULL REFERENCES coach_profiles(id) ON DELETE CASCADE,
    name             varchar(150) NOT NULL,
    notes            varchar(2000),
    created_at       timestamp NOT NULL DEFAULT now()
);

-- The only read there is: this coach's library, newest first.
CREATE INDEX IF NOT EXISTS idx_diet_templates_coach
    ON diet_templates (coach_profile_id, created_at DESC);

CREATE TABLE IF NOT EXISTS diet_template_items (
    id               bigserial PRIMARY KEY,
    diet_template_id bigint NOT NULL REFERENCES diet_templates(id) ON DELETE CASCADE,
    meal_type        varchar(12) NOT NULL,
    name             varchar(150) NOT NULL,
    brand            varchar(120),
    portion_amount   numeric(8,2),
    portion_unit     varchar(10),
    calories         integer,
    protein_grams    numeric(6,2),
    carbs_grams      numeric(6,2),
    fat_grams        numeric(6,2),
    notes            varchar(500),
    order_index      integer NOT NULL DEFAULT 0,

    -- Same two closed sets diet_food_items constrains, so a template can
    -- never hold a value a real day would reject on save.
    CONSTRAINT chk_diet_template_items_meal CHECK (
        meal_type IN ('BREAKFAST', 'LUNCH', 'DINNER', 'SNACK')),
    CONSTRAINT chk_diet_template_items_unit CHECK (
        portion_unit IS NULL
     OR portion_unit IN ('GRAM', 'ML', 'PIECE', 'SERVING', 'CUP', 'TBSP', 'TSP', 'OZ'))
);

CREATE INDEX IF NOT EXISTS idx_diet_template_items_template
    ON diet_template_items (diet_template_id, order_index);

COMMIT;
