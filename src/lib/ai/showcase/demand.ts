/**
 * Demand forecast — fictional attendance and stated scenario multipliers.
 *
 * Scenario attendance = baseline check-ins per hour × the scenario's
 * multiplier for that hour, rounded. Staffing = one floor staff per 25
 * check-ins in the hour, at least one. Every multiplier is shown on screen;
 * none comes from a weather feed, an events feed or a trained model.
 */
import { tx, type Text } from './text.ts'

export type ScenarioId = 'normal' | 'rain' | 'holiday' | 'event' | 'high'
export type Weekday = 'Sat' | 'Sun' | 'Mon' | 'Tue' | 'Wed' | 'Thu' | 'Fri'

export const WEEK: Weekday[] = ['Sat', 'Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri']
/** Baseline check-ins per day (a typical week). */
export const BASELINE_WEEK: Record<Weekday, number> = { Sat: 410, Sun: 485, Mon: 470, Tue: 470, Wed: 455, Thu: 390, Fri: 260 }
/** Hours 6:00 to 22:00, check-ins starting in each hour on a typical Tuesday (sum 470). */
export const HOURS = Array.from({ length: 17 }, (_, i) => 6 + i)
const TUESDAY_CURVE = [20, 35, 30, 22, 18, 15, 16, 14, 12, 14, 22, 40, 58, 62, 48, 30, 14]
/** The same Tuesday over the last six weeks. */
export const HISTORY_TUESDAYS = [455, 470, 462, 481, 468, 470]

export interface Scenario {
  id: ScenarioId
  day: Weekday
  indicator: { kind: 'weather' | 'holiday' | 'event' | 'calendar' | 'none'; text: Text }
  /** Stated assumption, one line per rule. */
  rules: Text[]
  multiplier: (hour: number) => number
  confidence: 'Low' | 'Medium'
}

export const SCENARIOS: Scenario[] = [
  { id: 'normal', day: 'Tue', indicator: { kind: 'none', text: tx('No weather, holiday or event flags', 'لا مؤشرات طقس أو إجازة أو أحداث') },
    rules: [tx('Baseline: the average of the last six Tuesdays.', 'الأساس: متوسط آخر ستة أيام ثلاثاء.')], multiplier: () => 1, confidence: 'Medium' },
  { id: 'rain', day: 'Tue', indicator: { kind: 'weather', text: tx('Heavy rain forecast all day (sample)', 'أمطار غزيرة متوقعة طوال اليوم (عيّنة)') },
    rules: [tx('Before 10:00: −25% (fewer people leave home early).', 'قبل 10:00: −25% (عدد أقل يخرج مبكراً).'),
      tx('10:00 to 16:59: −10%.', 'من 10:00 إلى 16:59: −10%.'),
      tx('From 17:00: +10% (outdoor runners train indoors).', 'من 17:00: +10% (عدّاؤو الخارج يتمرنون في الداخل).')],
    multiplier: h => (h < 10 ? 0.75 : h < 17 ? 0.9 : 1.1), confidence: 'Low' },
  { id: 'holiday', day: 'Thu', indicator: { kind: 'holiday', text: tx('Public holiday (sample)', 'إجازة رسمية (عيّنة)') },
    rules: [tx('Before 10:00: −50%.', 'قبل 10:00: −50%.'), tx('10:00 to 16:59: +40% (people are free at midday).', 'من 10:00 إلى 16:59: +40% (الناس متفرغون ظهراً).'),
      tx('From 17:00: −40%.', 'من 17:00: −40%.')],
    multiplier: h => (h < 10 ? 0.5 : h < 17 ? 1.4 : 0.6), confidence: 'Low' },
  { id: 'event', day: 'Sat', indicator: { kind: 'event', text: tx('Football match at the stadium, 19:00 (sample)', 'مباراة كرة قدم في الاستاد، 19:00 (عيّنة)') },
    rules: [tx('17:00 to 20:59: −40% (match and traffic).', 'من 17:00 إلى 20:59: −40% (المباراة والزحام).'),
      tx('From 21:00: +20% (after the final whistle).', 'من 21:00: +20% (بعد صافرة النهاية).'), tx('Other hours unchanged.', 'باقي الساعات دون تغيير.')],
    multiplier: h => (h >= 17 && h < 21 ? 0.6 : h >= 21 ? 1.2 : 1), confidence: 'Low' },
  { id: 'high', day: 'Sun', indicator: { kind: 'calendar', text: tx('First Sunday after payday (sample)', 'أول أحد بعد صرف الرواتب (عيّنة)') },
    rules: [tx('All hours: +30% (renewals and new joiners).', 'كل الساعات: +30% (تجديدات ومشتركون جدد).')], multiplier: () => 1.3, confidence: 'Medium' },
]

export interface DemoClass { name: Text; hour: number; capacity: number; booked: number }

/** A typical day's classes, used for every scenario day. */
export const CLASSES: DemoClass[] = [
  { name: tx('Morning spin', 'سبين صباحي'), hour: 7, capacity: 20, booked: 14 },
  { name: tx('Lunch HIIT', 'HIIT الظهيرة'), hour: 13, capacity: 16, booked: 7 },
  { name: tx('Strength circuit', 'دائرة قوة'), hour: 18, capacity: 18, booked: 16 },
  { name: tx('Boxing', 'ملاكمة'), hour: 19, capacity: 14, booked: 13 },
  { name: tx('Late yoga', 'يوجا مسائية'), hour: 21, capacity: 15, booked: 6 },
]

export const STAFF_PER_CHECKINS = 25

export interface HourPoint { hour: number; baseline: number; scenario: number; staff: number }

export interface Forecast {
  scenario: Scenario
  hours: HourPoint[]
  baselineTotal: number
  scenarioTotal: number
  changePct: number
  peak: HourPoint
  bands: { band: 'morning' | 'midday' | 'evening'; baseline: number; scenario: number; staff: number }[]
  classes: (DemoClass & { projected: number; advice: ClassAdvice })[]
  week: { day: Weekday; baseline: number; scenario: number }[]
}

const staffFor = (checkins: number) => Math.max(1, Math.ceil(checkins / STAFF_PER_CHECKINS))

/** The day's baseline: the Tuesday curve scaled to that day's typical total. */
export function baselineCurve(day: Weekday): number[] {
  const scale = BASELINE_WEEK[day] / BASELINE_WEEK.Tue
  return TUESDAY_CURVE.map(v => Math.round(v * scale))
}

export type ClassAdvice = 'over' | 'full' | 'low' | 'ok'

function advice(projected: number, capacity: number): ClassAdvice {
  if (projected > capacity) return 'over'
  if (projected >= capacity * 0.9) return 'full'
  if (projected < capacity * 0.4) return 'low'
  return 'ok'
}

export function forecast(s: Scenario): Forecast {
  const base = baselineCurve(s.day)
  const hours = HOURS.map((hour, i) => {
    const scenario = Math.round(base[i] * s.multiplier(hour))
    return { hour, baseline: base[i], scenario, staff: staffFor(scenario) }
  })
  const baselineTotal = base.reduce((a, b) => a + b, 0)
  const scenarioTotal = hours.reduce((a, h) => a + h.scenario, 0)
  const band = (label: 'morning' | 'midday' | 'evening', from: number, to: number) => {
    const hs = hours.filter(h => h.hour >= from && h.hour < to)
    return { band: label, baseline: hs.reduce((a, h) => a + h.baseline, 0), scenario: hs.reduce((a, h) => a + h.scenario, 0),
      staff: Math.max(...hs.map(h => h.staff)) }
  }
  return {
    scenario: s, hours, baselineTotal, scenarioTotal,
    changePct: Math.round((scenarioTotal - baselineTotal) / baselineTotal * 100),
    peak: hours.reduce((a, b) => (b.scenario > a.scenario ? b : a)),
    bands: [band('morning', 6, 12), band('midday', 12, 17), band('evening', 17, 23)],
    classes: CLASSES.map(c => {
      const projected = Math.round(c.booked * s.multiplier(c.hour))
      return { ...c, projected, advice: advice(projected, c.capacity) }
    }),
    week: WEEK.map(day => ({ day, baseline: BASELINE_WEEK[day], scenario: day === s.day ? scenarioTotal : BASELINE_WEEK[day] })),
  }
}

export interface DemandSource {
  scenarios(): Scenario[]
  forecast(id: ScenarioId): Forecast
}

export const demoDemandSource: DemandSource = {
  scenarios: () => SCENARIOS,
  forecast: id => forecast(SCENARIOS.find(s => s.id === id) ?? SCENARIOS[0]),
}
