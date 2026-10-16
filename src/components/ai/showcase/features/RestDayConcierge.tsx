import { useTranslation } from 'react-i18next'
import { Check, MapPin } from 'lucide-react'
import { Button } from '../../../Button'
import {
  PLACE, demoRestDaySource as source, partnerFor, planFor,
  type ActivityId, type Place, type RecoveryInputs, type RecoveryLevel, type TrainingLoad, type Weather,
} from '../../../../lib/ai/showcase/restDay'
import { Bars, Chips, Note, Processing, Section, Tag, useDay, useDemoState, useL, useList, useProcess } from '../kit'

const ID = 'client.rest-day-concierge' as const
const LOAD_WEEK: Record<TrainingLoad, number[]> = {
  light: [30, 0, 25, 0, 35, 0, 0], moderate: [55, 40, 0, 60, 45, 0, 0], high: [75, 70, 60, 0, 85, 80, 0],
}
const DAYS = ['Wed', 'Thu', 'Fri', 'Sat', 'Sun', 'Mon']

export function RestDayConcierge() {
  const { t } = useTranslation()
  const L = useL()
  const day = useDay()
  const list = useList()
  const [inputs, setInputs] = useDemoState<RecoveryInputs>(ID, 'inputs', source.initialInputs)
  const [attempt, setAttempt] = useDemoState(ID, 'attempt', 0)
  const [planned, setPlanned] = useDemoState<RecoveryInputs | null>(ID, 'planned', null)
  const [chosen, setChosen] = useDemoState<ActivityId | null>(ID, 'chosen', null)
  const [saved, setSaved] = useDemoState(ID, 'saved', false)
  const { busy, run } = useProcess()
  const set = <K extends keyof RecoveryInputs>(k: K, v: RecoveryInputs[K]) => { setInputs(i => ({ ...i, [k]: v })); setSaved(false) }

  const result = planned ? source.recommend(planned, attempt) : null
  // Choosing an alternative makes it the plan; the others stay to compare.
  const pick = result && chosen ? [result.pick, ...result.alternatives].find(x => x.activity.id === chosen) ?? result.pick : result?.pick
  const blocks = pick ? planFor(pick) : []
  const partner = pick ? partnerFor(pick) : null
  const stale = planned && JSON.stringify(planned) !== JSON.stringify(inputs)
  const minutes = (n: number) => t('aiShowcase.common.minutes', { n })

  function generate(nextAttempt: number) {
    run(t('aiShowcase.rest.preparing'), () => { setPlanned(inputs); setAttempt(nextAttempt); setChosen(null); setSaved(false) })
  }

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="text-caption text-ink-500">{t('aiShowcase.rest.restDay')}</p>
          <h3 className="text-h2 text-ink-900">{t('aiShowcase.rest.summary')}</h3>
        </div>
        <Tag>{t('aiShowcase.common.simulated')}</Tag>
      </div>

      <Section title={t('aiShowcase.rest.recovery')} aside={<Tag>{t('aiShowcase.rest.plannedHealth')}</Tag>} className="mt-4">
        <Chips label={t('aiShowcase.rest.recovery')} value={inputs.recovery} onChange={v => set('recovery', v as RecoveryLevel)}
          options={(['low', 'moderate', 'good'] as RecoveryLevel[]).map(v => ({ value: v, label: t(`aiShowcase.rest.recoveryLevel.${v}`) }))} />
      </Section>

      <Section title={t('aiShowcase.rest.last7')} aside={<span className="text-caption text-ink-500">{t('aiShowcase.rest.trainingMinutes')}</span>}>
        <Bars label={t('aiShowcase.rest.last7')} height={70}
          items={LOAD_WEEK[inputs.load].map((v, k) => ({ label: k === 6 ? t('aiShowcase.rest.today') : day(DAYS[k]), value: v, highlight: k === 6 }))} />
        <div className="mt-3">
          <Chips label={t('aiShowcase.rest.load')} value={inputs.load} onChange={v => set('load', v as TrainingLoad)}
            options={(['light', 'moderate', 'high'] as TrainingLoad[]).map(v => ({ value: v, label: t(`aiShowcase.rest.loadLevel.${v}`) }))} />
        </div>
      </Section>

      <Section title={t('aiShowcase.rest.time')}>
        <Chips label={t('aiShowcase.rest.time')} value={String(inputs.minutes)} onChange={v => set('minutes', Number(v))}
          options={[15, 30, 45, 60].map(m => ({ value: String(m), label: minutes(m) }))} />
      </Section>

      <Section title={t('aiShowcase.rest.weather')} aside={<Tag>{t('aiShowcase.rest.sampleForecast')}</Tag>}>
        <Chips label={t('aiShowcase.rest.weather')} value={inputs.weather} onChange={v => set('weather', v as Weather)}
          options={(['clear', 'hot', 'rain', 'windy'] as Weather[]).map(v => ({ value: v, label: t(`aiShowcase.rest.weatherKind.${v}`) }))} />
      </Section>

      <Section title={t('aiShowcase.rest.enjoy')}>
        <Chips multi label={t('aiShowcase.rest.enjoy')} value={inputs.preferred} onChange={v => set('preferred', v as ActivityId[])}
          options={source.activities().map(a => ({ value: a.id, label: L(a.name) }))} />
      </Section>

      <Section title={t('aiShowcase.rest.places')}>
        <Chips multi label={t('aiShowcase.rest.places')} value={inputs.places} onChange={v => set('places', v as Place[])}
          options={(['home', 'gym', 'studio', 'outdoors'] as Place[]).map(p => ({ value: p, label: L(PLACE[p]) }))} />
      </Section>

      <div className="mt-5">
        <Button fullWidth onClick={() => generate(0)} disabled={!!busy}>
          {planned ? (stale ? t('aiShowcase.rest.update') : t('aiShowcase.rest.again')) : t('aiShowcase.rest.plan')}
        </Button>
      </div>

      {busy && <Processing label={busy} />}

      {!busy && planned && !result && <p className="mt-4 text-[14px] text-ink-700">{t('aiShowcase.rest.nothing')}</p>}

      {!busy && result && pick && (
        <div className="mt-6 fl-fade-in">
          {stale && <p className="mb-3 text-caption text-amber-700">{t('aiShowcase.rest.stale')}</p>}
          <p className="text-caption text-ink-500">{t('aiShowcase.rest.suggested')}</p>
          <h3 className="text-h1 text-ink-900 mt-0.5">{L(pick.activity.name)}</h3>
          <dl className="mt-3 grid grid-cols-3 divide-x divide-ink-100 rtl:divide-x-reverse border-y border-ink-100 py-3">
            <div className="pe-3"><dd className="text-num-m text-ink-900 tabular-nums">{pick.minutes ? minutes(pick.minutes) : t('aiShowcase.rest.allDay')}</dd><dt className="text-caption text-ink-500">{t('aiShowcase.rest.duration')}</dt></div>
            <div className="px-3"><dd className="text-num-m text-ink-900">{L(pick.activity.intensity)}</dd><dt className="text-caption text-ink-500">{t('aiShowcase.rest.intensity')}</dt></div>
            <div className="ps-3"><dd className="text-num-m text-ink-900 truncate">{L(PLACE[pick.place])}</dd><dt className="text-caption text-ink-500">{t('aiShowcase.rest.where')}</dt></div>
          </dl>

          <Section title={t('aiShowcase.rest.why')} className="mt-5">
            <ul className="space-y-1.5 text-[14px] text-ink-700 list-disc ps-5">
              {(pick.reasons.length ? pick.reasons.map(L) : [t('aiShowcase.rest.fits')]).map(r => <li key={r}>{r}</li>)}
            </ul>
            {result.constraints.length > 0 && (
              <ul className="mt-2 space-y-1 text-caption text-amber-700">{result.constraints.map(c => <li key={c.en}>{L(c)}</li>)}</ul>
            )}
          </Section>

          <Section title={t('aiShowcase.rest.yourPlan')} aside={<span className="text-caption text-ink-500">{L(result.bestTime)}</span>}>
            <ol className="border-s-2 border-border-brand-subtle ms-1.5 space-y-3">
              {blocks.map(b => (
                <li key={b.label.en} className="ps-4 relative">
                  <span aria-hidden className="absolute -start-[7px] top-1.5 w-3 h-3 rounded-full bg-brand-fill" />
                  <p className="text-[14px] font-semibold text-ink-900">{L(b.label)}{b.minutes ? <span className="text-ink-500 font-medium"> · {minutes(b.minutes)}</span> : null}</p>
                  <p className="text-[13px] text-ink-700">{L(b.detail)}</p>
                </li>
              ))}
            </ol>
          </Section>

          {partner && (
            <div className="mt-5 rounded-card border p-3.5 flex gap-3">
              <MapPin size={18} className="text-brand shrink-0 mt-0.5" aria-hidden />
              <div className="min-w-0">
                <p className="text-[14px] font-semibold text-ink-900">{list([L(partner.name), L(partner.area)])}</p>
                <p className="text-caption text-ink-500">{L(partner.offer)}</p>
              </div>
            </div>
          )}

          {result.alternatives.length > 0 && (
            <Section title={t('aiShowcase.rest.other')}>
              <ul className="divide-y divide-ink-100">
                {[result.pick, ...result.alternatives].filter(a => a.activity.id !== pick.activity.id).map(a => (
                  <li key={a.activity.id} className="py-2.5 flex items-center justify-between gap-3">
                    <span className="min-w-0">
                      <span className="block text-[14px] font-semibold text-ink-900">{L(a.activity.name)}</span>
                      <span className="block text-caption text-ink-500">{a.minutes ? `${minutes(a.minutes)} · ` : ''}{L(a.activity.intensity)} · {L(PLACE[a.place])}</span>
                    </span>
                    <button type="button" onClick={() => { setChosen(a.activity.id); setSaved(false) }}
                      className="shrink-0 text-sm font-semibold text-brand">{t('aiShowcase.common.choose')}</button>
                  </li>
                ))}
              </ul>
            </Section>
          )}

          {result.notPossible.length > 0 && (
            <details className="mt-4 text-[13px] text-ink-700">
              <summary className="cursor-pointer text-ink-500 font-semibold">{t('aiShowcase.rest.notPossible', { n: result.notPossible.length })}</summary>
              <ul className="mt-2 space-y-1">{result.notPossible.map(n => <li key={n.activity.id}>{L(n.activity.name)}: {n.excluded && L(n.excluded)}</li>)}</ul>
            </details>
          )}

          <div className="mt-5 flex flex-wrap gap-2">
            {saved
              ? <p className="inline-flex items-center gap-1.5 text-sm font-semibold text-success"><Check size={16} aria-hidden /> {t('aiShowcase.rest.added')}</p>
              : <Button size="sm" onClick={() => setSaved(true)}>{t('aiShowcase.rest.addToday')}</Button>}
            <Button size="sm" variant="outline" onClick={() => generate(attempt + 1)}>{t('aiShowcase.rest.another')}</Button>
          </div>
          <Note>{t('aiShowcase.rest.disclaimer')}</Note>
        </div>
      )}
    </div>
  )
}
