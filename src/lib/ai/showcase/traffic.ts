/**
 * Floor analytics — a fictional floor plan and occupancy table.
 *
 * Occupancy = the zone's typical share of capacity for the part of day ×
 * the day-of-week factor × the period factor, capped at 100%. No camera,
 * footage or person is involved: a validated counting system would supply
 * the same numbers later, as counts per zone and time, never identities.
 */
import { tx, type Text } from './text.ts'

export type Period = 'morning' | 'afternoon' | 'evening'
export type Day = 'Sat' | 'Sun' | 'Mon' | 'Tue' | 'Wed' | 'Thu' | 'Fri'
export type Range = 'this-week' | 'last-4-weeks'
export type EquipmentCategory = 'racks' | 'cardio' | 'pin-stack' | 'cables' | 'open-floor'

export const PERIODS: { id: Period }[] = [{ id: 'morning' }, { id: 'afternoon' }, { id: 'evening' }]
export const DAYS: Day[] = ['Sat', 'Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri']
export const CATEGORIES: EquipmentCategory[] = ['racks', 'cardio', 'pin-stack', 'cables', 'open-floor']

export interface ZoneEquipment { id: string; name: Text; category: EquipmentCategory; weight: number }

export interface Zone {
  id: string
  name: Text
  /** Fits inside the zone on the floor plan. */
  short: Text
  rect: { x: number; y: number; w: number; h: number }
  capacity: number
  typical: Record<Period, number>
  equipment: ZoneEquipment[]
}

export const ZONES: Zone[] = [
  { id: 'free', name: tx('Free weights', 'الأوزان الحرة'), short: tx('Free weights', 'أوزان حرة'), rect: { x: 8, y: 8, w: 154, h: 104 }, capacity: 24,
    typical: { morning: 0.45, afternoon: 0.35, evening: 0.9 },
    equipment: [
      { id: 'rack', name: tx('Squat racks (4)', 'حوامل سكوات (4)'), category: 'racks', weight: 1.08 },
      { id: 'bench', name: tx('Adjustable benches (6)', 'بنشات قابلة للتعديل (6)'), category: 'racks', weight: 1.0 },
      { id: 'smith', name: tx('Smith machine', 'جهاز السميث'), category: 'pin-stack', weight: 0.7 },
      { id: 'db', name: tx('Dumbbell area', 'منطقة الدمبلز'), category: 'open-floor', weight: 0.95 }] },
  { id: 'cardio', name: tx('Cardio', 'الكارديو'), short: tx('Cardio', 'كارديو'), rect: { x: 170, y: 8, w: 182, h: 72 }, capacity: 30,
    typical: { morning: 0.72, afternoon: 0.4, evening: 0.78 },
    equipment: [
      { id: 'tread', name: tx('Treadmills (8)', 'أجهزة سير (8)'), category: 'cardio', weight: 1.1 },
      { id: 'bike', name: tx('Bikes (6)', 'دراجات (6)'), category: 'cardio', weight: 0.75 },
      { id: 'stair', name: tx('Stair climbers (2)', 'أجهزة درج (2)'), category: 'cardio', weight: 1.0 }] },
  { id: 'cable', name: tx('Cable machines', 'أجهزة الكابل'), short: tx('Cables', 'كابلات'), rect: { x: 170, y: 88, w: 84, h: 72 }, capacity: 10,
    typical: { morning: 0.35, afternoon: 0.3, evening: 0.82 },
    equipment: [
      { id: 'cross', name: tx('Cable crossovers (2)', 'كابل كروس أوفر (2)'), category: 'cables', weight: 1.05 },
      { id: 'lat', name: tx('Lat pulldown', 'سحب أمامي'), category: 'cables', weight: 0.95 }] },
  { id: 'machines', name: tx('Resistance machines', 'أجهزة المقاومة'), short: tx('Machines', 'أجهزة'), rect: { x: 262, y: 88, w: 90, h: 144 }, capacity: 16,
    typical: { morning: 0.42, afternoon: 0.35, evening: 0.7 },
    equipment: [
      { id: 'press', name: tx('Leg press', 'ضغط الأرجل'), category: 'pin-stack', weight: 1.15 },
      { id: 'ext', name: tx('Leg extension / curl', 'مد وثني الرجلين'), category: 'pin-stack', weight: 0.9 },
      { id: 'chest', name: tx('Chest press', 'ضغط الصدر'), category: 'pin-stack', weight: 0.85 }] },
  { id: 'functional', name: tx('Functional training', 'التدريب الوظيفي'), short: tx('Functional', 'وظيفي'), rect: { x: 8, y: 120, w: 154, h: 112 }, capacity: 18,
    typical: { morning: 0.25, afternoon: 0.2, evening: 0.42 },
    equipment: [
      { id: 'turf', name: tx('Turf lane', 'مسار عشب صناعي'), category: 'open-floor', weight: 0.9 },
      { id: 'rower', name: tx('Rowers (4)', 'أجهزة تجديف (4)'), category: 'cardio', weight: 0.8 },
      { id: 'kb', name: tx('Kettlebells and sleds', 'كيتل بل وزلاجات'), category: 'open-floor', weight: 1.0 }] },
  { id: 'mobility', name: tx('Stretching and mobility', 'الإطالة والمرونة'), short: tx('Mobility', 'مرونة'), rect: { x: 170, y: 168, w: 84, h: 64 }, capacity: 8,
    typical: { morning: 0.22, afternoon: 0.15, evening: 0.3 },
    equipment: [{ id: 'mats', name: tx('Mats and rollers', 'سجاد وأسطوانات'), category: 'open-floor', weight: 1.0 }] },
]

export const DAY_FACTOR: Record<Day, number> = { Sat: 0.85, Sun: 1.05, Mon: 1.05, Tue: 1, Wed: 0.98, Thu: 0.85, Fri: 0.55 }
export const RANGE_FACTOR: Record<Range, number> = { 'this-week': 1, 'last-4-weeks': 0.95 }

const cap = (x: number) => Math.min(1, x)
const r2 = (x: number) => Math.round(x * 100) / 100

export function occupancy(z: Zone, period: Period, day: Day, range: Range): number {
  return r2(cap(z.typical[period] * DAY_FACTOR[day] * RANGE_FACTOR[range]))
}

export interface ZoneReading {
  zone: Zone
  occupancy: number
  people: number
  /** Occupancy ÷ the floor average for the same selection. */
  relativeDemand: number
  equipment: (ZoneEquipment & { utilization: number })[]
  byDay: number[]
  byPeriod: number[]
}

/** A layout idea; the screen words it. */
export type Recommendation =
  | { id: 'move-benches' } | { id: 'third-cable' } | { id: 'rowers-overflow' }
  | { id: 'small-groups'; zones: Text[] } | { id: 'balanced' }

export interface FloorReading {
  zones: ZoneReading[]
  average: number
  hot: { zone: Text; item: Text; utilization: number }[]
  underused: ZoneReading[]
  constrained: ZoneReading[]
  recommendations: Recommendation[]
}

export function readFloor(period: Period, day: Day, range: Range, category: EquipmentCategory | 'all', zones: Zone[] = ZONES): FloorReading {
  const base = zones.map(z => ({ z, occ: occupancy(z, period, day, range) }))
  const average = r2(base.reduce((s, x) => s + x.occ, 0) / base.length)
  const readings: ZoneReading[] = base.map(({ z, occ }) => ({
    zone: z,
    occupancy: occ,
    people: Math.round(occ * z.capacity),
    relativeDemand: r2(occ / average),
    equipment: z.equipment
      .filter(e => category === 'all' || e.category === category)
      .map(e => ({ ...e, utilization: r2(Math.min(0.98, occ * e.weight)) })),
    byDay: DAYS.map(d => occupancy(z, period, d, range)),
    byPeriod: PERIODS.map(p => occupancy(z, p.id, day, range)),
  }))
  const hot = readings.flatMap(r => r.equipment.filter(e => e.utilization >= 0.85)
    .map(e => ({ zone: r.zone.name, item: e.name, utilization: e.utilization })))
    .sort((a, b) => b.utilization - a.utilization)
  const underused = readings.filter(r => r.occupancy < 0.3)
  const constrained = readings.filter(r => r.occupancy >= 0.85)
  const recommendations: Recommendation[] = []
  const get = (id: string) => readings.find(r => r.zone.id === id)!
  if (get('free').occupancy >= 0.85 && get('functional').occupancy < 0.5) recommendations.push({ id: 'move-benches' })
  if (get('cable').occupancy >= 0.8) recommendations.push({ id: 'third-cable' })
  if (get('cardio').occupancy >= 0.7 && get('functional').occupancy < 0.4) recommendations.push({ id: 'rowers-overflow' })
  if (underused.length) recommendations.push({ id: 'small-groups', zones: underused.map(u => u.zone.name) })
  if (!recommendations.length) recommendations.push({ id: 'balanced' })
  return { zones: readings, average, hot, underused, constrained, recommendations }
}

export interface TrafficSource {
  zones(): Zone[]
  read(period: Period, day: Day, range: Range, category: EquipmentCategory | 'all'): FloorReading
}

export const demoTrafficSource: TrafficSource = { zones: () => ZONES, read: (p, d, r, c) => readFloor(p, d, r, c) }
