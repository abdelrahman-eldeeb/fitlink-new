import { useEffect } from 'react'
import { useTranslation } from 'react-i18next'
import { ArrowLeft, Check } from 'lucide-react'
import { Button } from '../../../Button'
import { Initials } from '../../../CoachUI'
import {
  demoChurnSource as source, filterClients,
  type ChurnFilters, type EngagementClient, type RiskLevel, type Signal,
} from '../../../../lib/ai/showcase/churn'
import { Bars, Note, Processing, Section, Select, Spark, Tag, useDemoState, useL, useProcess } from '../kit'

const ID = 'coach.churn-detector' as const
const C = 'aiShowcase.engage'
const PILL: Record<RiskLevel, string> = {
  elevated: 'bg-amber-50 text-amber-800', watch: 'bg-ink-100 text-ink-700', steady: 'bg-surface-tint-1 text-brand',
}

export function ClientEngagement() {
  const { t } = useTranslation()
  const L = useL()
  const [loaded, setLoaded] = useDemoState(ID, 'loaded', false)
  const [filters, setFilters] = useDemoState<ChurnFilters>(ID, 'filters', { risk: 'all', consistency: 'all', recent: 'all', status: 'all' })
  const [open, setOpen] = useDemoState<string | null>(ID, 'open', null)
  const [reviewed, setReviewed] = useDemoState<string[]>(ID, 'reviewed', [])
  const [sent, setSent] = useDemoState<string[]>(ID, 'sent', [])
  const [drafts, setDrafts] = useDemoState<Record<string, string>>(ID, 'drafts', {})
  const { busy, run } = useProcess(900)
  const set = <K extends keyof ChurnFilters>(k: K, v: ChurnFilters[K]) => setFilters(f => ({ ...f, [k]: v }))

  useEffect(() => { if (!loaded) run(t(`${C}.reviewing`), () => setLoaded(true)) }, [])

  const rows = filterClients(source.clients(), filters)
  const current = source.clients().find(c => c.id === open)

  if (current) {
    return (
      <Detail client={current} reviewed={reviewed.includes(current.id)} sent={sent.includes(current.id)}
        draft={drafts[current.id]} onDraft={x => setDrafts(d => ({ ...d, [current.id]: x }))}
        onSend={() => setSent(s => [...s, current.id])} onReviewed={() => setReviewed(r => r.includes(current.id) ? r : [...r, current.id])}
        onBack={() => setOpen(null)} />
    )
  }

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${C}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${C}.hint`)}</p>
        </div>
        <Tag>{t(`${C}.demoClients`)}</Tag>
      </div>
      <div className="grid grid-cols-2 gap-2 mt-4">
        <Select label={t(`${C}.engagement`)} value={filters.risk} onChange={v => set('risk', v as ChurnFilters['risk'])}
          options={[{ value: 'all', label: t(`${C}.all`) }, ...(['elevated', 'watch', 'steady'] as RiskLevel[]).map(r => ({ value: r, label: t(`${C}.riskShort.${r}`) }))]} />
        <Select label={t(`${C}.attendance3`)} value={filters.consistency} onChange={v => set('consistency', v as ChurnFilters['consistency'])}
          options={[{ value: 'all', label: t(`${C}.all`) }, { value: 'high', label: t(`${C}.high`) }, { value: 'mid', label: t(`${C}.mid`) }, { value: 'low', label: t(`${C}.low`) }]} />
        <Select label={t(`${C}.lastSession`)} value={filters.recent} onChange={v => set('recent', v as ChurnFilters['recent'])}
          options={[{ value: 'all', label: t(`${C}.anyTime`) }, { value: '3', label: t(`${C}.last3`) }, { value: '7', label: t(`${C}.last7`) }, { value: 'older', label: t(`${C}.older`) }]} />
        <Select label={t(`${C}.status`)} value={filters.status} onChange={v => set('status', v as ChurnFilters['status'])}
          options={[{ value: 'all', label: t(`${C}.all`) }, ...(['Active', 'New', 'Paused'] as const).map(s => ({ value: s, label: t(`${C}.clientStatus.${s}`) }))]} />
      </div>

      {busy ? <Processing label={busy} /> : (
        <ul className="mt-4 divide-y divide-ink-100">
          {rows.length === 0 && <li className="py-6 text-center text-[14px] text-ink-500">{t(`${C}.noClients`)}</li>}
          {rows.map(({ client: c, assessment: a }) => (
            <li key={c.id}>
              <button type="button" onClick={() => setOpen(c.id)}
                className="w-full text-start py-3 flex items-center gap-3 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand rounded-input">
                <Initials name={L(c.name)} size={40} />
                <span className="flex-1 min-w-0">
                  <span className="flex items-center gap-1.5">
                    <span className="text-[15px] font-semibold text-ink-900 truncate" data-client={c.id}>{L(c.name)}</span>
                    {reviewed.includes(c.id) && <Check size={14} className="text-success shrink-0" aria-label={t(`${C}.reviewed`)} />}
                  </span>
                  <span className={`inline-flex mt-1 h-6 items-center px-2 rounded-pill text-[11px] font-semibold ${PILL[a.level]}`} data-level={a.level}>{t(`${C}.risk.${a.level}`)}</span>
                  <span className="block text-caption text-ink-500 mt-1">{t(`${C}.clientStatus.${c.status}`)} · {t(`${C}.daysAgo`, { n: c.lastSessionDaysAgo })}</span>
                </span>
                <Spark label={t(`${C}.completionTrend`, { name: L(c.name) })} values={c.weeks.map(w => w.completion)} max={100} width={72} height={28} />
              </button>
            </li>
          ))}
        </ul>
      )}
      <Note>{t(`${C}.rulesNote`)}</Note>
    </div>
  )
}

function useSignalValue() {
  const { t } = useTranslation()
  return (s: Signal, v: number | null) => v === null ? t(`${C}.noBookings`) : t(`${C}.unit.${s.unit}`, { n: v })
}

function Detail({ client: c, reviewed, sent, draft, onDraft, onSend, onReviewed, onBack }: {
  client: EngagementClient; reviewed: boolean; sent: boolean; draft: string | undefined
  onDraft: (x: string) => void; onSend: () => void; onReviewed: () => void; onBack: () => void
}) {
  const { t } = useTranslation()
  const L = useL()
  const value = useSignalValue()
  const a = source.assess(c)
  const message = draft ?? L(a.draft)
  return (
    <div className="fl-fade-in">
      <button type="button" onClick={onBack} className="inline-flex items-center gap-1.5 text-sm font-semibold text-brand mb-4">
        <ArrowLeft size={16} aria-hidden className="rtl-mirror" /> {t(`${C}.allClients`)}
      </button>
      <div className="flex items-center gap-3">
        <Initials name={L(c.name)} size={52} />
        <div className="min-w-0">
          <h3 className="text-h2 text-ink-900">{L(c.name)}</h3>
          <p className="text-caption text-ink-500">{L(c.programme)} · {t(`${C}.clientStatus.${c.status}`)}</p>
        </div>
      </div>
      <div className="mt-3 flex items-center gap-2">
        <span className={`inline-flex h-7 items-center px-2.5 rounded-pill text-[12px] font-semibold ${PILL[a.level]}`}>{t(`${C}.risk.${a.level}`)}</span>
        <span className="text-caption text-ink-500 tabular-nums">{t(`${C}.rulePoints`, { n: a.points })}</span>
      </div>

      <Section title={t(`${C}.evidence`)} className="mt-5" aside={<Tag>{t(`${C}.weeksCompared`)}</Tag>}>
        <ul className="divide-y divide-ink-100 border-y border-ink-100">
          {a.signals.map(s => (
            <li key={s.id} className="py-2.5">
              <div className="flex items-center justify-between gap-3">
                <span className="text-[14px] font-semibold text-ink-900">{t(`${C}.signal.${s.id}`)}</span>
                <span className="text-[13px] tabular-nums text-ink-700"><bdi>{value(s, s.before)}</bdi> <span className="rtl-mirror inline-block">→</span> <bdi className={s.fired ? 'text-amber-700 font-semibold' : 'text-ink-900'}>{value(s, s.recent)}</bdi></span>
              </div>
              <p className="text-caption text-ink-500 mt-0.5">{s.fired ? t(`${C}.fired`, { n: s.points }) : t(`${C}.notFired`)} {t(`${C}.explain.${s.id}`)}</p>
            </li>
          ))}
        </ul>
      </Section>

      <Section title={t(`${C}.completion`)}>
        <Bars label={t(`${C}.completionByWeek`)} height={80} format={v => `${v}%`}
          items={c.weeks.map((w, k) => ({ label: t(`${C}.week`, { n: k + 1 }), value: w.completion, highlight: k >= 5 }))} />
        <div className="mt-4 grid grid-cols-2 gap-4">
          <div>
            <p className="text-caption text-ink-500 mb-1">{t(`${C}.attended`)}</p>
            <Spark label={t(`${C}.attended`)} values={c.weeks.map(w => w.attended)} max={3} width={140} />
          </div>
          <div>
            <p className="text-caption text-ink-500 mb-1">{t(`${C}.motivation`)}</p>
            <Spark label={t(`${C}.motivation`)} values={c.weeks.map(w => w.motivation)} max={5} width={140} />
          </div>
        </div>
      </Section>

      <Section title={t(`${C}.nextStep`)} aside={<Tag tone="brand">{t('aiShowcase.common.recommendation')}</Tag>}>
        <p className="text-[15px] text-ink-900">{L(a.action)}</p>
        <label className="block mt-3">
          <span className="block text-caption text-ink-500 mb-1">{t(`${C}.draft`)}</span>
          <textarea value={message} onChange={e => onDraft(e.target.value)} rows={4} disabled={sent} dir="auto"
            className="w-full rounded-input border bg-surface px-3 py-2.5 text-[15px] leading-6 text-ink-900 outline-none focus:border-border-brand disabled:text-ink-500" />
        </label>
        <div className="mt-3 flex flex-wrap items-center gap-2">
          {sent
            ? <p className="inline-flex items-center gap-1.5 text-sm font-semibold text-success"><Check size={16} aria-hidden /> {t(`${C}.sent`)}</p>
            : <Button size="sm" disabled={!message.trim()} onClick={onSend}>{t(`${C}.send`)}</Button>}
          {reviewed
            ? <span className="text-sm font-semibold text-ink-500">{t(`${C}.markedReviewed`)}</span>
            : <Button size="sm" variant="outline" onClick={onReviewed}>{t(`${C}.markReviewed`)}</Button>}
        </div>
      </Section>
    </div>
  )
}
