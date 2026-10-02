import {
  Activity, Apple, Baby, Bandage, Dumbbell, Flame, Flower2, Footprints, HeartPulse,
  MonitorSmartphone, Move, PersonStanding, Scale, Target, Trophy, Zap,
} from 'lucide-react'
import type { LucideIcon } from 'lucide-react'

/**
 * One icon language for training, shared by the fitness-goal grid and the
 * workout list. Goals are admin-managed specialties and workout plans are
 * named freely by coaches, so both are matched on words in the name (English
 * and Arabic) and fall back to a neutral mark rather than a wrong picture.
 */
const RULES: [RegExp, LucideIcon][] = [
  [/crossfit|كروس/i, Flame],
  [/padel|tennis|squash|بادل|تنس/i, Trophy],
  [/yoga|يوغا|يوجا/i, Flower2],
  [/pilates|بيلاتس/i, PersonStanding],
  [/natal|pregnan|حمل|ولادة/i, Baby],
  [/rehab|injur|recovery|تأهيل|إصاب/i, Bandage],
  [/mobility|flexib|stretch|مرونة|إطالة/i, Move],
  [/nutrition|diet|تغذية|غذائي/i, Apple],
  [/online|remote|أونلاين|عن بعد/i, MonitorSmartphone],
  [/weight loss|fat|lose|خسارة|تخسيس|إنقاص/i, Scale],
  [/run|cardio|endurance|جري|كارديو|تحمل/i, Footprints],
  [/strength|upper|lower|full body|push|pull|leg|chest|back|arm|قوة|علوي|سفلي|أرجل|صدر|ظهر/i, Dumbbell],
  [/condition|hiit|circuit|interval|لياقة|دائري/i, Zap],
  [/general|fitness|عام/i, Activity],
  [/heart|health|صحة|قلب/i, HeartPulse],
]

export function fitnessIcon(name: string | null | undefined, fallback: LucideIcon = Target): LucideIcon {
  if (!name) return fallback
  return RULES.find(([re]) => re.test(name))?.[1] ?? fallback
}

/** Workouts default to the dumbbell — almost every coach plan is lifting. */
export function workoutIcon(name: string | null | undefined): LucideIcon {
  return fitnessIcon(name, Dumbbell)
}
