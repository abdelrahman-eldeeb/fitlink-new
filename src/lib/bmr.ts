import type { ActivityLevel } from '../types'

export interface ActivityFactor {
  level: ActivityLevel
  label: string
  factor: number
  blurb: string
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
  { level: 'SEDENTARY',         label: 'Sedentary',         factor: 1.2,   blurb: 'Little or no exercise' },
  { level: 'LIGHTLY_ACTIVE',    label: 'Lightly Active',    factor: 1.375, blurb: 'Light exercise 1–3 days/week' },
  { level: 'MODERATELY_ACTIVE', label: 'Moderately Active', factor: 1.55,  blurb: 'Moderate exercise 3–5 days/week' },
  { level: 'VERY_ACTIVE',       label: 'Very Active',       factor: 1.725, blurb: 'Hard exercise 6–7 days/week' },
]

/** Null when the client never picked a level (or picked one we don't chart),
 *  which callers treat as "show every level" since there's no basis to choose. */
export function activityFactorFor(level: ActivityLevel | null | undefined): ActivityFactor | null {
  return ACTIVITY_FACTORS.find(a => a.level === level) ?? null
}

export const BMR_DESCRIPTION =
  'BMR (Basal Metabolic Rate) is the number of calories your body burns each day at complete ' +
  'rest, without any physical activity or exercise. These calories are used to support essential ' +
  'functions such as breathing, blood circulation, maintaining body temperature, and keeping ' +
  'your organs functioning. It serves as the foundation for estimating your daily calorie needs ' +
  'based on your activity level.'
