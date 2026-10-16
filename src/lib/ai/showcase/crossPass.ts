/**
 * Cross-pass planner — fictional facilities and prices, and plain arithmetic.
 *
 * Assumptions (shown on screen):
 *  - a month is 4 weeks, so a weekly session is 4 visits;
 *  - all sessions of one activity go to the same facility;
 *  - each facility is paid the cheapest of its own drop-ins, class pack or
 *    monthly membership for the visits it gets;
 *  - the cross-pass is a fictional FitLink bundle priced in credits.
 * No commercial agreement or payment exists behind any of it.
 */
import { tx, type Text } from './text.ts'

export type ActivityId = 'boxing' | 'pilates' | 'open-gym' | 'strength' | 'yoga' | 'group'
export type Day = 'Mon' | 'Tue' | 'Wed' | 'Thu' | 'Fri' | 'Sat' | 'Sun'

export const DAYS: Day[] = ['Sat', 'Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri']
export const ACTIVITIES: ActivityId[] = ['boxing', 'pilates', 'open-gym', 'strength', 'yoga', 'group']
export const WEEKS_PER_MONTH = 4

export interface Facility {
  id: string
  name: Text
  area: Text
  km: number
  dropIn: Partial<Record<ActivityId, number>>
  membership: number
  pack: { visits: number; price: number } | null
  openDays: Day[]
  hours: Text
  restriction: Text | null
}

export const FACILITIES: Facility[] = [
  { id: 'pulse', name: tx('Pulse Athletic', 'بالس أثلتيك'), area: tx('Gleem', 'جليم'), km: 3, dropIn: { boxing: 200, group: 150, 'open-gym': 120, strength: 120 },
    membership: 1100, pack: { visits: 10, price: 1300 }, openDays: DAYS, hours: tx('6 am to 11 pm', '6 صباحاً إلى 11 مساءً'), restriction: null },
  { id: 'still', name: tx('Still Studio', 'ستيل ستوديو'), area: tx('Rushdy', 'رشدي'), km: 4, dropIn: { pilates: 350, yoga: 200 },
    membership: 2400, pack: { visits: 8, price: 2200 }, openDays: ['Sat', 'Sun', 'Mon', 'Tue', 'Wed', 'Thu'], hours: tx('7 am to 9 pm', '7 صباحاً إلى 9 مساءً'),
    restriction: tx('Reformer classes booked 24 hours ahead', 'حصص الريفورمر تُحجز قبلها بـ24 ساعة') },
  { id: 'forge', name: tx('The Forge', 'ذا فورج'), area: tx('Smouha', 'سموحة'), km: 2, dropIn: { 'open-gym': 100, strength: 100 },
    membership: 800, pack: null, openDays: DAYS, hours: tx('6 am to midnight', '6 صباحاً إلى منتصف الليل'), restriction: null },
  { id: 'corniche', name: tx('Corniche Fitness', 'كورنيش فيتنس'), area: tx('Stanley', 'ستانلي'), km: 6, dropIn: { 'open-gym': 130, yoga: 180, group: 160 },
    membership: 1000, pack: { visits: 12, price: 1500 }, openDays: DAYS, hours: tx('7 am to 10 pm', '7 صباحاً إلى 10 مساءً'), restriction: tx('Women-only floor 10 am to 1 pm', 'صالة للسيدات فقط من 10 صباحاً إلى 1 ظهراً') },
  { id: 'ring', name: tx('Ring House', 'رينج هاوس'), area: tx('Sidi Gaber', 'سيدي جابر'), km: 7, dropIn: { boxing: 220 },
    membership: 1200, pack: { visits: 8, price: 1400 }, openDays: ['Sat', 'Sun', 'Mon', 'Tue', 'Wed', 'Thu'], hours: tx('4 pm to 11 pm', '4 عصراً إلى 11 مساءً'), restriction: tx('Gloves required', 'القفازات مطلوبة') },
]

/** Fictional FitLink cross-pass: credits per visit, monthly credit tiers. */
export const CREDITS_PER_VISIT: Record<ActivityId, number> = { boxing: 1, pilates: 2, 'open-gym': 1, strength: 1, yoga: 1, group: 1 }
export const PASS_TIERS: { credits: number; price: number }[] = [
  { credits: 8, price: 1150 }, { credits: 12, price: 1650 }, { credits: 16, price: 2100 }, { credits: 20, price: 2400 },
]

export interface Session { day: Day; activity: ActivityId }

export interface PlanInputs {
  sessions: Session[]
  budget: number
  maxKm: number
  preferredArea: string | 'any'
}

export type PayMethod = 'drop-in' | 'pack' | 'membership'

export interface FacilityCost {
  facility: Facility
  activities: ActivityId[]
  visits: number
  method: PayMethod
  cost: number
  /** How the cost is made up, for the screen to word. */
  dropIns: { activity: ActivityId; visits: number; price: number }[]
  packs: number
}

export interface PlanResult {
  visits: number
  assignment: Partial<Record<ActivityId, Facility>>
  unavailable: ActivityId[]
  lines: FacilityCost[]
  individualTotal: number
  /** Every visit as a drop-in at the cheapest eligible facility, for reference. */
  dropInTotal: number
  pass: { credits: number; tier: { credits: number; price: number } | null }
  /** individualTotal − pass price; negative means the pass costs more. Null when no tier fits. */
  passSaving: number | null
  withinBudget: boolean
  cheapest: 'individual' | 'pass'
}

function visitsByActivity(sessions: Session[]): Map<ActivityId, number> {
  const m = new Map<ActivityId, number>()
  for (const s of sessions) m.set(s.activity, (m.get(s.activity) ?? 0) + WEEKS_PER_MONTH)
  return m
}

function eligible(f: Facility, activity: ActivityId, days: Day[], maxKm: number): boolean {
  return f.dropIn[activity] !== undefined && f.km <= maxKm && days.every(d => f.openDays.includes(d))
}

/** The cheapest way to pay one facility for these visits. */
export function facilityCost(f: Facility, visits: Map<ActivityId, number>): FacilityCost {
  const activities = [...visits.keys()]
  const total = [...visits.values()].reduce((a, b) => a + b, 0)
  const dropIn = activities.reduce((s, a) => s + (f.dropIn[a] ?? 0) * (visits.get(a) ?? 0), 0)
  const packs = f.pack ? Math.ceil(total / f.pack.visits) : 0
  const options: { method: PayMethod; cost: number }[] = [
    { method: 'drop-in', cost: dropIn },
    { method: 'membership', cost: f.membership },
  ]
  if (f.pack) options.push({ method: 'pack', cost: packs * f.pack.price })
  // Stable order on ties: drop-in, membership, pack.
  const best = options.reduce((a, b) => (b.cost < a.cost ? b : a))
  const dropIns = activities.map(a => ({ activity: a, visits: visits.get(a) ?? 0, price: f.dropIn[a] ?? 0 }))
  return { facility: f, activities, visits: total, method: best.method, cost: best.cost, dropIns, packs }
}

export function planMonth(i: PlanInputs, facilities: Facility[] = FACILITIES): PlanResult {
  const visits = visitsByActivity(i.sessions)
  const activities = [...visits.keys()]
  const daysOf = (a: ActivityId) => [...new Set(i.sessions.filter(s => s.activity === a).map(s => s.day))]
  const options = activities.map(a => facilities.filter(f => eligible(f, a, daysOf(a), i.maxKm)))
  const unavailable = activities.filter((_, k) => options[k].length === 0)
  const placed = activities.filter((_, k) => options[k].length > 0)
  const placedOptions = options.filter(o => o.length > 0)

  // Try every assignment (at most 6 activities × 5 facilities). Ties go to the
  // preferred area, then the shorter total distance, then list order.
  let best: { cost: number; area: number; km: number; pick: Facility[] } | null = null
  const pick: Facility[] = []
  const walk = (k: number) => {
    if (k === placed.length) {
      const byFacility = new Map<Facility, Map<ActivityId, number>>()
      placed.forEach((a, j) => {
        const f = pick[j]
        if (!byFacility.has(f)) byFacility.set(f, new Map())
        byFacility.get(f)!.set(a, visits.get(a)!)
      })
      const cost = [...byFacility].reduce((s, [f, v]) => s + facilityCost(f, v).cost, 0)
      const area = pick.filter(f => i.preferredArea !== 'any' && f.area.en !== i.preferredArea).length
      const km = [...new Set(pick)].reduce((s, f) => s + f.km, 0)
      if (!best || cost < best.cost || (cost === best.cost && (area < best.area || (area === best.area && km < best.km)))) {
        best = { cost, area, km, pick: [...pick] }
      }
      return
    }
    for (const f of placedOptions[k]) { pick.push(f); walk(k + 1); pick.pop() }
  }
  walk(0)

  const assignment: Partial<Record<ActivityId, Facility>> = {}
  const lines: FacilityCost[] = []
  const chosen = best as { cost: number; pick: Facility[] } | null
  if (chosen) {
    const byFacility = new Map<Facility, Map<ActivityId, number>>()
    placed.forEach((a, j) => {
      const f = chosen.pick[j]
      assignment[a] = f
      if (!byFacility.has(f)) byFacility.set(f, new Map())
      byFacility.get(f)!.set(a, visits.get(a)!)
    })
    for (const [f, v] of byFacility) lines.push(facilityCost(f, v))
  }
  const individualTotal = lines.reduce((s, l) => s + l.cost, 0)
  const dropInTotal = placed.reduce((s, a, k) =>
    s + Math.min(...placedOptions[k].map(f => f.dropIn[a]!)) * visits.get(a)!, 0)
  const totalVisits = placed.reduce((s, a) => s + visits.get(a)!, 0)
  const credits = placed.reduce((s, a) => s + CREDITS_PER_VISIT[a] * visits.get(a)!, 0)
  const tier = credits === 0 ? null : PASS_TIERS.find(t => t.credits >= credits) ?? null
  const passSaving = tier ? individualTotal - tier.price : null
  const cheapest = tier && tier.price < individualTotal ? 'pass' : 'individual'
  const spend = cheapest === 'pass' && tier ? tier.price : individualTotal
  return {
    visits: totalVisits, assignment, unavailable, lines, individualTotal, dropInTotal,
    pass: { credits, tier }, passSaving, withinBudget: spend <= i.budget, cheapest,
  }
}

export interface CrossPassSource {
  facilities(): Facility[]
  initialInputs(): PlanInputs
  plan(i: PlanInputs): PlanResult
}

export const demoCrossPassSource: CrossPassSource = {
  facilities: () => FACILITIES,
  initialInputs: () => ({
    sessions: [
      { day: 'Sat', activity: 'open-gym' }, { day: 'Mon', activity: 'boxing' },
      { day: 'Tue', activity: 'pilates' }, { day: 'Thu', activity: 'open-gym' },
    ],
    budget: 2500, maxKm: 7, preferredArea: 'any',
  }),
  plan: i => planMonth(i),
}
