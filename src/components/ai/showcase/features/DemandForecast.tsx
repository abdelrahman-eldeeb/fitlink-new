import { useTranslation } from 'react-i18next'
import { CloudRain, Calendar, Flag, Sun, TrendingUp } from 'lucide-react'
import {
  HISTORY_TUESDAYS, STAFF_PER_CHECKINS, demoDemandSource as source, type ScenarioId,
} from '../../../../lib/ai/showcase/demand'
import { Bars, Chips, Note, Processing, Section, Select, Spark, Tag, signed, useDay, useDemoState, useL, useProcess } from '../kit'

const ID = 'gym.demand-predictor' as const
const D = 'aiShowcase.demand'
const ICON = { weather: CloudRain, holiday: Calendar, event: Flag, calendar: TrendingUp, none: Sun }

export function DemandForecast() {
  const { t } = useTranslation()
  const L = useL()
  const day = useDay()
  const scenarios = source.scenarios()
  const [id, setId] = useDemoState<ScenarioId>(ID, 'scenario', 'rain')
  const [compareId, setCompareId] = useDemoState<ScenarioId | 'none'>(ID, 'compare', 'normal')
  const { busy, run } = useProcess(450)
  const f = source.forecast(id)
  const c = compareId === 'none' || compareId === id ? null : source.forecast(compareId)
  const Icon = ICON[f.scenario.indicator.kind]
  const label = (s: ScenarioId) => t(`${D}.scenario.${s}`)

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${D}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${D}.hint`)}</p>
        </div>
        <Tag>{t(`${D}.simulated`)}</Tag>
      </div>

      <Section title={t(`${D}.scenarioLabel`)} className="mt-5">
        <Chips label={t(`${D}.scenarioLabel`)} value={id} onChange={v => run(t(`${D}.preparing`), () => setId(v as ScenarioId))}
          options={scenarios.map(s => ({ value: s.id, label: label(s.id) }))} />
      </Section>

      {busy ? <Processing label={busy} /> : (
        <div className="fl-fade-in">
          <div className="mt-5 flex items-center gap-2 text-[13px] text-ink-700">
            <Icon size={16} className="text-brand shrink-0" aria-hidden />
            <span><span className="font-semibold text-ink-900">{day(f.scenario.day, true)}</span> · {L(f.scenario.indicator.text)}</span>
          </div>

          <div className="mt-4 grid grid-cols-3 divide-x divide-ink-100 rtl:divide-x-reverse border-y border-ink-100 py-3">
            <div className="pe-3"><p className="text-num-l text-ink-900 tabular-nums">{f.scenarioTotal}</p><p className="text-caption text-ink-500">{t(`${D}.expected`)}</p></div>
            <div className="px-3"><p className={`text-num-l tabular-nums ${f.changePct < 0 ? 'text-amber-700' : f.changePct > 0 ? 'text-brand' : 'text-ink-900'}`}><bdi>{signed(f.changePct)}%</bdi></p>
              <p className="text-caption text-ink-500">{t(`${D}.vsBaseline`, { n: f.baselineTotal })}</p></div>
            <div className="ps-3"><p className="text-num-l text-ink-900">{t(`${D}.confidence.${f.scenario.confidence}`)}</p><p className="text-caption text-ink-500">{t(`${D}.illustrativeConfidence`)}</p></div>
          </div>

          <Section title={t(`${D}.byHour`)} className="mt-5" aside={<Legend />}>
            <Bars label={t(`${D}.byHourLabel`)} height={130}
              items={f.hours.map(h => ({ label: String(h.hour), value: h.scenario, compare: h.baseline, highlight: h.hour === f.peak.hour }))} />
            <p className="text-caption text-ink-500 mt-2">{t(`${D}.peak`, { hour: f.peak.hour, n: f.peak.scenario })}</p>
          </Section>

          <Section title={t(`${D}.staffing`)}>
            <ul className="divide-y divide-ink-100 border-y border-ink-100">
              {f.bands.map((b, k) => (
                <li key={b.band} className="py-2.5 flex items-center justify-between gap-3 text-[14px]">
                  <span className="text-ink-900 font-semibold w-20">{t(`${D}.band.${b.band}`)}</span>
                  <span className="text-ink-500 tabular-nums flex-1"><bdi>{b.baseline} → </bdi><span className="text-ink-900">{b.scenario}</span>
                    {c && <span className="text-ink-500"> · {label(c.scenario.id)}: {c.bands[k].scenario}</span>}</span>
                  <span className="text-ink-900 tabular-nums shrink-0">{t(`${D}.staff`, { n: b.staff })}</span>
                </li>
              ))}
            </ul>
            <Note>{t(`${D}.staffNote`, { n: STAFF_PER_CHECKINS })}</Note>
          </Section>

          <Section title={t(`${D}.classes`)}>
            <ul className="divide-y divide-ink-100">
              {f.classes.map(cl => (
                <li key={cl.name.en} className="py-2.5">
                  <div className="flex items-center justify-between gap-3 text-[14px]">
                    <span className="text-ink-900 font-semibold">{L(cl.name)} <span className="text-ink-500 font-medium">· {cl.hour}:00</span></span>
                    <span className="tabular-nums text-ink-700"><bdi>{cl.booked} → <span className={cl.projected > cl.capacity ? 'text-amber-700 font-semibold' : 'text-ink-900'}>{cl.projected}</span> / {cl.capacity}</bdi></span>
                  </div>
                  <p className="text-caption text-ink-500 mt-0.5">{t(`${D}.advice.${cl.advice}`, { n: cl.projected, capacity: cl.capacity })}</p>
                </li>
              ))}
            </ul>
          </Section>

          <Section title={t(`${D}.thisWeek`)}>
            <Bars label={t(`${D}.weekLabel`)} height={90}
              items={f.week.map(d => ({ label: day(d.day), value: d.scenario, compare: d.baseline, highlight: d.day === f.scenario.day }))} />
          </Section>

          <Section title={t(`${D}.compare`)}>
            <Select label={t(`${D}.compareWith`)} value={compareId} onChange={v => setCompareId(v as ScenarioId | 'none')}
              options={[{ value: 'none', label: t('aiShowcase.common.noComparison') }, ...scenarios.filter(s => s.id !== id).map(s => ({ value: s.id, label: label(s.id) }))]} />
            {c && (
              <div className="mt-3 grid grid-cols-2 gap-2">
                {[f, c].map(x => (
                  <div key={x.scenario.id} className="rounded-card border p-3">
                    <p className="text-caption text-ink-500">{label(x.scenario.id)} · {day(x.scenario.day)}</p>
                    <p className="text-num-l text-ink-900 tabular-nums mt-1">{x.scenarioTotal}</p>
                    <p className="text-caption text-ink-500 tabular-nums">{t(`${D}.cardLine`, { pct: `${signed(x.changePct)}%`, hour: x.peak.hour, staff: Math.max(...x.bands.map(b => b.staff)) })}</p>
                  </div>
                ))}
              </div>
            )}
          </Section>

          <Section title={t(`${D}.history`)} aside={<span className="text-caption text-ink-500">{t(`${D}.last6`)}</span>}>
            <div className="flex items-center gap-4">
              <Spark label={t(`${D}.last6`)} values={HISTORY_TUESDAYS} width={160} height={36} />
              <p className="text-[13px] text-ink-700">{t(`${D}.historyNote`)}</p>
            </div>
          </Section>

          <Section title={t('aiShowcase.common.assumptions')}>
            <ul className="text-[13px] text-ink-700 list-disc ps-5 space-y-1">{f.scenario.rules.map(r => <li key={r.en}>{L(r)}</li>)}</ul>
            <Note>{t(`${D}.note`)}</Note>
          </Section>
        </div>
      )}
    </div>
  )
}

function Legend() {
  const { t } = useTranslation()
  return (
    <span className="flex items-center gap-3 text-caption text-ink-500">
      <span className="flex items-center gap-1"><span aria-hidden className="w-2.5 h-2.5 rounded-sm bg-border-brand" />{t(`${D}.legendScenario`)}</span>
      <span className="flex items-center gap-1"><span aria-hidden className="w-2.5 h-2.5 rounded-sm bg-ink-100" />{t(`${D}.legendBaseline`)}</span>
    </span>
  )
}
