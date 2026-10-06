import type { TFunction } from 'i18next'

/**
 * Specialties are rows an admin manages, stored by English name. The twelve
 * seeded ones have translations under `specialty.*`; any other (one an admin
 * added later) shows its stored name, which is better than a raw key.
 */
const KEYS: Record<string, string> = {
  'General Fitness': 'generalFitness',
  'Strength & Conditioning': 'strengthConditioning',
  'Weight Loss': 'weightLoss',
  'Yoga': 'yoga',
  'Pilates': 'pilates',
  'Nutrition Coaching': 'nutritionCoaching',
  'Mobility & Flexibility': 'mobilityFlexibility',
  'Pre/Postnatal Training': 'prePostnatal',
  'Online Coaching': 'onlineCoaching',
  'Rehabilitation Training': 'rehabilitation',
  'CrossFit': 'crossfit',
  'Padel Conditioning': 'padelConditioning',
}

export function specialtyLabel(name: string, t: TFunction): string {
  const key = KEYS[name]
  return key ? t(`specialty.${key}`, { defaultValue: name }) : name
}
