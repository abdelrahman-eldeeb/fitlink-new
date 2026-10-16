/**
 * Workout partners: fictional profiles and a points-based match.
 *
 * Every profile is invented and self-described; nothing is read from another
 * app or account. Score (out of 100): activities 40, schedule 30, area 15,
 * level 10, environment 5. Connection requests live in this screen's state
 * only.
 */
import { tx, type Text } from './text.ts'

export type Slot = 'weekday-mornings' | 'weekday-evenings' | 'weekend-mornings' | 'weekend-evenings'
export type PartnerLevel = 'beginner' | 'intermediate' | 'advanced'
export type Environment = 'busy-gym' | 'quiet-gym' | 'outdoors' | 'studio'
export type PartnerActivity = 'strength' | 'running' | 'boxing' | 'yoga' | 'cycling' | 'crossfit'
export type Area = 'smouha' | 'gleem' | 'stanley' | 'rushdy' | 'sidi-gaber'

export const SLOTS: Slot[] = ['weekday-mornings', 'weekday-evenings', 'weekend-mornings', 'weekend-evenings']
export const LEVELS: PartnerLevel[] = ['beginner', 'intermediate', 'advanced']
export const ENVIRONMENTS: Environment[] = ['busy-gym', 'quiet-gym', 'outdoors', 'studio']
export const PARTNER_ACTIVITIES: PartnerActivity[] = ['strength', 'running', 'boxing', 'yoga', 'cycling', 'crossfit']
export const AREAS: Area[] = ['smouha', 'gleem', 'stanley', 'rushdy', 'sidi-gaber']

export interface PartnerProfile {
  id: string
  name: Text
  bio: Text
  activities: PartnerActivity[]
  slots: Slot[]
  /** Specific times inside the slots, for "shared times". */
  times: Partial<Record<Slot, Text>>
  level: PartnerLevel
  area: Area
  environment: Environment
  facility: Text
  interests: Text[]
}

export const PARTNERS: PartnerProfile[] = [
  { id: 'p1', name: tx('Nour A.', 'نور ع.'), bio: tx('Training for my first powerlifting meet.', 'أستعد لأول بطولة باورليفتنج.'), activities: ['strength'],
    slots: ['weekday-evenings', 'weekend-mornings'], times: { 'weekday-evenings': tx('Sun, Tue, Thu 7 pm', 'الأحد والثلاثاء والخميس 7 مساءً'), 'weekend-mornings': tx('Sat 9 am', 'السبت 9 صباحاً') },
    level: 'intermediate', area: 'smouha', environment: 'busy-gym', facility: tx('The Forge', 'ذا فورج'), interests: [tx('Powerlifting', 'باورليفتنج'), tx('Meal prep', 'تحضير الوجبات')] },
  { id: 'p2', name: tx('Karim S.', 'كريم س.'), bio: tx('Runner getting into the weights room.', 'عدّاء بدأ يدخل صالة الأوزان.'), activities: ['running', 'strength'],
    slots: ['weekday-mornings', 'weekend-mornings'], times: { 'weekday-mornings': tx('Mon, Wed 6:30 am', 'الإثنين والأربعاء 6:30 صباحاً'), 'weekend-mornings': tx('Fri 7 am', 'الجمعة 7 صباحاً') },
    level: 'beginner', area: 'stanley', environment: 'outdoors', facility: tx('Corniche Fitness', 'كورنيش فيتنس'), interests: [tx('10K', 'سباق 10 كم'), tx('Corniche runs', 'الجري على الكورنيش')] },
  { id: 'p3', name: tx('Mariam H.', 'مريم ح.'), bio: tx('Boxing three times a week, looking for a pad partner.', 'ملاكمة ثلاث مرات أسبوعياً، وأبحث عن شريك للبادات.'), activities: ['boxing', 'strength'],
    slots: ['weekday-evenings'], times: { 'weekday-evenings': tx('Mon, Wed 8 pm', 'الإثنين والأربعاء 8 مساءً') },
    level: 'advanced', area: 'gleem', environment: 'busy-gym', facility: tx('Pulse Athletic', 'بالس أثلتيك'), interests: [tx('Pad work', 'تمارين البادات'), tx('Conditioning', 'اللياقة')] },
  { id: 'p4', name: tx('Youssef T.', 'يوسف ط.'), bio: tx('Back after a long break, keeping it steady.', 'عائد بعد انقطاع طويل، وأحافظ على الاستمرار.'), activities: ['strength', 'cycling'],
    slots: ['weekday-mornings', 'weekday-evenings'], times: { 'weekday-mornings': tx('Sun, Tue 7 am', 'الأحد والثلاثاء 7 صباحاً'), 'weekday-evenings': tx('Thu 6 pm', 'الخميس 6 مساءً') },
    level: 'beginner', area: 'smouha', environment: 'quiet-gym', facility: tx('Harbor Strength Club', 'هاربور سترينث كلوب'), interests: [tx('Consistency', 'الاستمرارية'), tx('Spin', 'سبين')] },
  { id: 'p5', name: tx('Salma R.', 'سلمى ر.'), bio: tx('Yoga in the morning, lifting on weekends.', 'يوجا صباحاً، وأوزان في العطلات.'), activities: ['yoga', 'strength'],
    slots: ['weekday-mornings', 'weekend-evenings'], times: { 'weekday-mornings': tx('Mon, Wed 7:30 am', 'الإثنين والأربعاء 7:30 صباحاً'), 'weekend-evenings': tx('Sat 5 pm', 'السبت 5 مساءً') },
    level: 'intermediate', area: 'rushdy', environment: 'studio', facility: tx('Still Studio', 'ستيل ستوديو'), interests: [tx('Mobility', 'المرونة'), tx('Breathwork', 'تمارين التنفس')] },
  { id: 'p6', name: tx('Omar F.', 'عمر ف.'), bio: tx('Group workouts keep me honest.', 'التمارين الجماعية تبقيني ملتزماً.'), activities: ['crossfit', 'running'],
    slots: ['weekday-evenings', 'weekend-mornings'], times: { 'weekday-evenings': tx('Sun, Tue 7:30 pm', 'الأحد والثلاثاء 7:30 مساءً'), 'weekend-mornings': tx('Sat 8 am', 'السبت 8 صباحاً') },
    level: 'intermediate', area: 'gleem', environment: 'busy-gym', facility: tx('Pulse Athletic', 'بالس أثلتيك'), interests: [tx('Team WODs', 'تمارين الفريق'), tx('Rowing', 'التجديف')] },
  { id: 'p7', name: tx('Hana M.', 'هنا م.'), bio: tx('Cycling on weekends, strength twice a week.', 'دراجة في العطلات، وقوة مرتين أسبوعياً.'), activities: ['cycling', 'strength'],
    slots: ['weekend-mornings', 'weekday-evenings'], times: { 'weekend-mornings': tx('Fri, Sat 7 am', 'الجمعة والسبت 7 صباحاً'), 'weekday-evenings': tx('Mon 6:30 pm', 'الإثنين 6:30 مساءً') },
    level: 'advanced', area: 'sidi-gaber', environment: 'outdoors', facility: tx('Ring House', 'رينج هاوس'), interests: [tx('Long rides', 'المشاوير الطويلة'), tx('Hill repeats', 'تكرارات المرتفعات')] },
]

export interface PartnerFilters {
  activities: PartnerActivity[]
  slots: Slot[]
  area: Area | 'any'
  level: PartnerLevel | 'any'
  environment: Environment | 'any'
}

export type PartKey = 'activities' | 'schedule' | 'location' | 'level' | 'environment'

export interface MatchPart { key: PartKey; points: number; max: number }

export interface PartnerMatch {
  profile: PartnerProfile
  score: number
  parts: MatchPart[]
  sharedActivities: PartnerActivity[]
  sharedSlots: Slot[]
  /** An area was picked and this person trains there. */
  sameArea: boolean
  sharedTimes: Text[]
}

export function matchPartners(profiles: PartnerProfile[], f: PartnerFilters): PartnerMatch[] {
  return profiles
    .map((p, order) => {
      const acts = f.activities.length ? p.activities.filter(a => f.activities.includes(a)) : []
      const slots = f.slots.length ? p.slots.filter(s => f.slots.includes(s)) : []
      const actPts = f.activities.length ? Math.round(40 * acts.length / f.activities.length) : 0
      const slotPts = f.slots.length ? Math.round(30 * slots.length / f.slots.length) : 0
      const areaPts = f.area === 'any' || p.area === f.area ? 15 : 0
      const li = LEVELS.indexOf(p.level), fi = f.level === 'any' ? -1 : LEVELS.indexOf(f.level)
      const levelPts = f.level === 'any' ? 10 : li === fi ? 10 : Math.abs(li - fi) === 1 ? 5 : 0
      const envPts = f.environment === 'any' || p.environment === f.environment ? 5 : 0
      const parts: MatchPart[] = [
        { key: 'activities', points: actPts, max: 40 },
        { key: 'schedule', points: slotPts, max: 30 },
        { key: 'location', points: areaPts, max: 15 },
        { key: 'level', points: levelPts, max: 10 },
        { key: 'environment', points: envPts, max: 5 },
      ]
      return { order, m: { profile: p, score: parts.reduce((s, x) => s + x.points, 0), parts, sharedActivities: acts, sharedSlots: slots, sameArea: f.area !== 'any' && p.area === f.area,
        sharedTimes: slots.map(s => p.times[s]).filter((x): x is Text => !!x) } }
    })
    // Someone with no shared activity is not a workout partner, whatever else matches.
    .filter(x => f.activities.length === 0 || x.m.parts[0].points > 0)
    .sort((a, b) => b.m.score - a.m.score || a.order - b.order)
    .map(x => x.m)
}

export type ConnectionState = 'none' | 'interested' | 'requested'

export interface SocialSource {
  profiles(): PartnerProfile[]
  initialFilters(): PartnerFilters
  match(f: PartnerFilters): PartnerMatch[]
}

export const demoSocialSource: SocialSource = {
  profiles: () => PARTNERS,
  initialFilters: () => ({ activities: ['strength'], slots: ['weekday-evenings'], area: 'smouha', level: 'intermediate', environment: 'any' }),
  match: f => matchPartners(PARTNERS, f),
}
