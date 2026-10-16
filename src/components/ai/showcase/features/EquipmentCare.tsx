import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ArrowLeft } from 'lucide-react'
import { Button } from '../../../Button'
import { useLanguage } from '../../../../context/LanguageContext'
import {
  addUsage, demoMaintenanceSource as source, markServiced, reportIssue, usageTrend,
  type IssueSeverity, type Machine, type MaintenanceStatus, type Reason,
} from '../../../../lib/ai/showcase/maintenance'
import { Bars, Chips, Meter, Note, Section, Select, Spark, Tag, useDemoState, useL } from '../kit'

const ID = 'gym.maintenance-predictor' as const
const M = 'aiShowcase.care'
const DEMO_DATE = '2026-10-13'
const PILL: Record<MaintenanceStatus, string> = {
  review: 'bg-red-50 text-red-700', monitor: 'bg-amber-50 text-amber-800', normal: 'bg-ink-100 text-ink-700',
}
const SEVERITIES: IssueSeverity[] = ['minor', 'affects-use', 'safety']

export function EquipmentCare() {
  const { t } = useTranslation()
  const L = useL()
  const [machines, setMachines] = useDemoState<Machine[]>(ID, 'machines', source.machines)
  const [open, setOpen] = useDemoState<string | null>(ID, 'open', null)
  const [filter, setFilter] = useDemoState<MaintenanceStatus | 'all'>(ID, 'filter', 'all')
  const rows = machines.map(m => ({ m, r: source.evaluate(m) }))
  const counts = { review: 0, monitor: 0, normal: 0 } as Record<MaintenanceStatus, number>
  rows.forEach(x => { counts[x.r.status] += 1 })
  const current = machines.find(m => m.id === open)
  const update = (m: Machine) => setMachines(list => list.map(x => (x.id === m.id ? m : x)))

  if (current) return <Detail m={current} onChange={update} onBack={() => setOpen(null)} />

  const order: MaintenanceStatus[] = ['review', 'monitor', 'normal']
  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${M}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${M}.hint`)}</p>
        </div>
        <Tag>{t(`${M}.demoInventory`)}</Tag>
      </div>
      <dl className="mt-4 grid grid-cols-3 divide-x divide-ink-100 rtl:divide-x-reverse border-y border-ink-100 py-3">
        {order.map((s, k) => (
          <div key={s} className={k === 0 ? 'pe-3' : 'px-3'}>
            <dd className={`text-num-l tabular-nums ${s === 'review' ? 'text-red-600' : s === 'monitor' ? 'text-amber-700' : 'text-ink-900'}`}>{counts[s]}</dd>
            <dt className="text-caption text-ink-500 mt-0.5">{t(`${M}.countLabel.${s}`)}</dt>
          </div>
        ))}
      </dl>
      <div className="mt-4">
        <Chips label={t(`${M}.filter`)} value={filter} onChange={v => setFilter(v as MaintenanceStatus | 'all')}
          options={[{ value: 'all', label: t(`${M}.all`) }, ...order.map(s => ({ value: s, label: t(`${M}.short.${s}`) }))]} />
      </div>
      <ul className="mt-3 divide-y divide-ink-100">
        {rows.filter(x => filter === 'all' || x.r.status === filter)
          .sort((a, b) => order.indexOf(a.r.status) - order.indexOf(b.r.status))
          .map(({ m, r }) => (
            <li key={m.id}>
              <button type="button" onClick={() => setOpen(m.id)} data-machine={m.id}
                className="w-full text-start py-3 flex items-center gap-3 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand rounded-input">
                <span className="flex-1 min-w-0">
                  <span className="block text-[15px] font-semibold text-ink-900">{L(m.name)} <span className="text-caption text-ink-500 font-medium tabular-nums">{m.id}</span></span>
                  <span className="block text-caption text-ink-500">{t(`${M}.category.${m.category}`)} · {t(`${M}.sinceService`, { h: m.hoursSinceService, interval: m.serviceInterval })}</span>
                  <span className={`inline-flex mt-1 h-6 items-center px-2 rounded-pill text-[11px] font-semibold ${PILL[r.status]}`}>{t(`${M}.status.${r.status}`)}</span>
                </span>
                <Spark label={t(`${M}.weeklyHours`, { name: L(m.name) })} values={m.weeklyHours} width={64} height={26} />
              </button>
            </li>
          ))}
      </ul>
      <Note>{t(`${M}.listNote`)}</Note>
    </div>
  )
}

function useReason() {
  const { t } = useTranslation()
  return (r: Reason): string => {
    switch (r.code) {
      case 'manual': return t(`${M}.reason.manual`, { status: t(`${M}.status.${r.byRule}`) })
      case 'interval-reached': return t(`${M}.reason.intervalReached`, { h: r.hours, interval: r.interval })
      case 'safety-issue': return t(`${M}.reason.safety`)
      case 'interval-near': return t(`${M}.reason.intervalNear`, { pct: r.pct })
      case 'usage-up': return t(`${M}.reason.usageUp`, { pct: r.pct })
      case 'open-issues': return t(`${M}.reason.openIssues`, { n: r.n })
      case 'fine': return t(`${M}.reason.fine`)
    }
  }
}

function Detail({ m, onChange, onBack }: { m: Machine; onChange: (m: Machine) => void; onBack: () => void }) {
  const { t } = useTranslation()
  const L = useL()
  const reason = useReason()
  const { locale } = useLanguage()
  const fmt = (d: string) => new Date(d + 'T00:00:00').toLocaleDateString(locale ?? 'en-GB', { day: 'numeric', month: 'short', year: 'numeric' })
  const r = source.evaluate(m)
  const [issue, setIssue] = useState('')
  const [severity, setSeverity] = useState<IssueSeverity>('minor')
  const timeline = [
    ...m.history.map(h => ({ date: h.date, text: L(h.text), kind: 'service' as const })),
    ...m.issues.map(i => ({ date: i.date, text: `${L(i.text)} (${t(`${M}.severity.${i.severity}`)}${t(`${M}.comma`)} ${t(i.open ? `${M}.open` : `${M}.closed`)})`, kind: 'issue' as const })),
  ].sort((a, b) => b.date.localeCompare(a.date))
  const trend = usageTrend(m)
  return (
    <div className="fl-fade-in">
      <button type="button" onClick={onBack} className="inline-flex items-center gap-1.5 text-sm font-semibold text-brand mb-4">
        <ArrowLeft size={16} aria-hidden className="rtl-mirror" /> {t(`${M}.allEquipment`)}
      </button>
      <p className="text-caption text-ink-500 tabular-nums">{m.id} · {t(`${M}.category.${m.category}`)} · {L(m.zone)}</p>
      <h3 className="text-h1 text-ink-900">{L(m.name)}</h3>
      <span className={`inline-flex mt-2 h-7 items-center px-2.5 rounded-pill text-[12px] font-semibold ${PILL[r.status]}`} data-status={r.status}>{t(`${M}.status.${r.status}`)}</span>
      <ul className="mt-2 text-[14px] text-ink-700 list-disc ps-5 space-y-1">{r.reasons.map((x, k) => <li key={k}>{reason(x)}</li>)}</ul>

      <Section title={t(`${M}.nextAction`)} className="mt-5" aside={<Tag tone="brand">{t('aiShowcase.common.recommendation')}</Tag>}>
        <p className="text-[15px] text-ink-900">{t(`${M}.action.${r.action}`)}</p>
      </Section>

      <Section title={t(`${M}.usage`)} aside={<span className={`text-caption tabular-nums ${trend >= 25 ? 'text-amber-700 font-semibold' : 'text-ink-500'}`}>{t(`${M}.trend`, { pct: `${trend >= 0 ? '+' : ''}${trend}` })}</span>}>
        <Bars label={t(`${M}.usageLabel`)} height={80} format={v => t('aiShowcase.common.hours', { n: v })}
          items={m.weeklyHours.map((h, k) => ({ label: t('aiShowcase.engage.week', { n: k + 1 }), value: h, highlight: k === m.weeklyHours.length - 1 }))} />
        <div className="mt-4">
          <Meter label={t(`${M}.intervalUsed`)} value={m.hoursSinceService / m.serviceInterval}
            right={`${m.hoursSinceService} / ${m.serviceInterval}`}
            tone={m.hoursSinceService >= m.serviceInterval ? 'red' : m.hoursSinceService >= m.serviceInterval * 0.8 ? 'amber' : 'brand'} />
          <p className="text-caption text-ink-500 mt-1">{t(`${M}.lastService`, { date: fmt(m.lastService) })}</p>
        </div>
      </Section>

      <Section title={t(`${M}.tryIt`)}>
        <div className="flex flex-wrap gap-2">
          <Button size="sm" variant="outline" onClick={() => onChange(addUsage(m, 20))}>{t(`${M}.addUsage`)}</Button>
          <Button size="sm" variant="outline" onClick={() => onChange(markServiced(m, DEMO_DATE))}>{t(`${M}.logService`)}</Button>
        </div>
        <Select label={t(`${M}.statusLabel`)} value={m.manualStatus ?? 'rules'} className="mt-3"
          onChange={v => onChange({ ...m, manualStatus: v === 'rules' ? null : (v as MaintenanceStatus) })}
          options={[{ value: 'rules', label: t(`${M}.followRules`, { status: t(`${M}.status.${r.byRule}`) }) },
            ...(['normal', 'monitor', 'review'] as MaintenanceStatus[]).map(s => ({ value: s, label: t(`${M}.setTo`, { status: t(`${M}.short.${s}`) }) }))]} />
      </Section>

      <Section title={t(`${M}.report`)}>
        <form onSubmit={e => { e.preventDefault(); if (!issue.trim()) return; onChange(reportIssue(m, issue.trim(), severity, DEMO_DATE)); setIssue(''); setSeverity('minor') }}>
          <label className="block">
            <span className="block text-caption text-ink-500 mb-1">{t(`${M}.whatWrong`)}</span>
            <input value={issue} onChange={e => setIssue(e.target.value)} placeholder={t(`${M}.placeholder`)} dir="auto" data-issue
              className="w-full h-11 rounded-input border bg-surface px-3 text-[15px] text-ink-900 outline-none focus:border-border-brand" />
          </label>
          <div className="mt-2">
            <Chips label={t(`${M}.severityLabel`)} value={severity} onChange={v => setSeverity(v as IssueSeverity)}
              options={SEVERITIES.map(s => ({ value: s, label: t(`${M}.severityName.${s}`) }))} />
          </div>
          <div className="mt-3"><Button size="sm" type="submit" disabled={!issue.trim()}>{t(`${M}.submit`)}</Button></div>
        </form>
      </Section>

      <Section title={t(`${M}.history`)}>
        <ol className="border-s-2 border-ink-100 ms-1.5 space-y-3">
          {timeline.map((x, k) => (
            <li key={k} className="ps-4 relative">
              <span aria-hidden className={`absolute -start-[6px] top-1.5 w-2.5 h-2.5 rounded-full ${x.kind === 'issue' ? 'bg-amber-500' : 'bg-brand-fill'}`} />
              <p className="text-caption text-ink-500">{fmt(x.date)} · {t(`${M}.kind.${x.kind}`)}</p>
              <p className="text-[14px] text-ink-900">{x.text}</p>
            </li>
          ))}
        </ol>
      </Section>

      <Section title={t(`${M}.rules`)}>
        <ul className="text-[13px] text-ink-700 list-disc ps-5 space-y-1">{['review', 'monitor', 'normal'].map(x => <li key={x}>{t(`${M}.rule.${x}`)}</li>)}</ul>
      </Section>
    </div>
  )
}
