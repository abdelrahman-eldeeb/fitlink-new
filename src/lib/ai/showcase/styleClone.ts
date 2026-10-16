/**
 * Reply in your style: a coach's style profile and template composition.
 *
 * Drafts are assembled from fixed sentence templates chosen by the traits,
 * in the app's language, so changing a trait visibly changes the draft and
 * the same settings always give the same draft. No model is trained on the
 * coach. A real drafting service replaces `composeDraft` later; the profile
 * and review screen stay.
 */
import { tx, type Lang, type Text } from './text.ts'

export type Tone = 'warm' | 'direct' | 'upbeat'
export type Length = 'short' | 'medium' | 'detailed'
export type FeedbackStyle = 'reassure-first' | 'straight' | 'question-first'
export type Philosophy = 'consistency' | 'progressive' | 'habits'
export type NutritionStyle = 'flexible' | 'structured' | 'only-if-asked'
export type Encouragement = 'celebrate' | 'calm' | 'challenge'

export interface StyleProfile {
  tone: Tone
  length: Length
  feedback: FeedbackStyle
  philosophy: Philosophy
  nutrition: NutritionStyle
  encouragement: Encouragement
  /** Comma-separated in the editor. */
  preferred: string[]
  avoid: string[]
}

export type QuestionId = 'missed' | 'replace' | 'consistency' | 'next-session'

export const QUESTIONS: { id: QuestionId; text: Text }[] = [
  { id: 'missed', text: tx('I missed a workout. What should I do?', 'فاتني تمرين. ماذا أفعل؟') },
  { id: 'replace', text: tx('Can I replace this exercise?', 'هل يمكنني استبدال هذا التمرين؟') },
  { id: 'consistency', text: tx('I\'m struggling to stay consistent.', 'أجد صعوبة في الاستمرار.') },
  { id: 'next-session', text: tx('How should I approach my next session?', 'كيف أتعامل مع حصتي القادمة؟') },
]

const OPENERS: Record<Tone, Text[]> = {
  warm: [tx('Thanks for telling me, that is completely normal.', 'شكراً لأنك أخبرتني، هذا طبيعي تماماً.'),
    tx('Good question, and thanks for checking in.', 'سؤال جيد، وشكراً لسؤالك.')],
  direct: [tx('Here is what to do.', 'إليك ما تفعله.'), tx('Simple answer:', 'الإجابة ببساطة:')],
  upbeat: [tx('Love that you asked!', 'رائع أنك سألت!'), tx('Great question, let us sort it.', 'سؤال ممتاز، دعنا نحلّه.')],
}

const QUESTION_FIRST: Record<QuestionId, Text> = {
  missed: tx('Was it time, energy or something else that got in the way?', 'هل كان السبب الوقت أم الطاقة أم شيئاً آخر؟'),
  replace: tx('Which exercise, and is it the equipment or how it feels?', 'أي تمرين، وهل المشكلة في الجهاز أم في الإحساس به؟'),
  consistency: tx('What usually gets in the way: time, energy or motivation?', 'ما الذي يعيقك عادةً: الوقت أم الطاقة أم الحماس؟'),
  'next-session': tx('How did your last session feel, on a scale of 1 to 10?', 'كيف كانت حصتك الأخيرة من 1 إلى 10؟'),
}

const CORE: Record<QuestionId, Record<Philosophy, Text[]>> = {
  missed: {
    consistency: [tx('Do not try to make it up by doubling the next session.', 'لا تحاول تعويضه بمضاعفة الحصة القادمة.'),
      tx('Pick up the plan from the next scheduled day; the week still counts.', 'أكمل الخطة من اليوم المحدد التالي؛ الأسبوع ما زال محسوباً.')],
    progressive: [tx('Move the missed session to your next free day and push the rest back one day.', 'انقل الحصة الفائتة إلى أقرب يوم فراغ وأخّر الباقي يوماً.'),
      tx('Keep the same weights; we progress when the full week is done.', 'حافظ على نفس الأوزان؛ نتقدم عندما يكتمل الأسبوع.')],
    habits: [tx('One missed day does not change anything.', 'يوم واحد فائت لا يغيّر شيئاً.'),
      tx('If you can, a 10-minute walk today keeps the habit alive.', 'إن استطعت، مشي 10 دقائق اليوم يحافظ على العادة.')],
  },
  replace: {
    consistency: [tx('Yes. Choose something that trains the same muscles and that you can do every week.', 'نعم. اختر تمريناً يعمل على نفس العضلات وتستطيع أداءه كل أسبوع.'),
      tx('Keep the same sets and reps.', 'حافظ على نفس المجموعات والتكرارات.')],
    progressive: [tx('Yes, as long as it trains the same pattern and you can load it over time.', 'نعم، طالما يعمل على نفس الحركة ويمكنك زيادة وزنه مع الوقت.'),
      tx('Log the new weight so we have a fresh baseline.', 'سجّل الوزن الجديد ليكون لدينا نقطة بداية جديدة.')],
    habits: [tx('Yes. The best exercise is the one you will actually do.', 'نعم. أفضل تمرين هو الذي ستؤديه فعلاً.'),
      tx('Send me a quick note on what you picked.', 'أرسل لي ملاحظة سريعة بما اخترته.')],
  },
  consistency: {
    consistency: [tx('Let us shrink the plan so it fits real life: two sessions you never miss beat four you sometimes do.', 'لنصغّر الخطة لتناسب حياتك: حصتان لا تفوتهما أفضل من أربع تحضرها أحياناً.'),
      tx('Same days, same time each week.', 'نفس الأيام ونفس الوقت كل أسبوع.')],
    progressive: [tx('We will lower the volume for two weeks and build back up once the rhythm is there.', 'سنقلل الحجم لأسبوعين ثم نرفعه تدريجياً عندما يستقر الإيقاع.'),
      tx('Progress needs the sessions to happen first.', 'التقدم يحتاج أولاً أن تحدث الحصص.')],
    habits: [tx('Attach training to something you already do every day, like right after work.', 'اربط التمرين بشيء تفعله يومياً، مثل بعد العمل مباشرة.'),
      tx('Track only one thing this week: did you show up.', 'تابع شيئاً واحداً هذا الأسبوع: هل حضرت.')],
  },
  'next-session': {
    consistency: [tx('Same plan as written, focus on clean reps.', 'نفس الخطة المكتوبة، ركّز على تكرارات نظيفة.'),
      tx('Finish feeling like you had one or two reps left.', 'أنهِ وأنت تشعر أن لديك تكراراً أو اثنين إضافيين.')],
    progressive: [tx('Add 2.5 kg to your main lift if all sets felt solid last time.', 'أضف 2.5 كجم لتمرينك الأساسي إن كانت كل المجموعات قوية في المرة السابقة.'),
      tx('If not, repeat the weight and aim for one more rep.', 'وإن لم تكن، كرر الوزن واستهدف تكراراً إضافياً.')],
    habits: [tx('Arrive, warm up properly, and follow the plan.', 'احضر، وأحمِ جيداً، واتبع الخطة.'),
      tx('Note one thing that went well afterwards.', 'دوّن بعدها شيئاً واحداً سار بشكل جيد.')],
  },
}

const NUTRITION: Record<QuestionId, Partial<Record<Exclude<NutritionStyle, 'only-if-asked'>, Text>>> = {
  missed: { flexible: tx('Eat normally today, no need to cut back.', 'كُل بشكل طبيعي اليوم، لا داعي للتقليل.'),
    structured: tx('Keep to your rest-day targets today.', 'التزم بأهداف يوم الراحة اليوم.') },
  consistency: { flexible: tx('Keep meals simple this week; aim for protein at each meal.', 'اجعل الوجبات بسيطة هذا الأسبوع؛ واحرص على البروتين في كل وجبة.'),
    structured: tx('Prep two days of meals on Sunday so the week runs on rails.', 'حضّر وجبات يومين يوم الأحد ليسير الأسبوع بانتظام.') },
  'next-session': { flexible: tx('Have a normal meal 2 to 3 hours before.', 'تناول وجبة عادية قبلها بساعتين إلى ثلاث.'),
    structured: tx('Have your pre-training meal 2 to 3 hours before: carbs and protein.', 'تناول وجبة ما قبل التمرين قبلها بساعتين إلى ثلاث: نشويات وبروتين.') },
  replace: {},
}

const CLOSERS: Record<Encouragement, Text[]> = {
  celebrate: [tx('You are doing better than you think.', 'أنت أفضل مما تظن.'), tx('Proud of how you are handling this.', 'فخور بطريقة تعاملك مع هذا.')],
  calm: [tx('We will keep it steady.', 'سنحافظ على الثبات.'), tx('No stress, it is all part of the process.', 'بدون ضغط، هذا كله جزء من الطريق.')],
  challenge: [tx('Show me what you have got this week.', 'أرني ما لديك هذا الأسبوع.'), tx('I expect a strong week from you.', 'أنتظر منك أسبوعاً قوياً.')],
}

export interface Draft {
  text: string
  /** Avoided phrases that were removed from the draft. */
  removed: string[]
  /** Which traits shaped the draft, for the "why" view. */
  trace: (keyof StyleProfile | 'preferred-expression')[]
}

function pickVariant<T>(xs: T[], variant: number): T { return xs[variant % xs.length] }

export function composeDraft(p: StyleProfile, q: QuestionId, variant = 0, lang: Lang = 'en'): Draft {
  const trace: Draft['trace'] = []
  const parts: string[] = []
  const say = (x: Text) => parts.push(x[lang])
  const opener = pickVariant(OPENERS[p.tone], variant)
  if (p.feedback === 'question-first') { say(QUESTION_FIRST[q]); trace.push('feedback') }
  else if (p.feedback === 'reassure-first' || p.length !== 'short') { say(opener); trace.push('tone') }
  const core = CORE[q][p.philosophy]
  say(core[0])
  trace.push('philosophy')
  if (p.length !== 'short') say(core[1])
  const nut = p.nutrition !== 'only-if-asked' ? NUTRITION[q][p.nutrition] : undefined
  if (nut && p.length === 'detailed') { say(nut); trace.push('nutrition') }
  if (p.feedback === 'question-first' && p.length === 'detailed') say(opener)
  const expr = p.preferred.filter(Boolean)
  if (expr.length && p.length !== 'short') { parts.push(pickVariant(expr, variant)); trace.push('preferred-expression') }
  if (p.length !== 'short' || p.encouragement === 'challenge') {
    say(pickVariant(CLOSERS[p.encouragement], variant))
    trace.push('encouragement')
  }
  let text = parts.join(' ')
  const removed: string[] = []
  for (const phrase of p.avoid.map(s => s.trim()).filter(Boolean)) {
    const re = new RegExp(phrase.replace(/[.*+?^${}()|[\]\\]/g, '\\$&'), 'gi')
    if (re.test(text)) {
      removed.push(phrase)
      text = text.replace(re, '').replace(/\s{2,}/g, ' ').replace(/\s+([.,!?،؟])/g, '$1').trim()
    }
  }
  return { text, removed, trace }
}

const DEFAULT_PHRASES: Record<Lang, { preferred: string[]; avoid: string[] }> = {
  en: { preferred: ['One step at a time.', 'Small wins add up.'], avoid: ['no excuses'] },
  ar: { preferred: ['خطوة بخطوة.', 'الإنجازات الصغيرة تتراكم.'], avoid: ['بدون أعذار'] },
}

export interface StyleSource {
  initialProfile(lang: Lang): StyleProfile
  questions(): typeof QUESTIONS
  draft(p: StyleProfile, q: QuestionId, variant: number, lang: Lang): Draft
}

export const demoStyleSource: StyleSource = {
  initialProfile: lang => ({ tone: 'warm', length: 'medium', feedback: 'reassure-first', philosophy: 'consistency',
    nutrition: 'flexible', encouragement: 'calm', ...DEFAULT_PHRASES[lang] }),
  questions: () => QUESTIONS,
  draft: composeDraft,
}
