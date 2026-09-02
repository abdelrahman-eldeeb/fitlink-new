-- phase_aq — an index on every foreign key that did not have one
--
-- Found by the second audit sweep, 2026-09-02 (HANDOFF §0.2b B). Postgres
-- indexes a primary key automatically and a foreign key never, and nobody had
-- added them by hand: 82 of this schema's 159 single-column foreign keys had
-- no index at all.
--
-- This is not a delete-time concern. A foreign key column is what a "list
-- mine" screen filters on, and 93 queries in src/main/java filter on one of
-- the columns below — coach_ratings.coach_profile_id is how a coach's ratings
-- are listed on their public profile, client_packages.client_profile_id is My
-- Packages, client_memberships.client_profile_id is My Memberships. Each was a
-- sequential scan of the whole table.
--
-- It compounds with the N+1 fixed in the same commit: an unindexed foreign key
-- made each of that N+1's per-row queries a sequential scan. Either alone is
-- survivable; together they are why the first busy week would have been the
-- one that hurt.
--
-- HOW THIS LIST WAS BUILT — generated, not typed, because 82 hand-written
-- index names would be wrong somewhere. Run against fitlink_it (a clean
-- schema, no development drift):
--
--   SELECT 'CREATE INDEX idx_' || c.conrelid::regclass || '_' || a.attname ||
--          ' ON ' || c.conrelid::regclass || ' (' || a.attname || ');'
--   FROM pg_constraint c
--   JOIN pg_attribute a ON a.attrelid = c.conrelid AND a.attnum = c.conkey[1]
--   WHERE c.contype = 'f' AND array_length(c.conkey, 1) = 1
--   AND NOT EXISTS (SELECT 1 FROM pg_index i
--                   WHERE i.indrelid = c.conrelid AND i.indkey[0] = c.conkey[1])
--   ORDER BY 1;
--
-- Re-running that counting query after this file expects 0. Foreign keys that
-- already had an index — under any name, including the ones a UNIQUE
-- constraint creates for free — are excluded by the NOT EXISTS, which is why
-- this is 82 statements and not 159. No generated name collides with an
-- existing index; checked before the file was written.
--
-- Plain CREATE INDEX rather than CREATE INDEX CONCURRENTLY: nothing is
-- deployed yet and every table here is small, so the brief lock costs nothing
-- and the statements stay runnable inside one transaction. Against a database
-- with real traffic, convert them — CONCURRENTLY cannot run in a transaction
-- block, so that version is 82 separate statements with no BEGIN.
--
-- Table count is unchanged at 80; indexes are not tables, so the CI schema
-- assertion is unaffected.

BEGIN;

CREATE INDEX idx_appeals_user_id ON appeals (user_id);
CREATE INDEX idx_bookings_client_membership_id ON bookings (client_membership_id);
CREATE INDEX idx_bookings_client_package_id ON bookings (client_package_id);
CREATE INDEX idx_bookings_session_type_id ON bookings (session_type_id);
CREATE INDEX idx_class_issue_reports_class_schedule_id ON class_issue_reports (class_schedule_id);
CREATE INDEX idx_class_issue_reports_gym_id ON class_issue_reports (gym_id);
CREATE INDEX idx_class_schedules_session_type_id ON class_schedules (session_type_id);
CREATE INDEX idx_client_fitness_goals_specialty_id ON client_fitness_goals (specialty_id);
CREATE INDEX idx_client_memberships_client_profile_id ON client_memberships (client_profile_id);
CREATE INDEX idx_client_memberships_gym_id ON client_memberships (gym_id);
CREATE INDEX idx_client_memberships_membership_tier_id ON client_memberships (membership_tier_id);
CREATE INDEX idx_client_packages_client_profile_id ON client_packages (client_profile_id);
CREATE INDEX idx_client_packages_coach_package_id ON client_packages (coach_package_id);
CREATE INDEX idx_client_packages_coach_profile_id ON client_packages (coach_profile_id);
CREATE INDEX idx_client_previous_trainers_client_profile_id ON client_previous_trainers (client_profile_id);
CREATE INDEX idx_client_previous_trainers_coach_profile_id ON client_previous_trainers (coach_profile_id);
CREATE INDEX idx_client_training_gyms_client_profile_id ON client_training_gyms (client_profile_id);
CREATE INDEX idx_client_training_gyms_gym_id ON client_training_gyms (gym_id);
CREATE INDEX idx_coach_inquiries_client_profile_id ON coach_inquiries (client_profile_id);
CREATE INDEX idx_coach_inquiries_coach_profile_id ON coach_inquiries (coach_profile_id);
CREATE INDEX idx_coach_packages_coach_profile_id ON coach_packages (coach_profile_id);
CREATE INDEX idx_coach_portfolio_photos_coach_profile_id ON coach_portfolio_photos (coach_profile_id);
CREATE INDEX idx_coach_ratings_client_profile_id ON coach_ratings (client_profile_id);
CREATE INDEX idx_coach_ratings_coach_profile_id ON coach_ratings (coach_profile_id);
CREATE INDEX idx_coach_session_pricing_session_type_id ON coach_session_pricing (session_type_id);
CREATE INDEX idx_coach_specialties_specialty_id ON coach_specialties (specialty_id);
CREATE INDEX idx_coach_training_history_gym_id ON coach_training_history (gym_id);
CREATE INDEX idx_diet_plan_requests_client_package_id ON diet_plan_requests (client_package_id);
CREATE INDEX idx_diet_plans_client_package_id ON diet_plans (client_package_id);
CREATE INDEX idx_disputes_class_registration_id ON disputes (class_registration_id);
CREATE INDEX idx_disputes_raised_by_user_id ON disputes (raised_by_user_id);
CREATE INDEX idx_grocery_list_requests_client_package_id ON grocery_list_requests (client_package_id);
CREATE INDEX idx_grocery_lists_client_package_id ON grocery_lists (client_package_id);
CREATE INDEX idx_gym_area_links_to_area_id ON gym_area_links (to_area_id);
CREATE INDEX idx_gym_areas_gym_id ON gym_areas (gym_id);
CREATE INDEX idx_gym_invitations_coach_profile_id ON gym_invitations (coach_profile_id);
CREATE INDEX idx_gym_invitations_position_id ON gym_invitations (position_id);
CREATE INDEX idx_gym_positions_specialty_id ON gym_positions (specialty_id);
CREATE INDEX idx_gym_ratings_client_profile_id ON gym_ratings (client_profile_id);
CREATE INDEX idx_gym_ratings_gym_id ON gym_ratings (gym_id);
CREATE INDEX idx_gym_session_pricing_session_type_id ON gym_session_pricing (session_type_id);
CREATE INDEX idx_health_metric_annotations_coach_profile_id ON health_metric_annotations (coach_profile_id);
CREATE INDEX idx_health_metric_annotations_health_metric_id ON health_metric_annotations (health_metric_id);
CREATE INDEX idx_logged_exercises_workout_log_id ON logged_exercises (workout_log_id);
CREATE INDEX idx_loyalty_perk_redemptions_client_profile_id ON loyalty_perk_redemptions (client_profile_id);
CREATE INDEX idx_loyalty_perk_redemptions_loyalty_perk_id ON loyalty_perk_redemptions (loyalty_perk_id);
CREATE INDEX idx_loyalty_perks_coach_profile_id ON loyalty_perks (coach_profile_id);
CREATE INDEX idx_loyalty_perks_gym_id ON loyalty_perks (gym_id);
CREATE INDEX idx_membership_tiers_coach_profile_id ON membership_tiers (coach_profile_id);
CREATE INDEX idx_membership_tiers_gym_id ON membership_tiers (gym_id);
CREATE INDEX idx_oauth_states_user_id ON oauth_states (user_id);
CREATE INDEX idx_package_cancellation_decisions_client_package_id ON package_cancellation_decisions (client_package_id);
CREATE INDEX idx_package_cancellation_decisions_coach_profile_id ON package_cancellation_decisions (coach_profile_id);
CREATE INDEX idx_package_ratings_client_profile_id ON package_ratings (client_profile_id);
CREATE INDEX idx_package_ratings_coach_profile_id ON package_ratings (coach_profile_id);
CREATE INDEX idx_payments_coach_profile_id ON payments (coach_profile_id);
CREATE INDEX idx_payments_gym_id ON payments (gym_id);
CREATE INDEX idx_penalty_appeals_penalty_charge_id ON penalty_appeals (penalty_charge_id);
CREATE INDEX idx_penalty_appeals_submitted_by_user_id ON penalty_appeals (submitted_by_user_id);
CREATE INDEX idx_penalty_charges_booking_id ON penalty_charges (booking_id);
CREATE INDEX idx_penalty_charges_class_registration_id ON penalty_charges (class_registration_id);
CREATE INDEX idx_penalty_charges_class_schedule_id ON penalty_charges (class_schedule_id);
CREATE INDEX idx_penalty_charges_client_profile_id ON penalty_charges (client_profile_id);
CREATE INDEX idx_penalty_charges_coach_profile_id ON penalty_charges (coach_profile_id);
CREATE INDEX idx_penalty_charges_gym_id ON penalty_charges (gym_id);
CREATE INDEX idx_promo_code_redemptions_client_profile_id ON promo_code_redemptions (client_profile_id);
CREATE INDEX idx_promo_codes_coach_profile_id ON promo_codes (coach_profile_id);
CREATE INDEX idx_promo_codes_gym_id ON promo_codes (gym_id);
CREATE INDEX idx_promo_codes_owner_client_profile_id ON promo_codes (owner_client_profile_id);
CREATE INDEX idx_qr_credentials_authorized_scanner_user_id ON qr_credentials (authorized_scanner_user_id);
CREATE INDEX idx_qr_credentials_rotated_from_id ON qr_credentials (rotated_from_id);
CREATE INDEX idx_qr_credentials_used_by_user_id ON qr_credentials (used_by_user_id);
CREATE INDEX idx_qr_scan_events_scanner_user_id ON qr_scan_events (scanner_user_id);
CREATE INDEX idx_reschedule_requests_booking_id ON reschedule_requests (booking_id);
CREATE INDEX idx_reschedule_requests_proposed_slot_id ON reschedule_requests (proposed_slot_id);
CREATE INDEX idx_session_notes_client_profile_id ON session_notes (client_profile_id);
CREATE INDEX idx_session_notes_coach_profile_id ON session_notes (coach_profile_id);
CREATE INDEX idx_waitlist_entries_availability_slot_id ON waitlist_entries (availability_slot_id);
CREATE INDEX idx_waitlist_entries_class_schedule_id ON waitlist_entries (class_schedule_id);
CREATE INDEX idx_waitlist_entries_client_profile_id ON waitlist_entries (client_profile_id);
CREATE INDEX idx_workout_logs_client_profile_id ON workout_logs (client_profile_id);
CREATE INDEX idx_workout_plans_client_profile_id ON workout_plans (client_profile_id);

COMMIT;
