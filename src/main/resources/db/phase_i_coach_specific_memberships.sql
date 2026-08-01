-- Phase I — Coach-specific membership tiers (US-15c)
--
-- A gym can now bind a membership tier to one of its coaches. NULL keeps the
-- existing behaviour: the tier covers any coach at that gym. When set, booking
-- rejects any slot with a different coach, so who trains you is fixed for the
-- life of the membership.
--
-- Nullable with no backfill: every existing tier stays a general one.

ALTER TABLE membership_tiers
    ADD COLUMN coach_profile_id BIGINT REFERENCES coach_profiles(id);
