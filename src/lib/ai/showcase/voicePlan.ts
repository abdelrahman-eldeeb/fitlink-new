/**
 * Voice to plan: sample voice notes, a deterministic reader, and a demo plan.
 *
 * The reader understands a small, fixed phrasing in English and in Arabic
 * (sets of an exercise at a weight, on a day; swap X for Y; raise or cut
 * calories or protein by an amount on rest or training days). Anything it
 * cannot find is reported as missing, never filled in. Speech recognition
 * and real language understanding replace `readTranscript` later; the review
 * screen stays.
 */
import { latinDigits, same, tx, type Text } from './text.ts'

export type Weekday = 'Saturday' | 'Sunday' | 'Monday' | 'Tuesday' | 'Wednesday' | 'Thursday' | 'Friday'
export const WEEKDAYS: Weekday[] = ['Saturday', 'Sunday', 'Monday', 'Tuesday', 'Wednesday', 'Thursday', 'Friday']

export interface PlanExercise { name: Text; sets: number; reps: Text | null; weightKg: number | null }
export interface DemoPlan {
  days: Partial<Record<Weekday, { focus: Text; exercises: PlanExercise[] }>>
  nutrition: { trainingKcal: number; restKcal: number; proteinG: number }
}
export interface DemoClient { id: string; name: Text; first: Text; plan: DemoPlan }

const ex = (en: string, ar: string, sets: number, reps: string, weightKg: number | null): PlanExercise =>
  ({ name: tx(en, ar), sets, reps: same(reps), weightKg })

export const VOICE_CLIENTS: DemoClient[] = [
  { id: 'sarah', name: tx('Sarah Mostafa', 'سارة مصطفى'), first: tx('Sarah', 'سارة'), plan: {
    days: {
      Sunday: { focus: tx('Lower body', 'الجزء السفلي'), exercises: [ex('Back squat', 'سكوات خلفي', 4, '6', 70), ex('Walking lunge', 'لانجز بالمشي', 3, '10', 12)] },
      Tuesday: { focus: tx('Upper body', 'الجزء العلوي'), exercises: [ex('Bench press', 'بنش برس', 4, '8', 40), ex('Seated row', 'تجديف جالس', 3, '12', 35)] },
      Thursday: { focus: tx('Full body', 'الجسم كاملاً'), exercises: [ex('Hip thrust', 'هيب ثرست', 4, '10', 80), ex('Leg extension', 'مد الرجلين', 3, '12', 30)] },
    },
    nutrition: { trainingKcal: 2000, restKcal: 1800, proteinG: 120 },
  } },
  { id: 'omar', name: tx('Omar Khaled', 'عمر خالد'), first: tx('Omar', 'عمر'), plan: {
    days: {
      Saturday: { focus: tx('Legs', 'الأرجل'), exercises: [ex('Leg press', 'ضغط الأرجل', 4, '10', 160)] },
      Monday: { focus: tx('Push', 'دفع'), exercises: [ex('Overhead press', 'ضغط فوق الرأس', 4, '6', 45)] },
      Wednesday: { focus: tx('Pull', 'سحب'), exercises: [ex('Pull-up', 'عقلة', 4, '6', null)] },
    },
    nutrition: { trainingKcal: 2800, restKcal: 2500, proteinG: 160 },
  } },
  { id: 'lina', name: tx('Lina Hassan', 'لينا حسن'), first: tx('Lina', 'لينا'), plan: {
    days: {
      Sunday: { focus: tx('Upper body', 'الجزء العلوي'), exercises: [ex('Dumbbell press', 'ضغط بالدمبل', 3, '10', 14)] },
      Thursday: { focus: tx('Lower body', 'الجزء السفلي'), exercises: [ex('Leg extension', 'مد الرجلين', 3, '12', 25), ex('Romanian deadlift', 'رفعة رومانية', 3, '10', 40)] },
    },
    nutrition: { trainingKcal: 1900, restKcal: 1700, proteinG: 110 },
  } },
]

export interface SampleNote { id: string; label: Text; seconds: number; transcript: Text }

export const SAMPLE_NOTES: SampleNote[] = [
  { id: 'clear', label: tx('Sarah: deadlifts and calories', 'سارة: رفعة رومانية وسعرات'), seconds: 9,
    transcript: tx('Give Sarah four sets of Romanian deadlifts at 60 kilograms, and reduce her calorie target by 100 on rest days.',
      'أعطِ سارة أربع مجموعات رفعة رومانية بوزن 60 كيلو، وقلّل هدف السعرات بمقدار 100 في أيام الراحة.') },
  { id: 'swap', label: tx('Lina: swap on Thursday', 'لينا: تبديل يوم الخميس'), seconds: 7,
    transcript: tx('For Lina, swap leg extensions for Bulgarian split squats, three sets of ten, on Thursday.',
      'للينا، استبدل مد الرجلين بالبلغاري سبليت سكوات، ثلاث مجموعات من عشر تكرارات، يوم الخميس.') },
  { id: 'vague', label: tx('Omar: lunges and protein', 'عمر: لانجز وبروتين'), seconds: 5,
    transcript: tx('Add some lunges for Omar and bump his protein a bit.', 'أضف شوية لانجز لعمر وزوّد البروتين شوية.') },
]

export type Field = 'client' | 'exercise' | 'sets' | 'reps' | 'weight' | 'day' | 'amount' | 'days'

export type Instruction =
  | { kind: 'add-exercise'; exercise: string; sets: number | null; reps: string | null; weightKg: number | null; day: Weekday | null; missing: Field[] }
  | { kind: 'swap-exercise'; from: string; to: string; sets: number | null; reps: string | null; weightKg: number | null; day: Weekday | null; missing: Field[] }
  | { kind: 'nutrition'; target: 'calories' | 'protein'; change: number | null; direction: 1 | -1; appliesTo: 'rest' | 'training' | 'all' | null; missing: Field[] }

export type ReadingNote = 'no-client' | 'no-change' | 'vague'

export interface Reading {
  clientId: string | null
  instructions: Instruction[]
  /** What was not understood or not said, for the coach. */
  notes: ReadingNote[]
}

// ─── English ────────────────────────────────────────────────────────────────

const NUMBER_WORDS: Record<string, number> = {
  one: 1, two: 2, three: 3, four: 4, five: 5, six: 6, seven: 7, eight: 8, nine: 9, ten: 10,
  eleven: 11, twelve: 12, fifteen: 15, twenty: 20, fifty: 50, hundred: 100,
}
const num = (w: string | undefined): number | null => {
  if (!w) return null
  const n = Number(w.replace(/,/g, ''))
  return Number.isFinite(n) ? n : NUMBER_WORDS[w.toLowerCase()] ?? AR_NUMBERS[w] ?? null
}
const NUM = '(\\d[\\d,]*|one|two|three|four|five|six|seven|eight|nine|ten|eleven|twelve|fifteen|twenty|fifty|hundred)'

/** "romanian deadlifts" → "Romanian deadlift". */
function exerciseName(raw: string): string {
  let s = raw.trim().replace(/\s+/g, ' ').replace(/^(some|a few|the|her|his)\s+/i, '')
  if (/s$/i.test(s) && !/ss$/i.test(s)) s = s.slice(0, -1)
  return s.charAt(0).toUpperCase() + s.slice(1).toLowerCase()
}

function readEnglish(text: string): Omit<Reading, 'clientId' | 'notes'> {
  const instructions: Instruction[] = []
  const dm = text.match(/\b(saturday|sunday|monday|tuesday|wednesday|thursday|friday)\b/i)
  const day = dm ? (dm[1][0].toUpperCase() + dm[1].slice(1).toLowerCase()) as Weekday : null

  const swap = text.match(new RegExp(`swap ([a-z ]+?) for ([a-z -]+?)(?:,|\\.|$| on | at |\\s${NUM} sets)`, 'i'))
  const setsOf = text.match(new RegExp(`${NUM} sets? of ([a-z -]+?)(?: at (\\d+(?:\\.\\d+)?) ?(?:kilograms|kilos|kg))?(?:,|\\.|$| and | on )`, 'i'))
  const setsReps = text.match(new RegExp(`${NUM} sets? of ${NUM}\\b`, 'i'))
  const weight = text.match(/at (\d+(?:\.\d+)?) ?(?:kilograms|kilos|kg)/i)

  if (swap) {
    instructions.push(swapInstruction(exerciseName(swap[1]), exerciseName(swap[2]), setsReps?.[1], setsReps?.[2], weight?.[1], day))
  } else if (setsOf && !setsReps) {
    instructions.push(addInstruction(exerciseName(setsOf[2]), setsOf[1], setsOf[3], day, true))
  } else {
    const add = text.match(/\badd (?:some |a few )?([a-z -]+?)(?: for [a-z]+)?(?:,| and |\.|$)/i)
    if (add) instructions.push(addInstruction(exerciseName(add[1]), undefined, undefined, day, false))
  }

  const n = text.match(new RegExp(`(reduce|cut|lower|drop|increase|raise|bump|add)[a-z ]*?(calorie|protein)[a-z ]*?(?:by ${NUM}(?: ?(?:calories|kcal|grams|g))?)?(?: on (rest|training) days)?(?:,|\\.|$| and )`, 'i'))
  if (n) {
    instructions.push(nutritionInstruction(/reduce|cut|lower|drop/i.test(n[1]) ? -1 : 1, n[2].toLowerCase() === 'protein' ? 'protein' : 'calories',
      n[3], n[4] ? (n[4].toLowerCase() as 'rest' | 'training') : null))
  }
  return { instructions }
}

// ─── Arabic ─────────────────────────────────────────────────────────────────

const AR_NUMBERS: Record<string, number> = {
  'واحد': 1, 'واحدة': 1, 'اثنين': 2, 'اثنتين': 2, 'ثلاث': 3, 'ثلاثة': 3, 'أربع': 4, 'أربعة': 4, 'خمس': 5, 'خمسة': 5,
  'ست': 6, 'ستة': 6, 'سبع': 7, 'سبعة': 7, 'ثمان': 8, 'ثماني': 8, 'ثمانية': 8, 'تسع': 9, 'تسعة': 9, 'عشر': 10, 'عشرة': 10,
  'اثنا عشر': 12, 'اثني عشر': 12, 'خمسة عشر': 15, 'عشرين': 20, 'خمسين': 50, 'مئة': 100, 'مائة': 100, 'مية': 100,
}
const AR_NUM = `(\\d+|${Object.keys(AR_NUMBERS).sort((a, b) => b.length - a.length).join('|')})`
/** An Arabic-letter boundary (\b only knows ASCII letters). */
const B = '(?<![\\u0621-\\u064A])'
const E = '(?![\\u0621-\\u064A])'
const AR_DAYS: Record<string, Weekday> = {
  'السبت': 'Saturday', 'الأحد': 'Sunday', 'الاحد': 'Sunday', 'الإثنين': 'Monday', 'الاثنين': 'Monday', 'الثلاثاء': 'Tuesday',
  'الأربعاء': 'Wednesday', 'الاربعاء': 'Wednesday', 'الخميس': 'Thursday', 'الجمعة': 'Friday',
}

function readArabic(raw: string): Omit<Reading, 'clientId' | 'notes'> {
  // Drop diacritics so "قلّل" and "قلل" read the same.
  const text = raw.replace(/[ً-ْ]/g, '')
  const instructions: Instruction[] = []
  const dayWord = Object.keys(AR_DAYS).find(d => text.includes(d))
  const day = dayWord ? AR_DAYS[dayWord] : null
  const clean = (s: string) => s.trim().replace(/\s+/g, ' ')

  const swap = text.match(new RegExp(`(?:استبدل|بدل|غير)\\s+(.+?)\\s+بـ?(.+?)(?=،|\\.|$|\\s+${AR_NUM}\\s+مجموعات|\\s+يوم)`))
  const setsReps = text.match(new RegExp(`${B}${AR_NUM}${E}\\s+مجموعات\\s+(?:من\\s+)?${B}${AR_NUM}${E}\\s+(?:تكرارات|تكرار|عدات|عدة)`))
  const setsOf = text.match(new RegExp(`${B}${AR_NUM}${E}\\s+مجموعات\\s+(?:من\\s+)?(.+?)(?:\\s+(?:بوزن|على)\\s*(\\d+(?:\\.\\d+)?)\\s*(?:كيلو|كجم|كغ|كيلوجرام))?(?=،|\\.|$|\\s+و|\\s+يوم)`))
  const weight = text.match(/(?:بوزن|على)\s*(\d+(?:\.\d+)?)\s*(?:كيلو|كجم|كغ)/)

  if (swap) {
    instructions.push(swapInstruction(clean(swap[1]), clean(swap[2]), setsReps?.[1], setsReps?.[2], weight?.[1], day))
  } else if (setsOf && !setsReps) {
    instructions.push(addInstruction(clean(setsOf[2]), setsOf[1], setsOf[3], day, true))
  } else {
    const add = text.match(/(?:أضف|اضف|ضيف)\s+(?:شوية\s+|بعض\s+)?(.+?)(?:\s+ل\S+)?(?=،|\.|$|\s+و|\s+يوم)/)
    if (add) instructions.push(addInstruction(clean(add[1]), undefined, undefined, day, false))
  }

  const verb = text.match(/(قلل|خفض|انقص|نقص|زود|زد|ارفع)\s+[^،.]*?(سعرات|بروتين)([^،.]*)/)
  if (verb) {
    const rest = verb[3]
    const amount = rest.match(new RegExp(`${B}${AR_NUM}${E}`))
    const days = rest.match(/أيام\s+(?:ال)?(راحة|تمرين)/)
    instructions.push(nutritionInstruction(/قلل|خفض|انقص|نقص/.test(verb[1]) ? -1 : 1, verb[2] === 'بروتين' ? 'protein' : 'calories',
      amount?.[1], days ? (days[1] === 'راحة' ? 'rest' : 'training') : null))
  }
  return { instructions }
}

// ─── Shared ─────────────────────────────────────────────────────────────────

function addInstruction(exercise: string, sets: string | undefined, kg: string | undefined, day: Weekday | null, setsSaid: boolean): Instruction {
  const missing: Field[] = setsSaid ? ['reps'] : ['sets', 'reps']
  if (!day) missing.push('day')
  const weightKg = kg ? Number(kg) : null
  if (weightKg === null) missing.splice(missing.indexOf('reps') + 1, 0, 'weight')
  return { kind: 'add-exercise', exercise, sets: num(sets), reps: null, weightKg, day, missing: order(missing) }
}

function swapInstruction(from: string, to: string, sets: string | undefined, reps: string | undefined, kg: string | undefined, day: Weekday | null): Instruction {
  const s = num(sets), r = reps !== undefined ? num(reps) : null
  const missing: Field[] = []
  if (s === null) missing.push('sets')
  if (r === null) missing.push('reps')
  if (!day) missing.push('day')
  return { kind: 'swap-exercise', from, to, sets: s, reps: r === null ? null : String(r), weightKg: kg ? Number(kg) : null, day, missing }
}

function nutritionInstruction(direction: 1 | -1, target: 'calories' | 'protein', amount: string | undefined, appliesTo: 'rest' | 'training' | null): Instruction {
  const change = num(amount)
  const missing: Field[] = []
  if (change === null) missing.push('amount')
  if (!appliesTo) missing.push('days')
  return { kind: 'nutrition', target, change, direction, appliesTo, missing }
}

const FIELD_ORDER: Field[] = ['client', 'exercise', 'sets', 'reps', 'weight', 'day', 'amount', 'days']
const order = (fs: Field[]) => [...new Set(fs)].sort((a, b) => FIELD_ORDER.indexOf(a) - FIELD_ORDER.indexOf(b))

export function readTranscript(transcript: string, clients: DemoClient[] = VOICE_CLIENTS): Reading {
  const text = latinDigits(transcript.replace(/[“”]/g, '"'))
  const arabic = /[؀-ۿ]/.test(text)
  const named = clients.find(c => (arabic ? text.includes(c.first.ar) : new RegExp(`\\b${c.first.en}\\b`, 'i').test(text))) ?? null
  const { instructions } = arabic ? readArabic(text) : readEnglish(text)
  const notes: ReadingNote[] = []
  if (!named) notes.push('no-client')
  if (instructions.length === 0) notes.push('no-change')
  if (arabic ? /شوية|شويه|بعض|قليل/.test(text) : /\b(some|a bit|a little|a few)\b/i.test(text)) notes.push('vague')
  return { clientId: named?.id ?? null, instructions, notes }
}

/** Whether an instruction has what it needs to be applied. Reps and weight may stay open. */
export function canApply(i: Instruction): boolean {
  switch (i.kind) {
    case 'add-exercise': return !!i.exercise.trim() && i.sets !== null && i.day !== null
    case 'swap-exercise': return !!i.from.trim() && !!i.to.trim() && i.day !== null
    case 'nutrition': return i.change !== null && i.appliesTo !== null
  }
}

export type Change =
  | { kind: 'added'; day: Weekday; name: string; sets: number; weightKg: number | null }
  | { kind: 'swapped'; day: Weekday; from: string; to: string }
  | { kind: 'not-found'; day: Weekday; from: string }
  | { kind: 'nutrition'; target: 'calories' | 'protein'; delta: number; appliesTo: 'rest' | 'training' | 'all' }

const sameName = (a: Text, b: string) => [a.en, a.ar].some(x => x.toLowerCase() === b.trim().toLowerCase())

/** Applies instructions to a copy of the plan. Returns the plan and what changed. */
export function applyInstructions(plan: DemoPlan, list: Instruction[]): { plan: DemoPlan; changes: Change[] } {
  const next: DemoPlan = JSON.parse(JSON.stringify(plan))
  const changes: Change[] = []
  for (const i of list) {
    if (!canApply(i)) continue
    if (i.kind === 'add-exercise') {
      const d = next.days[i.day!] ?? (next.days[i.day!] = { focus: tx('Added day', 'يوم مضاف'), exercises: [] })
      d.exercises.push({ name: same(i.exercise.trim()), sets: i.sets!, reps: i.reps ? same(i.reps) : null, weightKg: i.weightKg })
      changes.push({ kind: 'added', day: i.day!, name: i.exercise.trim(), sets: i.sets!, weightKg: i.weightKg })
    } else if (i.kind === 'swap-exercise') {
      const d = next.days[i.day!]
      const k = d ? d.exercises.findIndex(e => sameName(e.name, i.from)) : -1
      if (!d || k < 0) { changes.push({ kind: 'not-found', day: i.day!, from: i.from }); continue }
      const old = d.exercises[k]
      d.exercises[k] = { name: same(i.to.trim()), sets: i.sets ?? old.sets, reps: i.reps ? same(i.reps) : old.reps, weightKg: i.weightKg }
      changes.push({ kind: 'swapped', day: i.day!, from: i.from, to: i.to })
    } else {
      const delta = i.change! * i.direction
      if (i.target === 'protein') next.nutrition.proteinG += delta
      else {
        if (i.appliesTo !== 'training') next.nutrition.restKcal += delta
        if (i.appliesTo !== 'rest') next.nutrition.trainingKcal += delta
      }
      changes.push({ kind: 'nutrition', target: i.target, delta, appliesTo: i.appliesTo! })
    }
  }
  return { plan: next, changes }
}

export interface VoicePlanSource {
  clients(): DemoClient[]
  samples(): SampleNote[]
  read(transcript: string): Reading
}

export const demoVoicePlanSource: VoicePlanSource = {
  clients: () => VOICE_CLIENTS,
  samples: () => SAMPLE_NOTES,
  read: t => readTranscript(t),
}
