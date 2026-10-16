/**
 * Pricing radar — fictional nearby gyms and plain revenue arithmetic.
 *
 * Revenue here is monthly membership price × members, nothing else (no
 * drop-ins, classes or churn). The member count at a new price is the owner's
 * own assumption; the screen never predicts it. Competitor prices are
 * invented, not collected from any website.
 */
import { tx, type Text } from './text.ts'

export interface PriceList { monthly: number; dropIn: number; classPack: { visits: number; price: number } | null }

export interface Competitor {
  id: string
  name: Text
  km: number
  type: Text
  services: Text[]
  prices: PriceList
  promo: Text | null
}

export const OWN_GYM: { prices: PriceList; members: number } = {
  members: 420,
  prices: { monthly: 900, dropIn: 120, classPack: { visits: 10, price: 1000 } },
}

export const COMPETITORS: Competitor[] = [
  { id: 'ironbox', name: tx('Iron Box 24/7', 'آيرون بوكس 24/7'), km: 1.5, type: tx('Budget, open 24 hours', 'اقتصادي، مفتوح 24 ساعة'),
    services: [tx('Machines', 'أجهزة'), tx('Free weights', 'أوزان حرة')],
    prices: { monthly: 600, dropIn: 80, classPack: null }, promo: tx('Students 450 a month', 'الطلاب 450 شهرياً') },
  { id: 'forge', name: tx('The Forge', 'ذا فورج'), km: 2, type: tx('Strength gym', 'جيم قوة'),
    services: [tx('Racks', 'حوامل'), tx('Platforms', 'منصات'), tx('Coaching', 'تدريب شخصي')],
    prices: { monthly: 800, dropIn: 100, classPack: null }, promo: tx('First month 600', 'الشهر الأول 600') },
  { id: 'pulse', name: tx('Pulse Athletic', 'بالس أثلتيك'), km: 3, type: tx('Conditioning and classes', 'لياقة وحصص'),
    services: [tx('Classes', 'حصص'), tx('Turf', 'عشب صناعي'), tx('Boxing', 'ملاكمة')],
    prices: { monthly: 1100, dropIn: 120, classPack: { visits: 10, price: 1300 } }, promo: tx('Bring a friend: 2 months for 1,900', 'أحضر صديقاً: شهران بـ1,900') },
  { id: 'loft', name: tx('Loft 22', 'لوفت 22'), km: 5, type: tx('Boutique, small groups', 'بوتيك، مجموعات صغيرة'),
    services: [tx('Coached sessions', 'حصص بإشراف مدرب'), tx('Towels', 'مناشف')],
    prices: { monthly: 1800, dropIn: 250, classPack: { visits: 10, price: 2000 } }, promo: null },
  { id: 'corniche', name: tx('Corniche Fitness', 'كورنيش فيتنس'), km: 6, type: tx('Club with pool', 'نادٍ بحمام سباحة'),
    services: [tx('Pool', 'حمام سباحة'), tx('Sauna', 'ساونا'), tx('Classes', 'حصص')],
    prices: { monthly: 1000, dropIn: 130, classPack: { visits: 12, price: 1500 } }, promo: tx('Family plan: 2,600 for three', 'باقة عائلية: 2,600 لثلاثة') },
]

export type Segment = 'everyone' | 'students' | 'professionals' | 'families'
export type Objective = 'grow' | 'off-peak' | 'retain'

export const SEGMENTS: Segment[] = ['everyone', 'students', 'professionals', 'families']
export const OBJECTIVES: Objective[] = ['grow', 'off-peak', 'retain']

export function median(xs: number[]): number {
  const s = [...xs].sort((a, b) => a - b)
  const m = Math.floor(s.length / 2)
  return s.length % 2 ? s[m] : Math.round((s[m - 1] + s[m]) / 2)
}

export interface Scenario {
  price: number
  members: number
  currentRevenue: number
  scenarioRevenue: number
  difference: number
  breakEvenMembers: number
  vsBenchmark: { amount: number; pct: number }
  vsMedian: { amount: number; median: number }
}

export function scenario(price: number, members: number, benchmark: Competitor, competitors: Competitor[] = COMPETITORS): Scenario {
  const currentRevenue = OWN_GYM.prices.monthly * OWN_GYM.members
  const scenarioRevenue = price * members
  const med = median(competitors.map(c => c.prices.monthly))
  return {
    price, members, currentRevenue, scenarioRevenue,
    difference: scenarioRevenue - currentRevenue,
    breakEvenMembers: Math.ceil(currentRevenue / price),
    vsBenchmark: { amount: price - benchmark.prices.monthly, pct: Math.round((price - benchmark.prices.monthly) / benchmark.prices.monthly * 100) },
    vsMedian: { amount: price - med, median: med },
  }
}

/** A promotion idea with its numbers worked out; the screen words it. */
export type PromoOption =
  | { id: 'half-first'; first: number; price: number; cost: number }
  | { id: 'off-peak'; off: number; switchers: number; loss: number; cover: number }
  | { id: 'quarter'; total: number; effective: number; saving: number }
  | { id: 'student'; student: number; saving: number }
  | { id: 'family'; price: number; second: number; pair: number; separate: number }
  | { id: 'early'; price: number }

const round25 = (n: number) => Math.round(n / 25) * 25

/** Options for the chosen objective and segment, priced off the hypothetical price. */
export function promotions(price: number, members: number, objective: Objective, segment: Segment): PromoOption[] {
  const out: PromoOption[] = []
  if (objective === 'grow') {
    const first = round25(price * 0.5)
    out.push({ id: 'half-first', first, price, cost: price - first })
  }
  if (objective === 'off-peak') {
    const off = round25(price * 0.7)
    const switchers = Math.round(members * 0.1)
    const loss = switchers * (price - off)
    out.push({ id: 'off-peak', off, switchers, loss, cover: Math.ceil(loss / off) })
  }
  if (objective === 'retain') {
    const total = price * 3
    const effective = Math.round(total / 4)
    out.push({ id: 'quarter', total, effective, saving: price - effective })
  }
  if (segment === 'students') {
    const student = round25(price * 0.75)
    out.push({ id: 'student', student, saving: price - student })
  }
  if (segment === 'families') {
    const second = Math.round(price / 2)
    out.push({ id: 'family', price, second, pair: price + second, separate: price * 2 })
  }
  if (segment === 'professionals') out.push({ id: 'early', price })
  return out
}

export interface PricingSource {
  own(): typeof OWN_GYM
  competitors(): Competitor[]
}

export const demoPricingSource: PricingSource = { own: () => OWN_GYM, competitors: () => COMPETITORS }
