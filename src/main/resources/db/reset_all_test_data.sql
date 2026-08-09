-- =====================================================================
-- reset_all_test_data.sql
--
-- Wipes every piece of test data from `deeebb` so the whole FitLink
-- flow can be re-tested from a blank slate, WITHOUT touching:
--
--   * the ADMIN user row(s) in `users`
--   * the four global catalogs the admin owns and the app reads at
--     startup / onboarding time:
--         specialties            (13 rows)
--         session_types          (12 rows)
--         session_count_options  ( 9 rows)
--         hero_slides            ( 4 rows - landing-page images)
--
-- Everything else - clients, coaches, gyms, bookings, payments,
-- packages, memberships, disputes, penalties, notifications, workout
-- data, and every gym-/coach-owned "catalog" (gym_areas, gym_positions,
-- membership_tiers, loyalty_perks, promo_codes, workout_templates,
-- exercises) - is removed and its identity sequence restarted at 1.
--
-- Run it as a whole: it is one transaction, so it either fully applies
-- or fully rolls back.
--
--   psql -h localhost -p 5434 -U postgres -d deeebb \
--        -f src/main/resources/db/reset_all_test_data.sql
--
-- Schema (tables, columns, constraints) is untouched - this is a data
-- reset only, so `spring.jpa.hibernate.ddl-auto=validate` still passes.
-- =====================================================================

BEGIN;

-- ---------------------------------------------------------------------
-- 1. Truncate all 55 data tables in one statement.
--
-- A single TRUNCATE resolves FK ordering itself, and RESTART IDENTITY
-- rewinds every owned sequence. CASCADE is present only as a safety net
-- for tables added after this file was written; none of the four kept
-- catalogs has an FK into anything below, so CASCADE cannot reach them.
-- ---------------------------------------------------------------------
TRUNCATE TABLE
    appeals,
    availability_slots,
    bookings,
    class_issue_reports,
    class_registrations,
    class_schedules,
    client_fitness_goals,
    client_memberships,
    client_packages,
    client_previous_trainers,
    client_profiles,
    client_training_gyms,
    coach_applications,
    coach_certifications,
    coach_inquiries,
    coach_packages,
    coach_portfolio_photos,
    coach_profiles,
    coach_ratings,
    coach_session_pricing,
    coach_specialties,
    coach_training_history,
    disputes,
    exercises,
    gym_area_links,
    gym_areas,
    gym_invitations,
    gym_positions,
    gym_ratings,
    gym_session_pricing,
    gyms,
    health_metric_annotations,
    health_metrics,
    health_notes,
    logged_exercises,
    loyalty_perk_redemptions,
    loyalty_perks,
    membership_tiers,
    notifications,
    package_cancellation_decisions,
    package_ratings,
    password_reset_tokens,
    payments,
    penalty_appeals,
    penalty_charges,
    promo_code_redemptions,
    promo_codes,
    reschedule_requests,
    session_notes,
    template_exercises,
    waitlist_entries,
    working_hours,
    workout_logs,
    workout_plans,
    workout_templates
RESTART IDENTITY CASCADE;

-- ---------------------------------------------------------------------
-- 2. Drop every non-admin account.
--
-- `users` is deleted rather than truncated so the admin row survives.
-- Every table that referenced users was emptied above, so nothing here
-- can trip an FK.
-- ---------------------------------------------------------------------
DELETE FROM users WHERE role <> 'ADMIN';

-- Keep the id sequence just past the surviving admin(s) so the next
-- signup does not collide with them.
SELECT setval(
    pg_get_serial_sequence('users', 'id'),
    COALESCE((SELECT MAX(id) FROM users), 0) + 1,
    false
);

-- ---------------------------------------------------------------------
-- 3. Verification - should print one admin, empty everything else,
--    and the four catalogs intact.
-- ---------------------------------------------------------------------
SELECT 'users (admin only)'    AS table_name, COUNT(*) AS row_count FROM users
UNION ALL SELECT 'specialties',              COUNT(*) FROM specialties
UNION ALL SELECT 'session_types',            COUNT(*) FROM session_types
UNION ALL SELECT 'session_count_options',    COUNT(*) FROM session_count_options
UNION ALL SELECT 'hero_slides',              COUNT(*) FROM hero_slides
UNION ALL SELECT 'client_profiles',          COUNT(*) FROM client_profiles
UNION ALL SELECT 'coach_profiles',           COUNT(*) FROM coach_profiles
UNION ALL SELECT 'gyms',                     COUNT(*) FROM gyms
UNION ALL SELECT 'bookings',                 COUNT(*) FROM bookings
UNION ALL SELECT 'payments',                 COUNT(*) FROM payments;

COMMIT;
