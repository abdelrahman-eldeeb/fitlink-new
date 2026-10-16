/**
 * Rest day concierge: demo inputs and deterministic recommendation rules.
 *
 * The recovery status is a demo value the user sets by hand; later it would
 * come from the client's connected wearable (My Health) and the weather from
 * a forecast service. Nothing here is a medical assessment.
 */
import { tx, type Text } from './text.ts'

export type RecoveryLevel = 'low' | 'moderate' | 'good'
export type TrainingLoad = 'light' | 'moderate' | 'high'
export type Weather = 'clear' | 'hot' | 'rain' | 'windy'
export type ActivityId = 'mobility' | 'stretching' | 'walking' | 'cardio' | 'rest'
export type Place = 'home' | 'gym' | 'studio' | 'outdoors'

export interface RecoveryInputs {
  recovery: RecoveryLevel
  load: TrainingLoad
  minutes: number
  weather: Weather
  preferred: ActivityId[]
  places: Place[]
}

export interface Activity {
  id: ActivityId
  name: Text
  intensity: Text
  minMinutes: number
  maxMinutes: number
  /** Any one of these places will do. */
  places: Place[]
  outdoor: boolean
}

export interface ScoredActivity {
  activity: Activity
  score: number
  reasons: Text[]
  /** Excluded activities still appear in "why not", never as a pick. */
  excluded: Text | null
  minutes: number
  place: Place
}

export interface PlanBlock { label: Text; minutes: number; detail: Text }

export interface Recommendation {
  pick: ScoredActivity
  alternatives: ScoredActivity[]
  notPossible: ScoredActivity[]
  constraints: Text[]
  bestTime: Text
  plan: PlanBlock[]
  partner: { name: Text; area: Text; offer: Text } | null
}

export interface RestDaySource {
  initialInputs(): RecoveryInputs
  activities(): Activity[]
  recommend(inputs: RecoveryInputs, attempt: number): Recommendation | null
}

export const ACTIVITIES: Activity[] = [
  { id: 'mobility', name: tx('Guided mobility', 'تمارين مرونة موجهة'), intensity: tx('Very low', 'منخفضة جداً'), minMinutes: 15, maxMinutes: 40, places: ['home', 'gym', 'studio'], outdoor: false },
  { id: 'stretching', name: tx('Light stretching', 'إطالات خفيفة'), intensity: tx('Very low', 'منخفضة جداً'), minMinutes: 10, maxMinutes: 30, places: ['home', 'gym', 'studio', 'outdoors'], outdoor: false },
  { id: 'walking', name: tx('Easy walk', 'مشي هادئ'), intensity: tx('Low', 'منخفضة'), minMinutes: 20, maxMinutes: 60, places: ['outdoors'], outdoor: true },
  { id: 'cardio', name: tx('Low-intensity cardio', 'كارديو منخفض الشدة'), intensity: tx('Low', 'منخفضة'), minMinutes: 20, maxMinutes: 45, places: ['gym', 'outdoors'], outdoor: false },
  { id: 'rest', name: tx('Full rest', 'راحة تامة'), intensity: tx('None', 'بدون'), minMinutes: 0, maxMinutes: 0, places: ['home', 'gym', 'studio', 'outdoors'], outdoor: false },
]

export const PLACE: Record<Place, Text> = {
  home: tx('Home', 'المنزل'), gym: tx('Your gym', 'الجيم الخاص بك'), studio: tx('Partner studio', 'استوديو شريك'), outdoors: tx('Outdoors', 'في الهواء الطلق'),
}

function score(a: Activity, i: RecoveryInputs): ScoredActivity {
  const reasons: Text[] = []
  let s = 0
  const place = a.places.find(p => i.places.includes(p))
  let excluded: Text | null = null
  if (!place) excluded = tx('None of your available places suits it.', 'لا يناسبه أي من الأماكن المتاحة لك.')
  else if (a.outdoor && i.weather === 'rain') excluded = tx('Rain expected outdoors.', 'متوقع أمطار في الخارج.')
  else if (a.outdoor && i.weather === 'hot') excluded = tx('Too hot outdoors for an easy session.', 'الجو حار جداً في الخارج لحصة هادئة.')
  else if (a.id !== 'rest' && i.minutes < a.minMinutes) excluded = tx(`Needs at least ${a.minMinutes} minutes.`, `يحتاج ${a.minMinutes} دقيقة على الأقل.`)

  if (i.preferred.includes(a.id)) { s += 3; reasons.push(tx('One of your preferred recovery activities.', 'من أنشطة الاستشفاء المفضلة لديك.')) }
  if (i.recovery === 'low') {
    if (a.id === 'rest' || a.id === 'mobility') { s += 3; reasons.push(tx('Recovery is marked low, so the lightest options come first.', 'الاستشفاء منخفض، لذا تأتي الخيارات الأخف أولاً.')) }
    if (a.id === 'cardio') s -= 3
  } else if (i.recovery === 'good') {
    if (a.id === 'cardio' || a.id === 'walking') { s += 2; reasons.push(tx('Recovery is marked good, so light movement is reasonable.', 'الاستشفاء جيد، لذا الحركة الخفيفة مناسبة.')) }
    if (a.id === 'rest') s -= 1
  }
  if (i.load === 'high' && (a.id === 'mobility' || a.id === 'stretching')) { s += 2; reasons.push(tx('A heavy training week leaves joints and muscles stiff.', 'أسبوع التمرين الثقيل يترك المفاصل والعضلات متيبسة.')) }
  if (i.load === 'light' && a.id === 'rest') s -= 2
  if (a.outdoor && i.weather === 'clear') { s += 1; reasons.push(tx('Clear weather for being outside.', 'الطقس صافٍ للخروج.')) }
  if (i.weather === 'windy' && a.outdoor) s -= 1

  const minutes = a.id === 'rest' ? 0 : Math.max(a.minMinutes, Math.min(a.maxMinutes, i.minutes))
  return { activity: a, score: s, reasons, excluded, minutes, place: place ?? i.places[0] ?? 'home' }
}

function bestTime(w: Weather): Text {
  if (w === 'hot') return tx('Early morning or after sunset, out of the heat', 'الصباح الباكر أو بعد الغروب، بعيداً عن الحر')
  if (w === 'rain') return tx('Any time indoors', 'أي وقت في مكان مغلق')
  return tx('Late afternoon, at least 3 hours before sleep', 'آخر العصر، قبل النوم بثلاث ساعات على الأقل')
}

const block = (en: string, ar: string, minutes: number, den: string, dar: string): PlanBlock =>
  ({ label: tx(en, ar), minutes, detail: tx(den, dar) })

export function planFor(p: ScoredActivity): PlanBlock[] {
  const m = p.minutes
  switch (p.activity.id) {
    case 'rest':
      return [
        block('Today', 'اليوم', 0, 'No planned exercise. Normal daily walking is fine.', 'بدون تمرين مخطط. المشي اليومي العادي لا بأس به.'),
        block('Evening', 'المساء', 10, 'Optional: 10 minutes of easy breathing or a short stretch before bed.', 'اختياري: 10 دقائق تنفس هادئ أو إطالة قصيرة قبل النوم.'),
      ]
    case 'mobility':
      return [
        block('Breathing and warm-up', 'تنفس وإحماء', 5, 'Slow nasal breathing, cat-cow, arm circles.', 'تنفس بطيء من الأنف، حركة القطة والبقرة، دوائر بالذراعين.'),
        block('Hips and spine', 'الورك والعمود الفقري', m - 10, '90/90 switches, thoracic rotations, deep squat hold with support.', 'تبديل 90/90، لف الجزء العلوي من الظهر، ثبات في سكوات عميق مع سند.'),
        block('Cool-down', 'تهدئة', 5, 'Child\'s pose and easy hamstring stretch.', 'وضعية الطفل وإطالة خفيفة للفخذ الخلفي.'),
      ]
    case 'stretching':
      return [
        block('Lower body', 'الجزء السفلي', Math.ceil(m / 2), 'Hip flexors, hamstrings, calves: 30 to 45 seconds each side.', 'عضلات ثني الورك والفخذ الخلفي والسمانة: 30 إلى 45 ثانية لكل جانب.'),
        block('Upper body', 'الجزء العلوي', Math.floor(m / 2), 'Chest, lats, neck: gentle, never to pain.', 'الصدر والظهر والرقبة: بلطف ودون ألم.'),
      ]
    case 'walking':
      return [
        block('Easy start', 'بداية هادئة', 5, 'Slow pace to loosen up.', 'إيقاع بطيء للتليين.'),
        block('Steady walk', 'مشي ثابت', m - 10, 'A pace you could hold a conversation at.', 'إيقاع تستطيع معه التحدث بسهولة.'),
        block('Wind down', 'تهدئة', 5, 'Slow down and finish with calf and hip stretches.', 'أبطئ واختم بإطالات السمانة والورك.'),
      ]
    case 'cardio':
      return [
        block('Warm-up', 'إحماء', 5, 'Bike or rower, very easy.', 'دراجة أو جهاز تجديف، بسهولة شديدة.'),
        block('Steady', 'ثابت', m - 10, 'Easy, conversational effort. Stop well before it feels hard.', 'مجهود سهل يسمح بالكلام. توقف قبل أن يصبح صعباً بوقت كافٍ.'),
        block('Cool-down', 'تهدئة', 5, 'Easy spin and light stretching.', 'تبديل خفيف وإطالات بسيطة.'),
      ]
  }
}

/** A fictional partner studio, offered only for studio mobility or stretching. */
export function partnerFor(p: ScoredActivity): Recommendation['partner'] {
  return p.place === 'studio' && (p.activity.id === 'mobility' || p.activity.id === 'stretching')
    ? { name: tx('Stillpoint Mobility Studio', 'استوديو ستيل بوينت للمرونة'), area: tx('Smouha', 'سموحة'),
        offer: tx('Partner mobility class, 45 min (demo partner)', 'حصة مرونة لدى شريك، 45 دقيقة (شريك تجريبي)') }
    : null
}

/**
 * Ranks the activities that are possible today. `attempt` walks down the
 * ranking for "Suggest another", wrapping to the top.
 */
export function recommend(i: RecoveryInputs, attempt = 0): Recommendation | null {
  const all = ACTIVITIES.map(a => score(a, i))
  const possible = all.filter(x => !x.excluded)
    .sort((a, b) => b.score - a.score || ACTIVITIES.indexOf(a.activity) - ACTIVITIES.indexOf(b.activity))
  if (possible.length === 0) return null
  const pick = possible[attempt % possible.length]
  const constraints: Text[] = []
  if (i.weather === 'rain') constraints.push(tx('Rain expected: outdoor options are left out.', 'متوقع أمطار: استُبعدت الخيارات الخارجية.'))
  if (i.weather === 'hot') constraints.push(tx('Heat expected: outdoor options are left out; drink water through the day.', 'متوقع حر شديد: استُبعدت الخيارات الخارجية؛ اشرب الماء طوال اليوم.'))
  if (i.minutes < 20) constraints.push(tx(`Only ${i.minutes} minutes available: short options only.`, `${i.minutes} دقيقة فقط متاحة: خيارات قصيرة فقط.`))
  if (i.places.length === 0) constraints.push(tx('No place selected: only full rest is possible.', 'لم تختر مكاناً: الراحة التامة فقط ممكنة.'))
  return {
    pick,
    alternatives: possible.filter(x => x !== pick).slice(0, 3),
    notPossible: all.filter(x => x.excluded),
    constraints,
    bestTime: bestTime(i.weather),
    plan: planFor(pick),
    partner: partnerFor(pick),
  }
}

export const demoRestDaySource: RestDaySource = {
  initialInputs: () => ({ recovery: 'moderate', load: 'high', minutes: 30, weather: 'clear', preferred: ['mobility', 'walking'], places: ['home', 'gym', 'outdoors'] }),
  activities: () => ACTIVITIES,
  recommend,
}
