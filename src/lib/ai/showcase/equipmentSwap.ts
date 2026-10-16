/**
 * Equipment swap: demo source and rules.
 *
 * Today the alternatives come from a fixed exercise list grouped by movement
 * pattern and ranked by shared target muscles. A real substitution service
 * replaces `demoEquipmentSwapSource`; the screen only uses the interface.
 */
import { tx, type Text } from './text.ts'

export type EquipmentId =
  | 'leg-press' | 'barbell-rack' | 'leg-extension' | 'standing-calf' | 'seated-calf'
  | 'hack-squat' | 'smith' | 'dumbbells' | 'bench' | 'cable' | 'kettlebell' | 'bodyweight'

export type EquipmentStatus = 'available' | 'occupied' | 'out-of-service'
export type MovementPattern = 'squat' | 'hinge' | 'knee-extension' | 'calf'
export type Level = 'beginner' | 'intermediate' | 'advanced'
export type Muscle = 'quads' | 'glutes' | 'hamstrings' | 'lower-back' | 'calves' | 'core'

export const MUSCLE: Record<Muscle, Text> = {
  quads: tx('Quads', 'الفخذ الأمامي'),
  glutes: tx('Glutes', 'الألوية'),
  hamstrings: tx('Hamstrings', 'الفخذ الخلفي'),
  'lower-back': tx('Lower back', 'أسفل الظهر'),
  calves: tx('Calves', 'السمانة'),
  core: tx('Core', 'عضلات الجذع'),
}

export interface Exercise {
  id: string
  name: Text
  equipment: EquipmentId[]
  muscles: Muscle[]
  pattern: MovementPattern
  sets: number
  reps: Text
  loadKg?: number
  level: Level
}

export interface WorkoutItem {
  slot: string
  exercise: Exercise
  /** Set once the slot has been swapped; undo puts it back. */
  original?: Exercise
}

export interface Workout { title: Text; items: WorkoutItem[] }

export interface Alternative {
  exercise: Exercise
  /** Target muscles shared with the exercise being replaced. */
  shared: Muscle[]
  why: Text
  limitation: Text
}

export interface EquipmentSwapSource {
  workout(): Workout
  equipmentNames(): Record<EquipmentId, Text>
  initialStatus(): Record<EquipmentId, EquipmentStatus>
  alternatives(original: Exercise, status: Record<EquipmentId, EquipmentStatus>, inWorkout: string[]): Alternative[]
}

const EQUIPMENT: Record<EquipmentId, Text> = {
  'leg-press': tx('Leg press', 'جهاز ضغط الأرجل'),
  'barbell-rack': tx('Barbell + rack', 'بار وحامل'),
  'leg-extension': tx('Leg extension', 'جهاز مد الرجلين'),
  'standing-calf': tx('Standing calf machine', 'جهاز السمانة وقوفاً'),
  'seated-calf': tx('Seated calf machine', 'جهاز السمانة جلوساً'),
  'hack-squat': tx('Hack squat', 'جهاز الهاك سكوات'),
  smith: tx('Smith machine', 'جهاز السميث'),
  dumbbells: tx('Dumbbells', 'دمبلز'),
  bench: tx('Flat bench', 'بنش مستوٍ'),
  cable: tx('Cable stack', 'جهاز الكابل'),
  kettlebell: tx('Kettlebell', 'كيتل بل'),
  bodyweight: tx('No equipment', 'بدون معدات'),
}

const reps = (n: string) => tx(n, n)
const each = (n: number) => tx(`${n} each leg`, `${n} لكل رجل`)

const WORKOUT: Exercise[] = [
  { id: 'leg-press', name: tx('Leg press', 'ضغط الأرجل'), equipment: ['leg-press'], muscles: ['quads', 'glutes'], pattern: 'squat',
    sets: 4, reps: reps('10'), loadKg: 140, level: 'beginner' },
  { id: 'rdl', name: tx('Romanian deadlift', 'الرفعة الرومانية'), equipment: ['barbell-rack'], muscles: ['hamstrings', 'glutes', 'lower-back'],
    pattern: 'hinge', sets: 3, reps: reps('8'), loadKg: 70, level: 'intermediate' },
  { id: 'leg-extension', name: tx('Leg extension', 'مد الرجلين'), equipment: ['leg-extension'], muscles: ['quads'], pattern: 'knee-extension',
    sets: 3, reps: reps('12'), loadKg: 45, level: 'beginner' },
  { id: 'standing-calf', name: tx('Standing calf raise', 'رفع السمانة وقوفاً'), equipment: ['standing-calf'], muscles: ['calves'], pattern: 'calf',
    sets: 3, reps: reps('15'), loadKg: 60, level: 'beginner' },
]

interface Candidate extends Exercise { why: Text; limitation: Text }

const CANDIDATES: Candidate[] = [
  // squat pattern (replaces the leg press)
  { id: 'hack-squat', name: tx('Hack squat', 'هاك سكوات'), equipment: ['hack-squat'], muscles: ['quads', 'glutes'], pattern: 'squat',
    sets: 4, reps: reps('10'), level: 'beginner',
    why: tx('Same machine-guided knee and hip bend, back supported, easy to load progressively.',
      'نفس ثني الركبة والورك بمسار ثابت، والظهر مسنود، وسهل زيادة الوزن تدريجياً.'),
    limitation: tx('Loads are not interchangeable with the leg press; start lighter and find your working weight.',
      'الأوزان لا تساوي أوزان ضغط الأرجل؛ ابدأ بوزن أخف حتى تجد وزن التمرين.') },
  { id: 'goblet-squat', name: tx('Goblet squat', 'جوبلت سكوات'), equipment: ['dumbbells'], muscles: ['quads', 'glutes', 'core'], pattern: 'squat',
    sets: 4, reps: reps('12'), level: 'beginner',
    why: tx('Trains the same muscles with one dumbbell, which are rarely all taken.',
      'يمرّن نفس العضلات بدمبل واحد، ونادراً ما تكون كل الدمبلز مشغولة.'),
    limitation: tx('Limited by how heavy a dumbbell you can hold; add reps instead of weight.',
      'محدود بأثقل دمبل تستطيع حمله؛ زد التكرارات بدل الوزن.') },
  { id: 'smith-squat', name: tx('Smith machine squat', 'سكوات على السميث'), equipment: ['smith'], muscles: ['quads', 'glutes'], pattern: 'squat',
    sets: 4, reps: reps('10'), level: 'intermediate',
    why: tx('Heavy, fixed-path squat close to the leg press stimulus.', 'سكوات ثقيل بمسار ثابت، قريب من تأثير ضغط الأرجل.'),
    limitation: tx('Fixed bar path; set your feet slightly forward and keep the depth you can control.',
      'مسار البار ثابت؛ ضع قدميك للأمام قليلاً والتزم بالعمق الذي تتحكم فيه.') },
  { id: 'split-squat', name: tx('Bulgarian split squat', 'البلغاري سبليت سكوات'), equipment: ['dumbbells', 'bench'], muscles: ['quads', 'glutes'],
    pattern: 'squat', sets: 3, reps: each(10), level: 'intermediate',
    why: tx('One leg at a time, high quad and glute demand with light weights.', 'رجل واحدة كل مرة، جهد عالٍ على الفخذ والألوية بأوزان خفيفة.'),
    limitation: tx('Balance takes a set to settle; total session time goes up.', 'التوازن يحتاج مجموعة ليستقر؛ ووقت الحصة يزيد.') },
  { id: 'back-squat', name: tx('Barbell back squat', 'سكوات بالبار'), equipment: ['barbell-rack'], muscles: ['quads', 'glutes', 'core'],
    pattern: 'squat', sets: 4, reps: reps('8'), level: 'advanced',
    why: tx('The free-weight version of the same pattern.', 'نسخة الأوزان الحرة من نفس الحركة.'),
    limitation: tx('Technically demanding and shares the rack with your Romanian deadlifts.',
      'يحتاج تقنية جيدة ويشارك الحامل مع تمرين الرفعة الرومانية.') },
  // hinge
  { id: 'db-rdl', name: tx('Dumbbell Romanian deadlift', 'الرفعة الرومانية بالدمبل'), equipment: ['dumbbells'],
    muscles: ['hamstrings', 'glutes', 'lower-back'], pattern: 'hinge', sets: 3, reps: reps('10'), level: 'beginner',
    why: tx('Same hip hinge and hamstring stretch, no rack needed.', 'نفس ثني الورك وإطالة الفخذ الخلفي، بدون حامل.'),
    limitation: tx('Heaviest dumbbells may cap the load.', 'قد تحدّ أثقل الدمبلز من الوزن.') },
  { id: 'cable-pull-through', name: tx('Cable pull-through', 'سحب الكابل بين الرجلين'), equipment: ['cable'], muscles: ['glutes', 'hamstrings'],
    pattern: 'hinge', sets: 3, reps: reps('12'), level: 'beginner',
    why: tx('Hinge pattern with constant cable tension, easy on the lower back.', 'حركة ثني الورك مع شد مستمر من الكابل، ومريحة لأسفل الظهر.'),
    limitation: tx('Less hamstring stretch at the bottom than a Romanian deadlift.', 'إطالة أقل للفخذ الخلفي من الرفعة الرومانية.') },
  { id: 'kb-deadlift', name: tx('Kettlebell deadlift', 'ديدلفت بالكيتل بل'), equipment: ['kettlebell'], muscles: ['glutes', 'hamstrings', 'lower-back'],
    pattern: 'hinge', sets: 3, reps: reps('12'), level: 'beginner',
    why: tx('Simple hinge with one bell.', 'ثني ورك بسيط بكيتل بل واحد.'),
    limitation: tx('Lighter than your barbell load; slow the lowering phase.', 'أخف من وزن البار؛ أبطئ مرحلة النزول.') },
  // knee extension
  { id: 'cable-extension', name: tx('Cable leg extension', 'مد الرجل بالكابل'), equipment: ['cable', 'bench'], muscles: ['quads'], pattern: 'knee-extension',
    sets: 3, reps: each(12), level: 'intermediate',
    why: tx('Isolates the quads like the machine, using an ankle strap.', 'يعزل الفخذ الأمامي مثل الجهاز باستخدام حزام الكاحل.'),
    limitation: tx('Set-up takes a minute; one leg at a time.', 'التجهيز يأخذ دقيقة؛ ورجل واحدة كل مرة.') },
  { id: 'reverse-nordic', name: tx('Reverse Nordic', 'ريفرس نورديك'), equipment: ['bodyweight'], muscles: ['quads'], pattern: 'knee-extension',
    sets: 3, reps: reps('8'), level: 'advanced',
    why: tx('Quad isolation with no equipment.', 'عزل للفخذ الأمامي بدون معدات.'),
    limitation: tx('Demanding on the knees; shorten the range if needed.', 'مجهد للركبتين؛ قلّل المدى إذا لزم.') },
  { id: 'sissy-squat', name: tx('Assisted sissy squat', 'سيسي سكوات بمساعدة'), equipment: ['bodyweight'], muscles: ['quads'], pattern: 'knee-extension',
    sets: 3, reps: reps('12'), level: 'intermediate',
    why: tx('Bodyweight quad isolation, holding a rack for balance.', 'عزل للفخذ الأمامي بوزن الجسم مع الإمساك بالحامل للتوازن.'),
    limitation: tx('Hard to add load.', 'صعب إضافة وزن.') },
  // calf
  { id: 'seated-calf', name: tx('Seated calf raise', 'رفع السمانة جلوساً'), equipment: ['seated-calf'], muscles: ['calves'], pattern: 'calf',
    sets: 3, reps: reps('15'), level: 'beginner',
    why: tx('Calf work on a different machine.', 'تمرين سمانة على جهاز آخر.'),
    limitation: tx('Bent knee shifts the work toward the soleus.', 'ثني الركبة ينقل الجهد إلى العضلة النعلية.') },
  { id: 'smith-calf', name: tx('Smith machine calf raise', 'رفع السمانة على السميث'), equipment: ['smith'], muscles: ['calves'], pattern: 'calf',
    sets: 3, reps: reps('15'), level: 'beginner',
    why: tx('Straight-leg calf raise like the standing machine.', 'رفع سمانة بالرجل مفرودة مثل الجهاز الواقف.'),
    limitation: tx('Needs a step under the bar.', 'يحتاج درجة تحت البار.') },
  { id: 'press-calf', name: tx('Leg press calf press', 'السمانة على ضغط الأرجل'), equipment: ['leg-press'], muscles: ['calves'], pattern: 'calf',
    sets: 3, reps: reps('15'), level: 'beginner',
    why: tx('Straight-leg calf work on the leg press.', 'تمرين سمانة بالرجل مفرودة على جهاز ضغط الأرجل.'),
    limitation: tx('Uses the leg press.', 'يستخدم جهاز ضغط الأرجل.') },
  { id: 'db-calf', name: tx('Single-leg dumbbell calf raise', 'رفع السمانة برجل واحدة ودمبل'), equipment: ['dumbbells'], muscles: ['calves'], pattern: 'calf',
    sets: 3, reps: each(12), level: 'beginner',
    why: tx('Straight-leg calf work with one dumbbell and a step.', 'سمانة بالرجل مفرودة بدمبل واحد ودرجة.'),
    limitation: tx('Lighter load; slow the reps.', 'وزن أخف؛ أبطئ التكرارات.') },
]

const LEVEL_ORDER: Level[] = ['beginner', 'intermediate', 'advanced']

export function usable(ex: Exercise, status: Record<EquipmentId, EquipmentStatus>): boolean {
  return ex.equipment.every(e => status[e] === 'available')
}

/**
 * Same movement pattern, every piece of equipment available, not already in
 * the workout. Ranked by shared target muscles, then the easier option, then
 * the list order (stable, so a demo repeats exactly).
 */
export function rankAlternatives(original: Exercise, status: Record<EquipmentId, EquipmentStatus>, inWorkout: string[]): Alternative[] {
  return CANDIDATES
    .map((c, order) => ({ c, order, shared: c.muscles.filter(m => original.muscles.includes(m)) }))
    .filter(x => x.c.pattern === original.pattern && x.c.id !== original.id && !inWorkout.includes(x.c.id)
      && usable(x.c, status) && x.shared.length > 0)
    .sort((a, b) => b.shared.length - a.shared.length
      || LEVEL_ORDER.indexOf(a.c.level) - LEVEL_ORDER.indexOf(b.c.level)
      || a.order - b.order)
    .map(({ c, shared }) => {
      const { why, limitation, ...exercise } = c
      return { exercise, shared, why, limitation }
    })
}

export const demoEquipmentSwapSource: EquipmentSwapSource = {
  workout: () => ({ title: tx('Lower body strength', 'قوة الجزء السفلي'), items: WORKOUT.map(e => ({ slot: e.id, exercise: e })) }),
  equipmentNames: () => EQUIPMENT,
  initialStatus: () => {
    const s = Object.fromEntries(Object.keys(EQUIPMENT).map(k => [k, 'available'])) as Record<EquipmentId, EquipmentStatus>
    s['leg-press'] = 'occupied'
    return s
  },
  alternatives: rankAlternatives,
}

export function applySwap(w: Workout, slot: string, replacement: Exercise): Workout {
  return {
    ...w,
    items: w.items.map(it => it.slot === slot
      ? { slot, exercise: replacement, original: it.original ?? it.exercise }
      : it),
  }
}

export function undoSwap(w: Workout, slot: string): Workout {
  return {
    ...w,
    items: w.items.map(it => it.slot === slot && it.original ? { slot, exercise: it.original } : it),
  }
}

/** Equipment the workout needs as it now stands, in workout order, no repeats. */
export function requiredEquipment(w: Workout): EquipmentId[] {
  return [...new Set(w.items.flatMap(it => it.exercise.equipment))]
}

/** Slots whose current exercise cannot be done with the equipment as marked. */
export function blockedSlots(w: Workout, status: Record<EquipmentId, EquipmentStatus>): string[] {
  return w.items.filter(it => !usable(it.exercise, status)).map(it => it.slot)
}
