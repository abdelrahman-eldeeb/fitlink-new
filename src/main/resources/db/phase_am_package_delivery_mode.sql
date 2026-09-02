-- phase_am — a package can now cover both formats
--
-- coach_packages.is_online could only say "one or the other". A client may hold
-- only one active package per coach, so somebody who wanted to train in the gym
-- some weeks and over video others could not: buying the second package is
-- refused, and that refusal is correct — it is what stops a client stacking two
-- claims on one coach.
--
-- The answer is a package that covers both, drawing on one pool of credits.
-- That needs three states where a boolean has two.
--
-- BOTH is only ever written for an independent coach; the rule is enforced in
-- CoachPackageServiceImpl rather than here, because it depends on the coach's
-- affiliation at the moment of sale and a CHECK cannot see another table.
--
-- Existing rows carry across exactly: is_online = true becomes ONLINE, false
-- becomes IN_PERSON. Nothing becomes BOTH — that only exists going forward.

BEGIN;

ALTER TABLE coach_packages
    ADD COLUMN delivery_mode varchar(12);

UPDATE coach_packages
   SET delivery_mode = CASE WHEN is_online THEN 'ONLINE' ELSE 'IN_PERSON' END;

ALTER TABLE coach_packages
    ALTER COLUMN delivery_mode SET NOT NULL,
    -- Matches the baseline. The application always writes the column
    -- explicitly; the default is here so the two schemas agree column for
    -- column, which is what makes "the baseline is the current schema"
    -- checkable rather than a claim.
    ALTER COLUMN delivery_mode SET DEFAULT 'IN_PERSON',
    ADD CONSTRAINT ck_coach_packages_delivery_mode
        CHECK (delivery_mode IN ('IN_PERSON', 'ONLINE', 'BOTH'));

-- Dropped rather than kept in step. Two columns saying overlapping things is
-- how they end up disagreeing, and there is no honest is_online value for BOTH.
ALTER TABLE coach_packages
    DROP COLUMN is_online;

COMMIT;
