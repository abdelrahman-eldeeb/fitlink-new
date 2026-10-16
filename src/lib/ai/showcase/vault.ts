/**
 * Progress vault — demo training history across three fictional gyms, and the
 * comparability rules the screen shows.
 *
 * The same number on two machines is NOT the same load: a different machine's
 * cam, pulley ratio or sled weight changes what the kilograms mean. These
 * rules only say whether two records can be compared; they never convert one
 * into the other. The single illustrative factor below is labelled simulated
 * everywhere it appears. A real normalisation service would fill
 * `normalizedKg` later.
 */
import { tx, type Text } from './text.ts'

export type EquipmentKind = 'free-weight' | 'plate-loaded' | 'selectorized' | 'smith' | 'cable'
export type Category = 'strength' | 'hypertrophy'

export interface VaultGym { id: string; name: Text; area: Text; from: string; to: string | null }

export interface VaultEquipment { brand: string; model: Text; kind: EquipmentKind }

export interface TrainingRecord {
  id: string
  date: string
  gymId: string
  exercise: Text
  /** Records in one group train the same movement. */
  group: string
  equipment: VaultEquipment
  sets: number
  reps: number
  loadKg: number
  category: Category
  /** Filled by a real normalisation service later. Always null in the demo. */
  normalizedKg: number | null
}

export type Comparability = 'direct' | 'limited' | 'not-comparable'

export interface ComparisonResult {
  status: Comparability
  reasons: Text[]
  /** Simulated, illustrative only; null unless the demo has one for this pair. */
  illustrativeFactor: number | null
}

export const DEMO_TODAY = '2026-10-13'

export const VAULT_GYMS: VaultGym[] = [
  { id: 'harbor', name: tx('Harbor Strength Club', 'هاربور سترينث كلوب'), area: tx('Smouha', 'سموحة'), from: '2026-01-05', to: '2026-05-28' },
  { id: 'corniche', name: tx('Corniche Fitness', 'كورنيش فيتنس'), area: tx('Stanley', 'ستانلي'), from: '2026-06-02', to: '2026-08-30' },
  { id: 'pulse', name: tx('Pulse Athletic', 'بالس أثلتيك'), area: tx('Gleem', 'جليم'), from: '2026-09-01', to: null },
]

const BAR: VaultEquipment = { brand: 'Any', model: tx('Olympic barbell, 20 kg', 'بار أولمبي، 20 كجم'), kind: 'free-weight' }
const DB: VaultEquipment = { brand: 'Any', model: tx('Dumbbells', 'دمبلز'), kind: 'free-weight' }
const LP_PLATE: VaultEquipment = { brand: 'Ironline', model: tx('Plate-loaded leg press 45°', 'ضغط أرجل بالأقراص 45°'), kind: 'plate-loaded' }
const LP_STACK: VaultEquipment = { brand: 'Kinetix', model: tx('Selectorized leg press', 'ضغط أرجل بالمسمار'), kind: 'selectorized' }
const LP_PLATE_2: VaultEquipment = { brand: 'Atlas Pro', model: tx('Plate-loaded leg press 45°', 'ضغط أرجل بالأقراص 45°'), kind: 'plate-loaded' }
const ROW_STACK: VaultEquipment = { brand: 'Kinetix', model: tx('Seated row', 'تجديف جالس'), kind: 'selectorized' }
const ROW_CABLE: VaultEquipment = { brand: 'Atlas Pro', model: tx('Low cable row', 'تجديف كابل منخفض'), kind: 'cable' }
const SMITH: VaultEquipment = { brand: 'Ironline', model: tx('Smith machine', 'جهاز السميث'), kind: 'smith' }

const EX: Record<string, Text> = {
  'Back squat': tx('Back squat', 'سكوات خلفي'),
  'Smith machine squat': tx('Smith machine squat', 'سكوات على السميث'),
  'Leg press': tx('Leg press', 'ضغط الأرجل'),
  'Bench press': tx('Bench press', 'بنش برس'),
  'Seated row': tx('Seated row', 'تجديف جالس'),
  'Low cable row': tx('Low cable row', 'تجديف كابل منخفض'),
  'Dumbbell row': tx('Dumbbell row', 'تجديف بالدمبل'),
}

let n = 0
const r = (date: string, gymId: string, exercise: string, group: string, equipment: VaultEquipment,
  sets: number, reps: number, loadKg: number, category: Category = 'strength'): TrainingRecord =>
  ({ id: `r${++n}`, date, gymId, exercise: EX[exercise], group, equipment, sets, reps, loadKg, category, normalizedKg: null })

export const VAULT_RECORDS: TrainingRecord[] = [
  r('2026-01-12', 'harbor', 'Back squat', 'squat', BAR, 4, 6, 80),
  r('2026-02-16', 'harbor', 'Back squat', 'squat', BAR, 4, 6, 87.5),
  r('2026-03-23', 'harbor', 'Back squat', 'squat', BAR, 4, 5, 95),
  r('2026-05-04', 'harbor', 'Back squat', 'squat', BAR, 3, 5, 100),
  r('2026-06-15', 'corniche', 'Back squat', 'squat', BAR, 4, 5, 97.5),
  r('2026-07-27', 'corniche', 'Back squat', 'squat', BAR, 3, 5, 102.5),
  r('2026-08-24', 'corniche', 'Smith machine squat', 'squat', SMITH, 4, 8, 90, 'hypertrophy'),
  r('2026-09-14', 'pulse', 'Back squat', 'squat', BAR, 3, 5, 105),
  r('2026-10-05', 'pulse', 'Back squat', 'squat', BAR, 3, 4, 110),
  r('2026-01-19', 'harbor', 'Leg press', 'leg-press', LP_PLATE, 4, 10, 160, 'hypertrophy'),
  r('2026-03-02', 'harbor', 'Leg press', 'leg-press', LP_PLATE, 4, 10, 180, 'hypertrophy'),
  r('2026-05-11', 'harbor', 'Leg press', 'leg-press', LP_PLATE, 4, 10, 200, 'hypertrophy'),
  r('2026-06-22', 'corniche', 'Leg press', 'leg-press', LP_STACK, 4, 10, 120, 'hypertrophy'),
  r('2026-08-10', 'corniche', 'Leg press', 'leg-press', LP_STACK, 4, 10, 135, 'hypertrophy'),
  r('2026-09-21', 'pulse', 'Leg press', 'leg-press', LP_PLATE_2, 4, 10, 190, 'hypertrophy'),
  r('2026-10-08', 'pulse', 'Leg press', 'leg-press', LP_PLATE_2, 4, 10, 205, 'hypertrophy'),
  r('2026-01-26', 'harbor', 'Bench press', 'bench', BAR, 4, 6, 60),
  r('2026-04-06', 'harbor', 'Bench press', 'bench', BAR, 4, 5, 67.5),
  r('2026-07-06', 'corniche', 'Bench press', 'bench', BAR, 4, 5, 70),
  r('2026-09-28', 'pulse', 'Bench press', 'bench', BAR, 3, 5, 72.5),
  r('2026-02-09', 'harbor', 'Seated row', 'row', ROW_STACK, 3, 12, 55, 'hypertrophy'),
  r('2026-04-20', 'harbor', 'Seated row', 'row', ROW_STACK, 3, 12, 62, 'hypertrophy'),
  r('2026-07-13', 'corniche', 'Low cable row', 'row', ROW_CABLE, 3, 12, 50, 'hypertrophy'),
  r('2026-09-07', 'pulse', 'Dumbbell row', 'row', DB, 3, 10, 32, 'hypertrophy'),
]

export const GROUP_LABEL: Record<string, Text> = {
  squat: tx('Squat', 'سكوات'), 'leg-press': tx('Leg press', 'ضغط الأرجل'), bench: tx('Bench press', 'بنش برس'), row: tx('Row', 'تجديف'),
}

export const volume = (rec: TrainingRecord) => rec.sets * rec.reps * rec.loadKg
/** Epley estimate, shown only for free weights where kilograms mean the same thing everywhere. */
export const estimatedMax = (rec: TrainingRecord) => Math.round(rec.loadKg * (1 + rec.reps / 30) * 2) / 2

const machineKey = (e: VaultEquipment) => `${e.brand}|${e.model.en}`

/**
 * Personal records are only claimed between records that can be compared
 * directly: the same exercise on free weights, or the same machine model.
 */
export function personalRecords(records: TrainingRecord[]): Set<string> {
  const best = new Map<string, TrainingRecord>()
  for (const rec of [...records].sort((a, b) => a.date.localeCompare(b.date))) {
    const key = rec.equipment.kind === 'free-weight' ? `${rec.exercise.en}|free` : `${rec.exercise.en}|${machineKey(rec.equipment)}`
    const prev = best.get(key)
    const score = rec.equipment.kind === 'free-weight' ? estimatedMax(rec) : rec.loadKg
    const prevScore = prev ? (prev.equipment.kind === 'free-weight' ? estimatedMax(prev) : prev.loadKg) : -1
    if (score > prevScore) best.set(key, rec)
  }
  return new Set([...best.values()].map(x => x.id))
}

export function compareRecords(a: TrainingRecord, b: TrainingRecord): ComparisonResult {
  if (a.group !== b.group) {
    return { status: 'not-comparable', illustrativeFactor: null,
      reasons: [tx(`${a.exercise.en} and ${b.exercise.en} train different movements, so their loads say nothing about each other.`,
        `${a.exercise.ar} و${b.exercise.ar} حركتان مختلفتان، فلا يدل وزن أحدهما على الآخر.`)] }
  }
  const ea = a.equipment, eb = b.equipment
  if (ea.kind === 'free-weight' && eb.kind === 'free-weight' && a.exercise.en === b.exercise.en) {
    return { status: 'direct', illustrativeFactor: null,
      reasons: [tx('Both on free weights: a kilogram on the bar is the same at every gym.', 'كلاهما بأوزان حرة: الكيلو على البار هو نفسه في كل جيم.'),
        a.gymId !== b.gymId ? tx('Different gyms do not matter here.', 'اختلاف الجيم لا يهم هنا.') : tx('Same gym.', 'نفس الجيم.')] }
  }
  if (ea.kind !== 'free-weight' && machineKey(ea) === machineKey(eb)) {
    return { status: 'direct', illustrativeFactor: null,
      reasons: [tx('Same machine brand and model, so the stack or plates load it the same way.', 'نفس الماركة والطراز، فالأوزان تعمل عليه بنفس الطريقة.')] }
  }
  const reasons: Text[] = []
  if (ea.kind !== eb.kind) {
    reasons.push(tx(`${KIND[ea.kind].en} vs ${KIND[eb.kind].en}: the load reaches the muscle through a different mechanism.`,
      `${KIND[ea.kind].ar} مقابل ${KIND[eb.kind].ar}: يصل الحمل إلى العضلة بآلية مختلفة.`))
  }
  if (ea.brand !== eb.brand || ea.model.en !== eb.model.en) {
    reasons.push(tx('Different machines: cam shape, pulley ratio and sled or carriage weight differ, so the same number is not the same physical resistance.',
      'أجهزة مختلفة: شكل الكامة ونسبة البكرات ووزن العربة تختلف، فنفس الرقم ليس نفس المقاومة الفعلية.'))
  }
  if (a.exercise.en !== b.exercise.en) {
    reasons.push(tx(`${a.exercise.en} and ${b.exercise.en} are variations of the same movement, not the same exercise.`,
      `${a.exercise.ar} و${b.exercise.ar} صورتان لنفس الحركة، وليستا نفس التمرين.`))
  }
  reasons.push(tx('Trends on each machine are meaningful; the gap in kilograms between machines is not.', 'التطور على كل جهاز له معنى؛ أما فرق الكيلوجرامات بين الأجهزة فلا.'))
  // One illustrative factor, for the leg press pair only, so the screen can show where a real one would go.
  const legPressPair = a.group === 'leg-press' && ea.kind !== eb.kind
  return { status: 'limited', reasons, illustrativeFactor: legPressPair ? 0.6 : null }
}

export const KIND: Record<EquipmentKind, Text> = {
  'free-weight': tx('Free weight', 'وزن حر'), 'plate-loaded': tx('Plate-loaded machine', 'جهاز بالأقراص'),
  selectorized: tx('Pin-stack machine', 'جهاز بالمسمار'), smith: tx('Smith machine', 'جهاز السميث'), cable: tx('Cable', 'كابل'),
}

export interface VaultFilters {
  gym: string | 'all'
  group: string | 'all'
  brand: string | 'all'
  range: 'all' | '90d' | '30d'
  category: Category | 'all'
}

function daysBetween(a: string, b: string) {
  return Math.round((Date.parse(b) - Date.parse(a)) / 86_400_000)
}

export function filterRecords(records: TrainingRecord[], f: VaultFilters): TrainingRecord[] {
  return records
    .filter(x => f.gym === 'all' || x.gymId === f.gym)
    .filter(x => f.group === 'all' || x.group === f.group)
    .filter(x => f.brand === 'all' || x.equipment.brand === f.brand)
    .filter(x => f.category === 'all' || x.category === f.category)
    .filter(x => f.range === 'all' || daysBetween(x.date, DEMO_TODAY) <= (f.range === '90d' ? 90 : 30))
    .sort((a, b) => b.date.localeCompare(a.date))
}

export const BRANDS = [...new Set(VAULT_RECORDS.map(x => x.equipment.brand))]

export interface VaultSource {
  gyms(): VaultGym[]
  records(): TrainingRecord[]
  compare(a: TrainingRecord, b: TrainingRecord): ComparisonResult
}

export const demoVaultSource: VaultSource = {
  gyms: () => VAULT_GYMS,
  records: () => VAULT_RECORDS,
  compare: compareRecords,
}
