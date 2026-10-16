/**
 * Equipment care: a fictional inventory and explicit status rules.
 *
 * Usage hours are demo numbers (later: check-ins, workout logs or machine
 * counters). The rules flag a machine for a look; they do not estimate how
 * long it will last.
 */
import { same, tx, type Text } from './text.ts'

export type MaintenanceStatus = 'normal' | 'monitor' | 'review'
export type IssueSeverity = 'minor' | 'affects-use' | 'safety'
export type MachineCategory = 'cardio' | 'strength-machine' | 'cable' | 'free-weight'

export interface IssueReport { id: string; date: string; text: Text; severity: IssueSeverity; open: boolean }
export interface ServiceEvent { date: string; text: Text }

export interface Machine {
  id: string
  name: Text
  category: MachineCategory
  zone: Text
  /** Hours of use per week, oldest first, last 8 weeks. */
  weeklyHours: number[]
  hoursSinceService: number
  /** Service interval in hours, from the (fictional) maintenance schedule. */
  serviceInterval: number
  lastService: string
  issues: IssueReport[]
  history: ServiceEvent[]
  /** Set by the owner; overrides the rules until cleared. */
  manualStatus: MaintenanceStatus | null
}

export type Reason =
  | { code: 'manual'; byRule: MaintenanceStatus }
  | { code: 'interval-reached'; hours: number; interval: number }
  | { code: 'safety-issue' }
  | { code: 'interval-near'; pct: number }
  | { code: 'usage-up'; pct: number }
  | { code: 'open-issues'; n: number }
  | { code: 'fine' }

export type Action = 'out-of-order' | 'book-service' | 'inspect' | 'none'

export interface StatusResult { status: MaintenanceStatus; reasons: Reason[]; action: Action; byRule: MaintenanceStatus }

const sum = (xs: number[]) => xs.reduce((a, b) => a + b, 0)

export function usageTrend(m: Machine): number {
  const prev = sum(m.weeklyHours.slice(0, 4)), last = sum(m.weeklyHours.slice(4))
  return prev === 0 ? 0 : Math.round((last - prev) / prev * 100)
}

/**
 * Review: hours since service reach the interval, or an open issue is marked safety.
 * Monitor: past 80% of the interval, usage up 25%+ over the last 4 weeks, or 2+ open issues.
 * Normal: none of the above.
 */
export function evaluate(m: Machine): StatusResult {
  const reasons: Reason[] = []
  const open = m.issues.filter(i => i.open)
  const share = m.hoursSinceService / m.serviceInterval
  let byRule: MaintenanceStatus = 'normal'
  if (share >= 1) { byRule = 'review'; reasons.push({ code: 'interval-reached', hours: m.hoursSinceService, interval: m.serviceInterval }) }
  if (open.some(i => i.severity === 'safety')) { byRule = 'review'; reasons.push({ code: 'safety-issue' }) }
  if (byRule !== 'review') {
    if (share >= 0.8) { byRule = 'monitor'; reasons.push({ code: 'interval-near', pct: Math.round(share * 100) }) }
    const trend = usageTrend(m)
    if (trend >= 25) { byRule = 'monitor'; reasons.push({ code: 'usage-up', pct: trend }) }
    if (open.length >= 2) { byRule = 'monitor'; reasons.push({ code: 'open-issues', n: open.length }) }
  }
  if (reasons.length === 0) reasons.push({ code: 'fine' })
  const status = m.manualStatus ?? byRule
  if (m.manualStatus && m.manualStatus !== byRule) reasons.unshift({ code: 'manual', byRule })
  const action: Action = status === 'review'
    ? (open.some(i => i.severity === 'safety') ? 'out-of-order' : 'book-service')
    : status === 'monitor' ? 'inspect' : 'none'
  return { status, reasons, action, byRule }
}

const issue = (id: string, date: string, en: string, ar: string, severity: IssueSeverity): IssueReport =>
  ({ id, date, text: tx(en, ar), severity, open: true })
const event = (date: string, en: string, ar: string): ServiceEvent => ({ date, text: tx(en, ar) })
const ROUTINE = (date: string) => event(date, 'Routine service', 'صيانة دورية')

export const MACHINES: Machine[] = [
  { id: 'TR-01', name: tx('Treadmill 1', 'سير كهربائي 1'), category: 'cardio', zone: tx('Cardio', 'الكارديو'), weeklyHours: [38, 40, 41, 39, 46, 50, 52, 55],
    hoursSinceService: 410, serviceInterval: 500, lastService: '2026-07-20', manualStatus: null,
    issues: [issue('i1', '2026-10-02', 'Belt slips at high speed', 'السير ينزلق على السرعات العالية', 'affects-use')],
    history: [event('2026-07-20', 'Belt and deck lubricated, routine service', 'تشحيم السير والقاعدة، صيانة دورية'), event('2026-03-11', 'Motor brushes replaced', 'تغيير فرش الموتور')] },
  { id: 'TR-02', name: tx('Treadmill 2', 'سير كهربائي 2'), category: 'cardio', zone: tx('Cardio', 'الكارديو'), weeklyHours: [30, 31, 29, 30, 30, 32, 31, 30],
    hoursSinceService: 180, serviceInterval: 500, lastService: '2026-09-01', manualStatus: null, issues: [], history: [ROUTINE('2026-09-01')] },
  { id: 'LP-01', name: tx('Leg press', 'جهاز ضغط الأرجل'), category: 'strength-machine', zone: tx('Resistance machines', 'أجهزة المقاومة'), weeklyHours: [22, 24, 23, 25, 26, 25, 27, 26],
    hoursSinceService: 520, serviceInterval: 500, lastService: '2026-04-15', manualStatus: null, issues: [],
    history: [event('2026-04-15', 'Sled bearings cleaned and greased', 'تنظيف وتشحيم بلي العربة')] },
  { id: 'CB-02', name: tx('Dual cable crossover', 'جهاز كابل مزدوج'), category: 'cable', zone: tx('Cable machines', 'أجهزة الكابل'), weeklyHours: [18, 19, 18, 20, 19, 18, 20, 19],
    hoursSinceService: 300, serviceInterval: 400, lastService: '2026-06-10', manualStatus: null,
    issues: [issue('i2', '2026-09-25', 'Left handle grip worn', 'مقبض اليد اليسرى متآكل', 'minor'),
      issue('i3', '2026-10-06', 'Cable squeaks on the right stack', 'صرير في كابل الجهة اليمنى', 'minor')],
    history: [event('2026-06-10', 'Cables inspected, pulleys cleaned', 'فحص الكابلات وتنظيف البكرات')] },
  { id: 'RW-01', name: tx('Rowing machine', 'جهاز تجديف'), category: 'cardio', zone: tx('Functional', 'التدريب الوظيفي'), weeklyHours: [9, 10, 9, 10, 10, 9, 10, 10],
    hoursSinceService: 120, serviceInterval: 600, lastService: '2026-08-05', manualStatus: null, issues: [],
    history: [event('2026-08-05', 'Chain cleaned and oiled', 'تنظيف وتزييت السلسلة')] },
  { id: 'SM-01', name: tx('Smith machine', 'جهاز السميث'), category: 'strength-machine', zone: tx('Free weights', 'الأوزان الحرة'), weeklyHours: [15, 16, 15, 14, 15, 16, 15, 15],
    hoursSinceService: 200, serviceInterval: 600, lastService: '2026-07-01', manualStatus: null,
    issues: [issue('i4', '2026-10-09', 'Safety catch does not lock on the left side', 'مصد الأمان لا يُقفل في الجهة اليسرى', 'safety')],
    history: [event('2026-07-01', 'Guide rods cleaned', 'تنظيف قضبان التوجيه')] },
  { id: 'BK-03', name: tx('Spin bike 3', 'دراجة سبين 3'), category: 'cardio', zone: tx('Cardio', 'الكارديو'), weeklyHours: [12, 12, 13, 12, 12, 13, 12, 12],
    hoursSinceService: 90, serviceInterval: 400, lastService: '2026-09-12', manualStatus: null, issues: [],
    history: [event('2026-09-12', 'Brake pad replaced', 'تغيير وسادة الفرامل')] },
]

/** Adds a week of extra use: the latest week and the hours since service both go up. */
export function addUsage(m: Machine, hours: number): Machine {
  const weeklyHours = [...m.weeklyHours]
  weeklyHours[weeklyHours.length - 1] += hours
  return { ...m, weeklyHours, hoursSinceService: m.hoursSinceService + hours }
}

/** A report typed by the owner, kept as typed in both languages. */
export function reportIssue(m: Machine, text: string, severity: IssueSeverity, date: string): Machine {
  const id = `i${m.issues.length + 1}-${m.id}`
  return { ...m, issues: [{ id, date, text: same(text), severity, open: true }, ...m.issues] }
}

/** Logs a completed service: hours reset, open issues closed, manual status cleared. */
export function markServiced(m: Machine, date: string): Machine {
  return {
    ...m, hoursSinceService: 0, lastService: date, manualStatus: null,
    issues: m.issues.map(i => ({ ...i, open: false })),
    history: [event(date, 'Service completed (demo entry)', 'اكتملت الصيانة (إدخال تجريبي)'), ...m.history],
  }
}

export interface MaintenanceSource {
  machines(): Machine[]
  evaluate(m: Machine): StatusResult
}

export const demoMaintenanceSource: MaintenanceSource = { machines: () => MACHINES, evaluate }
