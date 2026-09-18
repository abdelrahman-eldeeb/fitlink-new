-- phase_au — new clients start closed to coach inquiries
--
-- Owner decision, 2026-09-18 (PRODUCTION_READINESS_REPORT.md, round-1
-- question 1). Being open to coach inquiries is what lets any approved coach
-- read a client's profile, health notes and progress before they have ever
-- worked together (OwnershipGuard.mayBrowseProspect). That should be the
-- client's choice, not what they get by signing up — so a new client starts
-- closed and can open up from Edit Profile.
--
-- The entity already defaults to closed (ClientProfile.blockCoachInquiries),
-- which is what sign-up goes through. This makes the column agree, for any row
-- written outside the entity.
--
-- Schema only. EXISTING CLIENTS KEEP THEIR CURRENT VALUE: no row is updated,
-- deliberately (owner). The baseline carries the new default as well.
-- Re-runnable: setting the same default twice changes nothing.

BEGIN;

ALTER TABLE client_profiles
    ALTER COLUMN block_coach_inquiries SET DEFAULT true;

COMMIT;
