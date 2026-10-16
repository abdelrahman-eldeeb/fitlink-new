/**
 * Video form review — sample clips and illustrative review notes.
 *
 * There is no real video in the demo: the clip is a drawn figure animated by
 * time, so playback, seeking and markers behave as they will on a real
 * upload. The notes are fixed review prompts for the coach to check, not the
 * output of any analysis, and never an injury or safety judgement.
 */
import { tx, type Text } from './text.ts'

export type LiftKind = 'hinge' | 'squat' | 'press'

export interface ReviewNote {
  id: string
  at: number
  title: Text
  detail: Text
  area: 'position' | 'bar-path' | 'tempo' | 'range'
}

export interface SampleClip {
  id: string
  exercise: Text
  kind: LiftKind
  seconds: number
  reps: number
  notes: ReviewNote[]
}

export interface FormClient { id: string; name: Text; clips: string[] }

const note = (id: string, at: number, area: ReviewNote['area'], en: string, ar: string, den: string, dar: string): ReviewNote =>
  ({ id, at, area, title: tx(en, ar), detail: tx(den, dar) })

export const CLIPS: SampleClip[] = [
  { id: 'rdl', exercise: tx('Romanian deadlift', 'رفعة رومانية'), kind: 'hinge', seconds: 15, reps: 4, notes: [
    note('n1', 4, 'position', 'Review trunk position', 'راجع وضع الجذع',
      'Check whether the back angle stays the same through the lowering phase.', 'تحقق إن كانت زاوية الظهر ثابتة أثناء النزول.'),
    note('n2', 8, 'bar-path', 'Check bar path consistency', 'تحقق من ثبات مسار البار',
      'Compare how close the bar stays to the legs on this rep and the first.', 'قارن قرب البار من الرجلين في هذا التكرار والتكرار الأول.'),
    note('n3', 12, 'tempo', 'Review the final repetition', 'راجع التكرار الأخير',
      'Last rep under fatigue: compare depth and tempo with rep one.', 'آخر تكرار مع التعب: قارن العمق والإيقاع بالتكرار الأول.'),
  ] },
  { id: 'squat', exercise: tx('Back squat', 'سكوات خلفي'), kind: 'squat', seconds: 15, reps: 4, notes: [
    note('n1', 3, 'range', 'Review depth', 'راجع العمق',
      'Check where the hip crease finishes relative to the knee.', 'تحقق من مكان ثنية الورك بالنسبة للركبة في الأسفل.'),
    note('n2', 7, 'position', 'Check knee tracking', 'تحقق من اتجاه الركبتين',
      'From this angle, look at whether the knees follow the toes.', 'من هذه الزاوية، انظر إن كانت الركبتان تتبعان أصابع القدم.'),
    note('n3', 13, 'tempo', 'Review the ascent tempo', 'راجع إيقاع الصعود',
      'Compare the speed out of the bottom with the earlier reps.', 'قارن سرعة الخروج من الأسفل بالتكرارات السابقة.'),
  ] },
  { id: 'press', exercise: tx('Overhead press', 'ضغط فوق الرأس'), kind: 'press', seconds: 12, reps: 4, notes: [
    note('n1', 2, 'position', 'Check the start position', 'تحقق من وضع البداية',
      'Bar height and elbow position at the start of the press.', 'ارتفاع البار ووضع المرفقين في بداية الضغط.'),
    note('n2', 6, 'bar-path', 'Review bar path', 'راجع مسار البار',
      'Check whether the bar travels in a straight vertical line.', 'تحقق إن كان البار يتحرك في خط رأسي مستقيم.'),
    note('n3', 10, 'range', 'Review lockout', 'راجع الإقفال',
      'Compare the finish position overhead with the first rep.', 'قارن وضع النهاية فوق الرأس بالتكرار الأول.'),
  ] },
]

export const FORM_CLIENTS: FormClient[] = [
  { id: 'sarah', name: tx('Sarah Mostafa', 'سارة مصطفى'), clips: ['rdl', 'squat'] },
  { id: 'omar', name: tx('Omar Khaled', 'عمر خالد'), clips: ['squat', 'press'] },
  { id: 'lina', name: tx('Lina Hassan', 'لينا حسن'), clips: ['rdl', 'press'] },
]

/** 0 at the top of a rep, 1 at the bottom (or the overhead end of a press). */
export function depthAt(clip: SampleClip, t: number): number {
  const period = clip.seconds / clip.reps
  const phase = (t % period) / period
  return (1 - Math.cos(phase * 2 * Math.PI)) / 2
}

export function formatTime(t: number): string {
  const s = Math.floor(t)
  return `00:${String(s).padStart(2, '0')}`
}

/** Builds the message the client would see, in timestamp order. */
export function composeFeedback(clip: SampleClip, perNote: Record<string, string>, summary: string): string {
  const lines = clip.notes
    .filter(n => (perNote[n.id] ?? '').trim())
    .map(n => `${formatTime(n.at)}: ${perNote[n.id].trim()}`)
  return [summary.trim(), ...lines].filter(Boolean).join('\n')
}

export interface FormAuditSource {
  clients(): FormClient[]
  clip(id: string): SampleClip
}

export const demoFormAuditSource: FormAuditSource = {
  clients: () => FORM_CLIENTS,
  clip: id => CLIPS.find(c => c.id === id) ?? CLIPS[0],
}
