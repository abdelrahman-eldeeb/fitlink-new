/**
 * Client engagement — fictional 8-week histories and explicit scoring rules.
 *
 * Each rule compares the last 3 weeks with the 5 weeks before and adds points
 * when it fires. The total sets the label. This is a prompt for a coach to
 * look, not a prediction: no rule claims a client will cancel.
 */
import { tx, type Text } from './text.ts'

export type ClientStatus = 'Active' | 'New' | 'Paused'
export type RiskLevel = 'elevated' | 'watch' | 'steady'

export interface WeekStats {
  /** Sessions attended / booked. */
  attended: number
  booked: number
  /** % of assigned workouts completed. */
  completion: number
  /** Days with a workout or meal log. */
  loggedDays: number
  /** Median hours to reply to the coach. */
  replyHours: number
  /** Weekly check-in, 1 to 5, self-reported. */
  motivation: number
}

export interface EngagementClient {
  id: string
  name: Text
  status: ClientStatus
  programme: Text
  lastSessionDaysAgo: number
  weeks: WeekStats[]
}

export type SignalId = 'attendance' | 'completion' | 'logging' | 'replies' | 'motivation'
export type SignalUnit = 'pct' | 'days-per-week' | 'hours' | 'of-5'

export interface Signal {
  id: SignalId
  fired: boolean
  points: number
  unit: SignalUnit
  before: number
  /** null: nothing to measure (no bookings in the last 3 weeks). */
  recent: number | null
}

export interface Assessment {
  level: RiskLevel
  points: number
  signals: Signal[]
  action: Text
  draft: Text
}

const w = (attended: number, booked: number, completion: number, loggedDays: number, replyHours: number, motivation: number): WeekStats =>
  ({ attended, booked, completion, loggedDays, replyHours, motivation })

export const ENGAGEMENT_CLIENTS: EngagementClient[] = [
  { id: 'c1', name: tx('Mona Adel', 'منى عادل'), status: 'Active', programme: tx('12-week strength', 'قوة، 12 أسبوعاً'), lastSessionDaysAgo: 9,
    weeks: [w(3, 3, 95, 6, 2, 4.5), w(3, 3, 90, 6, 3, 4.5), w(3, 3, 92, 5, 2, 4), w(3, 3, 88, 6, 3, 4), w(2, 3, 85, 5, 4, 4),
      w(1, 3, 55, 3, 10, 3), w(1, 2, 40, 2, 18, 2.5), w(0, 2, 30, 1, 26, 2)] },
  { id: 'c2', name: tx('Tarek Nabil', 'طارق نبيل'), status: 'Active', programme: tx('Fat loss, 3x week', 'خسارة دهون، 3 مرات أسبوعياً'), lastSessionDaysAgo: 2,
    weeks: [w(3, 3, 90, 6, 3, 4), w(3, 3, 92, 6, 2, 4), w(3, 3, 88, 7, 3, 4.5), w(3, 3, 95, 6, 2, 4.5), w(3, 3, 90, 6, 2, 4),
      w(3, 3, 93, 6, 3, 4.5), w(3, 3, 90, 7, 2, 4.5), w(3, 3, 94, 6, 2, 5)] },
  { id: 'c3', name: tx('Dina Samir', 'دينا سمير'), status: 'Active', programme: tx('Post-natal strength', 'قوة بعد الولادة'), lastSessionDaysAgo: 5,
    weeks: [w(2, 2, 85, 5, 4, 4), w(2, 2, 80, 5, 4, 4), w(2, 2, 82, 4, 5, 3.5), w(2, 2, 80, 5, 4, 4), w(2, 2, 78, 4, 5, 3.5),
      w(2, 2, 60, 3, 6, 3), w(1, 2, 58, 3, 7, 3), w(2, 2, 55, 2, 6, 3)] },
  { id: 'c4', name: tx('Ahmed Fouad', 'أحمد فؤاد'), status: 'New', programme: tx('Beginner foundations', 'أساسيات للمبتدئين'), lastSessionDaysAgo: 1,
    weeks: [w(2, 2, 70, 3, 8, 4), w(2, 2, 75, 4, 6, 4), w(2, 2, 80, 4, 5, 4), w(2, 2, 82, 5, 4, 4.5), w(2, 2, 85, 5, 4, 4.5),
      w(2, 2, 88, 5, 3, 4.5), w(3, 3, 90, 6, 3, 5), w(3, 3, 90, 6, 2, 5)] },
  { id: 'c5', name: tx('Rana Wael', 'رنا وائل'), status: 'Active', programme: tx('Hybrid running + strength', 'جري وقوة معاً'), lastSessionDaysAgo: 4,
    weeks: [w(3, 3, 90, 6, 2, 4), w(3, 3, 88, 6, 2, 4), w(3, 3, 90, 6, 3, 4), w(3, 3, 85, 5, 2, 4), w(3, 3, 88, 6, 3, 4),
      w(2, 3, 80, 4, 3, 3.5), w(2, 3, 75, 4, 4, 3.5), w(2, 3, 78, 3, 3, 3.5)] },
  { id: 'c6', name: tx('Hesham Ali', 'هشام علي'), status: 'Paused', programme: tx('Strength (paused, travel)', 'قوة (متوقف، سفر)'), lastSessionDaysAgo: 16,
    weeks: [w(3, 3, 85, 5, 3, 4), w(3, 3, 88, 5, 3, 4), w(3, 3, 80, 5, 4, 4), w(2, 2, 82, 4, 4, 4), w(2, 2, 75, 4, 5, 3.5),
      w(0, 0, 0, 1, 12, 3.5), w(0, 0, 0, 0, 20, 3.5), w(0, 0, 0, 1, 14, 4)] },
]

const avg = (xs: number[]) => xs.reduce((a, b) => a + b, 0) / (xs.length || 1)
const pct = (a: number, b: number) => (b === 0 ? 0 : a / b)
const one = (n: number) => Math.round(n * 10) / 10

/** Weeks 1 to 5 against weeks 6 to 8. A paused client's pause is not a drop. */
export function assess(c: EngagementClient): Assessment {
  const before = c.weeks.slice(0, 5), recent = c.weeks.slice(5)
  const attB = pct(before.reduce((s, x) => s + x.attended, 0), before.reduce((s, x) => s + x.booked, 0))
  const attR = pct(recent.reduce((s, x) => s + x.attended, 0), recent.reduce((s, x) => s + x.booked, 0))
  const compB = avg(before.map(x => x.completion)), compR = avg(recent.map(x => x.completion))
  const logB = avg(before.map(x => x.loggedDays)), logR = avg(recent.map(x => x.loggedDays))
  const repB = avg(before.map(x => x.replyHours)), repR = avg(recent.map(x => x.replyHours))
  const motR = avg(recent.map(x => x.motivation)), motB = avg(before.map(x => x.motivation))
  const paused = c.status === 'Paused'
  const hasBookings = recent.some(x => x.booked > 0)

  const signals: Signal[] = [
    { id: 'attendance', points: 2, unit: 'pct', before: Math.round(attB * 100), recent: hasBookings ? Math.round(attR * 100) : null,
      fired: !paused && hasBookings && attB > 0 && (attB - attR) / attB >= 0.25 },
    { id: 'completion', points: 2, unit: 'pct', before: Math.round(compB), recent: Math.round(compR), fired: !paused && compR < 60 },
    { id: 'logging', points: 1, unit: 'days-per-week', before: one(logB), recent: one(logR), fired: !paused && logB > 0 && (logB - logR) / logB >= 0.4 },
    { id: 'replies', points: 1, unit: 'hours', before: one(repB), recent: one(repR), fired: repB > 0 && repR >= repB * 2 && !paused },
    { id: 'motivation', points: 2, unit: 'of-5', before: one(motB), recent: one(motR), fired: motR <= 2.5 },
  ]
  const points = signals.filter(s => s.fired).reduce((s, x) => s + x.points, 0)
  const level: RiskLevel = points >= 4 ? 'elevated' : points >= 2 ? 'watch' : 'steady'
  const top = signals.find(s => s.fired)
  const en = c.name.en.split(' ')[0], ar = c.name.ar.split(' ')[0]
  const action = paused ? tx('Paused by agreement. Check in near the planned return date.', 'متوقف باتفاق. تابع قرب موعد العودة المخطط.')
    : !top ? tx('No action needed. Keep the current rhythm.', 'لا حاجة لأي إجراء. حافظ على الإيقاع الحالي.')
    : top.id === 'attendance' ? tx('Offer a call this week and ask whether the session times still work.', 'اقترح مكالمة هذا الأسبوع واسأل إن كانت مواعيد الحصص ما زالت مناسبة.')
    : top.id === 'completion' ? tx('Review the programme load; consider shorter sessions for two weeks.', 'راجع حمل البرنامج؛ وفكّر في حصص أقصر لمدة أسبوعين.')
    : top.id === 'motivation' ? tx('A personal check-in about how training feels right now.', 'متابعة شخصية عن شعوره تجاه التمرين حالياً.')
    : tx('A short, low-pressure message to reconnect.', 'رسالة قصيرة وهادئة لإعادة التواصل.')
  const draft = paused
    ? tx(`Hi ${en}, hope the trip is going well. When you are back, tell me which days suit you and I will set the first week up gently.`,
      `أهلاً ${ar}، أتمنى أن تكون الرحلة جيدة. عند عودتك أخبرني بالأيام المناسبة لك وسأجهز الأسبوع الأول بهدوء.`)
    : !top ? tx(`Great consistency lately, ${en}. Keep it going; we will review your numbers at the end of the block.`,
      `التزام رائع مؤخراً يا ${ar}. استمر؛ وسنراجع أرقامك في نهاية المرحلة.`)
    : top.id === 'attendance' ? tx(`Hi ${en}, I noticed a couple of missed sessions lately, which happens to everyone. Do the current times still work for you, or should we move things around?`,
      `أهلاً ${ar}، لاحظت غياب حصتين مؤخراً، وهذا يحدث للجميع. هل المواعيد الحالية ما زالت مناسبة لك، أم نعدّلها؟`)
    : top.id === 'completion' ? tx(`Hi ${en}, how are the workouts feeling? If they are taking too long, I can trim them for a couple of weeks so they fit your schedule.`,
      `أهلاً ${ar}، كيف تجد التمارين؟ إن كانت تأخذ وقتاً طويلاً يمكنني تقصيرها لأسبوعين لتناسب جدولك.`)
    : tx(`Hi ${en}, just checking in. How is training feeling at the moment? No pressure, I would like to hear how things are going.`,
      `أهلاً ${ar}، أطمئن عليك فقط. كيف تجد التمرين حالياً؟ بدون أي ضغط، يهمني أن أعرف أحوالك.`)
  return { level, points, signals, action, draft }
}

export interface ChurnFilters {
  risk: RiskLevel | 'all'
  consistency: 'all' | 'high' | 'mid' | 'low'
  recent: 'all' | '3' | '7' | 'older'
  status: ClientStatus | 'all'
}

/** Attendance over the last 3 weeks: high ≥ 80%, mid 50 to 79%, low < 50%. */
export function consistencyOf(c: EngagementClient): 'high' | 'mid' | 'low' {
  const recent = c.weeks.slice(5)
  const r = pct(recent.reduce((s, x) => s + x.attended, 0), recent.reduce((s, x) => s + x.booked, 0))
  return r >= 0.8 ? 'high' : r >= 0.5 ? 'mid' : 'low'
}

export function filterClients(clients: EngagementClient[], f: ChurnFilters) {
  const order: RiskLevel[] = ['elevated', 'watch', 'steady']
  return clients
    .map(c => ({ client: c, assessment: assess(c) }))
    .filter(x => f.risk === 'all' || x.assessment.level === f.risk)
    .filter(x => f.consistency === 'all' || consistencyOf(x.client) === f.consistency)
    .filter(x => f.recent === 'all'
      || (f.recent === '3' ? x.client.lastSessionDaysAgo <= 3 : f.recent === '7' ? x.client.lastSessionDaysAgo <= 7 : x.client.lastSessionDaysAgo > 7))
    .filter(x => f.status === 'all' || x.client.status === f.status)
    .sort((a, b) => order.indexOf(a.assessment.level) - order.indexOf(b.assessment.level) || b.assessment.points - a.assessment.points)
}

export interface ChurnSource {
  clients(): EngagementClient[]
  assess(c: EngagementClient): Assessment
}

export const demoChurnSource: ChurnSource = { clients: () => ENGAGEMENT_CLIENTS, assess }
