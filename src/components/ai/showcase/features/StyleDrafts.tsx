import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Check, Copy } from 'lucide-react'
import { Button } from '../../../Button'
import {
  demoStyleSource as source,
  type Encouragement, type FeedbackStyle, type Length, type NutritionStyle, type Philosophy, type QuestionId, type StyleProfile, type Tone,
} from '../../../../lib/ai/showcase/styleClone'
import { Chips, Note, Processing, Section, Tag, useDemoState, useL, useLang, useProcess } from '../kit'

const ID = 'coach.style-clone' as const
const S = 'aiShowcase.style'

export function StyleDrafts() {
  const { t } = useTranslation()
  const L = useL()
  const lang = useLang()
  const [profile, setProfile] = useDemoState<StyleProfile>(ID, `profile-${lang}`, () => source.initialProfile(lang))
  const [question, setQuestion] = useDemoState<QuestionId>(ID, 'question', 'missed')
  const [variant, setVariant] = useDemoState(ID, 'variant', 0)
  const [drafted, setDrafted] = useDemoState(ID, 'drafted', false)
  const [edited, setEdited] = useDemoState<string | null>(ID, 'edited', null)
  const [approved, setApproved] = useDemoState(ID, 'approved', false)
  const [copied, setCopied] = useState(false)
  const { busy, run } = useProcess(600)
  const draft = source.draft(profile, question, variant, lang)
  const text = edited ?? draft.text

  // A trait change redrafts at once, so the effect of each setting is visible.
  function setTrait<K extends keyof StyleProfile>(k: K, v: StyleProfile[K]) {
    setProfile(p => ({ ...p, [k]: v })); setEdited(null); setApproved(false)
  }
  const split = (s: string) => s.split(/[,،]/).map(x => x.trim()).filter(Boolean)
  const joined = (xs: string[]) => xs.join(lang === 'ar' ? '، ' : ', ')

  async function copy() {
    try { await navigator.clipboard.writeText(text); setCopied(true); window.setTimeout(() => setCopied(false), 1500) } catch { setCopied(false) }
  }

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${S}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${S}.hint`)}</p>
        </div>
        <Tag>{t('aiShowcase.voice.demoMode')}</Tag>
      </div>

      <Section title={t(`${S}.yourStyle`)} className="mt-5">
        <Trait trait="tone" value={profile.tone} onChange={v => setTrait('tone', v as Tone)} options={['warm', 'direct', 'upbeat']} />
        <Trait trait="length" value={profile.length} onChange={v => setTrait('length', v as Length)} options={['short', 'medium', 'detailed']} />
        <Trait trait="feedback" value={profile.feedback} onChange={v => setTrait('feedback', v as FeedbackStyle)} options={['reassure-first', 'straight', 'question-first']} />
        <Trait trait="philosophy" value={profile.philosophy} onChange={v => setTrait('philosophy', v as Philosophy)} options={['consistency', 'progressive', 'habits']} />
        <Trait trait="nutrition" value={profile.nutrition} onChange={v => setTrait('nutrition', v as NutritionStyle)} options={['flexible', 'structured', 'only-if-asked']} />
        <Trait trait="encouragement" value={profile.encouragement} onChange={v => setTrait('encouragement', v as Encouragement)} options={['celebrate', 'calm', 'challenge']} />
        <label className="block mt-3">
          <span className="block text-caption text-ink-500 mb-1">{t(`${S}.phrasesUse`)}</span>
          <input key={`p-${lang}`} defaultValue={joined(profile.preferred)} onBlur={e => setTrait('preferred', split(e.target.value))} dir="auto"
            className="w-full h-11 rounded-input border bg-surface px-3 text-[15px] text-ink-900 outline-none focus:border-border-brand" />
        </label>
        <label className="block mt-3">
          <span className="block text-caption text-ink-500 mb-1">{t(`${S}.phrasesAvoid`)}</span>
          <input key={`a-${lang}`} defaultValue={joined(profile.avoid)} onBlur={e => setTrait('avoid', split(e.target.value))} dir="auto"
            className="w-full h-11 rounded-input border bg-surface px-3 text-[15px] text-ink-900 outline-none focus:border-border-brand" />
        </label>
      </Section>

      <Section title={t(`${S}.clientAsks`)}>
        <div className="space-y-2" role="radiogroup" aria-label={t(`${S}.clientQuestion`)}>
          {source.questions().map(q => (
            <button key={q.id} type="button" role="radio" aria-checked={question === q.id}
              onClick={() => { setQuestion(q.id); setEdited(null); setApproved(false) }}
              className={`w-full text-start rounded-card rounded-ss-[6px] px-3.5 py-2.5 text-[14px] border ${
                question === q.id ? 'border-border-brand bg-surface-tint-1 text-ink-900' : 'bg-[var(--color-page)] border-transparent text-ink-700'}`}>
              {L(q.text)}
            </button>
          ))}
        </div>
        {!drafted && <div className="mt-3"><Button size="sm" onClick={() => run(t(`${S}.drafting`), () => setDrafted(true))}>{t(`${S}.draftReply`)}</Button></div>}
      </Section>

      {busy && <Processing label={busy} />}

      {drafted && !busy && (
        <Section title={t(`${S}.draft`)} aside={<Tag>{t(`${S}.templateBased`)}</Tag>}>
          <textarea value={text} rows={5} disabled={approved} aria-label={t(`${S}.draftReplyLabel`)} dir="auto" data-draft
            onChange={e => setEdited(e.target.value)}
            className="w-full rounded-card rounded-se-[6px] border bg-surface px-3.5 py-2.5 text-[15px] leading-6 text-ink-900 outline-none focus:border-border-brand" />
          {edited !== null && <p className="text-caption text-ink-500 mt-1">{t(`${S}.editedNote`)}</p>}
          {draft.removed.length > 0 && <p className="text-caption text-amber-700 mt-1">{t(`${S}.removed`, { phrases: joined(draft.removed) })}</p>}
          <div className="mt-3 flex flex-wrap items-center gap-2">
            {approved
              ? <p className="inline-flex items-center gap-1.5 text-sm font-semibold text-success"><Check size={16} aria-hidden /> {t(`${S}.approved`)}</p>
              : <Button size="sm" disabled={!text.trim()} onClick={() => setApproved(true)}>{t('aiShowcase.common.approve')}</Button>}
            <Button size="sm" variant="outline" onClick={() => { setEdited(null); setApproved(false); run(t(`${S}.drafting`), () => setVariant(v => v + 1)) }}>{t(`${S}.regenerate`)}</Button>
            <button type="button" onClick={copy} className="inline-flex items-center gap-1.5 h-10 px-3 text-sm font-semibold text-ink-700">
              {copied ? <Check size={15} aria-hidden /> : <Copy size={15} aria-hidden />}{copied ? t('aiShowcase.common.copied') : t('aiShowcase.common.copy')}
            </button>
          </div>
          <details className="mt-3 text-caption text-ink-500">
            <summary className="cursor-pointer font-semibold">{t(`${S}.shaped`)}</summary>
            <p className="mt-1">{draft.trace.map(k => t(`${S}.trace.${k}`)).join(' · ')}</p>
          </details>
          <Note>{t(`${S}.note`)}</Note>
        </Section>
      )}
    </div>
  )
}

function Trait({ trait, value, onChange, options }: { trait: string; value: string; onChange: (v: string) => void; options: string[] }) {
  const { t } = useTranslation()
  const label = t(`${S}.trait.${trait}`)
  return (
    <div className="mt-3 first:mt-0">
      <p className="text-caption text-ink-500 mb-1.5">{label}</p>
      <Chips label={label} value={value} onChange={v => onChange(v as string)} options={options.map(o => ({ value: o, label: t(`${S}.opt.${trait}.${o}`) }))} />
    </div>
  )
}
