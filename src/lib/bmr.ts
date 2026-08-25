import type { ActivityLevel } from '../types'

export interface ActivityFactor {
  level: ActivityLevel
  labelKey: string
  factor: number
  blurbKey: string
}

/** Standard TDEE multipliers. BMR is the resting rate, so daily calorie needs
 *  scale it by how much the client actually moves.
 *
 *  Shared by the client's own Health page and the coach's view of it, so the
 *  two can't show different numbers for the same person. Also drives the
 *  activity picker, keeping labels and multipliers in one place.
 *
 *  Note: the backend ActivityLevel enum also has EXTRA_ACTIVE, which is absent
 *  here deliberately — no data uses it, and lookups fall back to showing every
 *  level rather than erroring. */
export const ACTIVITY_FACTORS: ActivityFactor[] = [
  /* labelKey/blurbKey, not literals — the factor is a number and stays put,
     but the two strings are rendered through t() at the call site. */
  { level: 'SEDENTARY',         labelKey: 'activity.SEDENTARY.label',         factor: 1.2,   blurbKey: 'activity.SEDENTARY.blurb' },
  { level: 'LIGHTLY_ACTIVE',    labelKey: 'activity.LIGHTLY_ACTIVE.label',    factor: 1.375, blurbKey: 'activity.LIGHTLY_ACTIVE.blurb' },
  { level: 'MODERATELY_ACTIVE', labelKey: 'activity.MODERATELY_ACTIVE.label', factor: 1.55,  blurbKey: 'activity.MODERATELY_ACTIVE.blurb' },
  { level: 'VERY_ACTIVE',       labelKey: 'activity.VERY_ACTIVE.label',       factor: 1.725, blurbKey: 'activity.VERY_ACTIVE.blurb' },
]

/** Null when the client never picked a level (or picked one we don't chart),
 *  which callers treat as "show every level" since there's no basis to choose. */
export function activityFactorFor(level: ActivityLevel | null | undefined): ActivityFactor | null {
  return ACTIVITY_FACTORS.find(a => a.level === level) ?? null
}

/** Translation key for the explainer paragraph under the BMR figure. */
export const BMR_DESCRIPTION_KEY = 'bmr.description'
