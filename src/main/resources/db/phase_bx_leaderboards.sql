-- phase_bx — Explore leaderboards (owner brief 2026-09-26, "LEADERBOARDS").
--
-- Top 10 coaches and top 10 gyms on the client's Explore page, ranked by a
-- performance score (LeaderboardScoring). The boards stay hidden until at least
-- 10 different coaches have each reached 10,000 EGP of credited earnings
-- (fitlink.leaderboard.*, owner decision 2026-09-26: "credited" is exactly what
-- the coach's Earnings screen counts). Revenue is only that switch — it is never
-- part of a score and never leaves the server.
--
-- leaderboard_state   at most one row (id = 1). Its presence means the boards
--   are switched on. The owner's rule is "once on, stay on": the row is
--   written the first time the condition holds and nothing deletes it, so a
--   later dip below 10 coaches does not hide the boards again.
--   activated_at   Africa/Cairo wall time of that first time — the audit trail.
--
-- Nothing else is stored: the rankings are computed from bookings, class
-- registrations, package visits, gym-entry scans and ratings, and held in
-- memory for a few minutes (LeaderboardService).
--
-- Idempotent.

BEGIN;

CREATE TABLE IF NOT EXISTS leaderboard_state (
    id            SMALLINT   PRIMARY KEY,
    activated_at  TIMESTAMP  NOT NULL,
    CONSTRAINT chk_leaderboard_state_singleton CHECK (id = 1)
);

COMMIT;
