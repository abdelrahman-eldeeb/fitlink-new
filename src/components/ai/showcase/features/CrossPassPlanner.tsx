import { useTranslation } from 'react-i18next'
import { Check } from 'lucide-react'
import { Button } from '../../../Button'
import {
  ACTIVITIES, CREDITS_PER_VISIT, DAYS, PASS_TIERS, WEEKS_PER_MONTH, demoCrossPassSource as source,
  type ActivityId, type Day, type FacilityCost, type PlanInputs, type PlanResult,
} from '../../../../lib/ai/showcase/crossPass'
import { Chips, Note, Processing, Section, Select, Tag, useDay, useDemoState, useL, useList, useMoney, useProcess } from '../kit'

const ID = 'client.cross-pass-optimizer' as const

export function CrossPassPlanner() {
  const { t } = useTranslation()
  const L = useL()
  const day = useDay()
  const money = useMoney()
  const list = useList()
  const facilities = source.facilities()
  const [inputs, setInputs] = useDemoState<PlanInputs>(ID, 'inputs', source.initialInputs)
  const [planned, setPlanned] = useDemoState<PlanInputs | null>(ID, 'planned', null)
  const { busy, run } = useProcess()
  const result: PlanResult | null = planned ? source.plan(planned) : null
  const stale = planned && JSON.stringify(planned) !== JSON.stringify(inputs)
  const activityOn = (d: Day) => inputs.sessions.find(s => s.day === d)?.activity ?? ''
  const act = (a: ActivityId) => t(`aiShowcase.pass.activity.${a}`)
  const areas = [...new Map(facilities.map(f => [f.area.en, f.area])).values()]

  function setDay(d: Day, a: ActivityId | '') {
    setInputs(i => ({ ...i, sessions: [...i.sessions.filter(s => s.day !== d), ...(a ? [{ day: d, activity: a }] : [])]
      .sort((x, y) => DAYS.indexOf(x.day) - DAYS.indexOf(y.day)) }))
  }
  const plan = () => run(t('aiShowcase.pass.comparing'), () => setPlanned(inputs))

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t('aiShowcase.pass.title')}</h3>
          <p className="text-caption text-ink-500 mt-1">{t('aiShowcase.pass.hint')}</p>
        </div>
        <Tag>{t('aiShowcase.pass.demoPrices')}</Tag>
      </div>

      <Section title={t('aiShowcase.pass.week')} className="mt-5"
        aside={<span className="text-caption text-ink-500 tabular-nums">{t('aiShowcase.pass.perWeek', { n: inputs.sessions.length })}</span>}>
        <ul className="divide-y divide-ink-100">
          {DAYS.map(d => (
            <li key={d} className="flex items-center gap-3 py-1.5">
              <span className="w-12 text-[14px] font-semibold text-ink-900">{day(d)}</span>
              <Select label={t('aiShowcase.pass.dayActivity', { day: day(d, true) })} hideLabel value={activityOn(d)} onChange={v => setDay(d, v as ActivityId | '')} className="flex-1"
                options={[{ value: '', label: t('aiShowcase.pass.restDay') }, ...ACTIVITIES.map(a => ({ value: a, label: act(a) }))]} />
            </li>
          ))}
        </ul>
      </Section>

      <Section title={t('aiShowcase.pass.budgetTravel')}>
        <label className="block">
          <span className="flex justify-between text-[14px]"><span className="text-ink-700">{t('aiShowcase.pass.budget')}</span><span className="font-semibold text-ink-900 tabular-nums">{money(inputs.budget)}</span></span>
          <input type="range" min={1000} max={5000} step={100} value={inputs.budget} aria-label={t('aiShowcase.pass.budget')}
            onChange={e => setInputs(i => ({ ...i, budget: Number(e.target.value) }))}
            className="w-full mt-2 accent-[var(--color-brand-fill)]" />
        </label>
        <p className="text-caption text-ink-500 mt-3 mb-1.5">{t('aiShowcase.pass.furthest')}</p>
        <Chips label={t('aiShowcase.pass.furthest')} value={String(inputs.maxKm)} onChange={v => setInputs(i => ({ ...i, maxKm: Number(v) }))}
          options={[3, 5, 7].map(k => ({ value: String(k), label: t('aiShowcase.pass.km', { n: k }) }))} />
        <Select label={t('aiShowcase.pass.area')} value={inputs.preferredArea} onChange={v => setInputs(i => ({ ...i, preferredArea: v }))} className="mt-3"
          options={[{ value: 'any', label: t('aiShowcase.pass.anyArea') }, ...areas.map(a => ({ value: a.en, label: L(a) }))]} />
      </Section>

      <div className="mt-5">
        <Button fullWidth disabled={!!busy || inputs.sessions.length === 0} onClick={plan}>
          {inputs.sessions.length === 0 ? t('aiShowcase.pass.addSession') : planned ? (stale ? t('aiShowcase.pass.recalculate') : t('aiShowcase.pass.again')) : t('aiShowcase.pass.build')}
        </Button>
      </div>
      {busy && <Processing label={busy} />}
      {!busy && result && <Result result={result} inputs={planned!} stale={!!stale} />}

      <Section title={t('aiShowcase.pass.partners')} className="mt-8" aside={<Tag>{t('aiShowcase.pass.fictional')}</Tag>}>
        <div className="overflow-x-auto -mx-4 px-4">
          <table className="w-full min-w-[460px] text-[13px]">
            <thead><tr className="text-ink-500">
              <th className="text-start font-medium py-2 pe-2">{t('aiShowcase.pass.gym')}</th><th className="text-start font-medium py-2 pe-2">{t('aiShowcase.pass.dropIn')}</th>
              <th className="text-start font-medium py-2 pe-2">{t('aiShowcase.pass.pack')}</th><th className="text-start font-medium py-2">{t('aiShowcase.pass.monthly')}</th>
            </tr></thead>
            <tbody className="divide-y divide-ink-100">
              {facilities.map(f => (
                <tr key={f.id} className="align-top">
                  <td className="py-2 pe-2"><span className="font-semibold text-ink-900">{L(f.name)}</span>
                    <span className="block text-ink-500">{list([L(f.area), t('aiShowcase.pass.km', { n: f.km })])} · {L(f.hours)}</span>
                    {f.restriction && <span className="block text-ink-500">{L(f.restriction)}</span>}</td>
                  <td className="py-2 pe-2 text-ink-700">{Object.entries(f.dropIn).map(([a, p]) => <span key={a} className="block">{act(a as ActivityId)} <bdi className="tabular-nums">{p}</bdi></span>)}</td>
                  <td className="py-2 pe-2 text-ink-700 tabular-nums">{f.pack ? t('aiShowcase.pass.packOf', { visits: f.pack.visits, price: f.pack.price }) : '–'}</td>
                  <td className="py-2 text-ink-900 tabular-nums">{f.membership}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Section>
    </div>
  )
}

function Result({ result: r, inputs, stale }: { result: PlanResult; inputs: PlanInputs; stale: boolean }) {
  const { t } = useTranslation()
  const L = useL()
  const day = useDay()
  const money = useMoney()
  const list = useList()
  const act = (a: ActivityId) => t(`aiShowcase.pass.activity.${a}`)
  const tier = r.pass.tier
  const best = r.cheapest === 'pass' && tier ? tier.price : r.individualTotal
  const working = (l: FacilityCost) => l.method === 'membership' ? t('aiShowcase.pass.membershipWorking')
    : l.method === 'pack' ? t('aiShowcase.pass.packWorking', { packs: l.packs, visits: l.facility.pack!.visits, price: l.facility.pack!.price })
    : l.dropIns.map(d => `${d.visits} × ${d.price}`).join(' + ')
  return (
    <div className="mt-6 fl-fade-in">
      {stale && <p className="mb-3 text-caption text-amber-700">{t('aiShowcase.pass.stale')}</p>}
      <p className="text-caption text-ink-500">{t('aiShowcase.pass.cheapest', { n: r.visits })}</p>
      <p className="mt-1 flex items-baseline gap-2"><span className="text-num-xl text-ink-900 tabular-nums">{best.toLocaleString('en-US')}</span>
        <span className="text-h3 text-ink-500 font-medium">{t('aiShowcase.pass.perMonth')}</span></p>
      <p className={`text-[14px] font-semibold mt-1 ${r.withinBudget ? 'text-success' : 'text-amber-700'}`}>
        {r.withinBudget ? <span className="inline-flex items-center gap-1"><Check size={15} aria-hidden /> {t('aiShowcase.pass.within', { budget: money(inputs.budget) })}</span>
          : t('aiShowcase.pass.over', { amount: money(best - inputs.budget) })}
      </p>

      <Section title={t('aiShowcase.pass.options')} className="mt-5">
        <ul className="divide-y divide-ink-100 border-y border-ink-100">
          <li className="py-3 flex justify-between gap-3 text-[14px]"><span className="text-ink-700">{t('aiShowcase.pass.allDropIn')}</span><span className="tabular-nums text-ink-900">{money(r.dropInTotal)}</span></li>
          <li className="py-3 flex justify-between gap-3 text-[14px]">
            <span><span className="text-ink-900 font-semibold">{t('aiShowcase.pass.direct')}</span><span className="block text-caption text-ink-500">{t('aiShowcase.pass.directHint')}</span></span>
            <span className="tabular-nums text-ink-900 font-semibold">{money(r.individualTotal)}</span>
          </li>
          <li className="py-3 flex justify-between gap-3 text-[14px]">
            <span><span className="text-ink-900 font-semibold">{t('aiShowcase.pass.crossPass')}</span>
              <span className="block text-caption text-ink-500">{tier ? t('aiShowcase.pass.tierFor', { tier: tier.credits, credits: r.pass.credits })
                : t('aiShowcase.pass.aboveTiers', { credits: r.pass.credits, max: PASS_TIERS[PASS_TIERS.length - 1].credits })}</span></span>
            <span className="tabular-nums text-ink-900 font-semibold">{tier ? money(tier.price) : t('aiShowcase.pass.notOffered')}</span>
          </li>
        </ul>
        {r.passSaving !== null && (
          <p className={`mt-2 text-[14px] ${r.passSaving > 0 ? 'text-success font-semibold' : 'text-ink-700'}`} data-saving={r.passSaving}>
            {r.passSaving > 0 ? t('aiShowcase.pass.saves', { amount: money(r.passSaving) })
              : r.passSaving === 0 ? t('aiShowcase.pass.same')
              : t('aiShowcase.pass.costsMore', { amount: money(-r.passSaving) })}
          </p>
        )}
      </Section>

      <Section title={t('aiShowcase.pass.placed')}>
        <ul className="divide-y divide-ink-100">
          {inputs.sessions.map(s => {
            const f = r.assignment[s.activity]
            return (
              <li key={s.day} className="py-2.5 flex items-start gap-3">
                <span className="w-12 text-[14px] font-semibold text-ink-900">{day(s.day)}</span>
                <span className="flex-1 min-w-0">
                  <span className="block text-[14px] text-ink-900">{act(s.activity)}</span>
                  {f ? <span className="block text-caption text-ink-500">{list([L(f.name), L(f.area)])} · {L(f.hours)}{f.restriction ? ` · ${L(f.restriction)}` : ''}</span>
                    : <span className="block text-caption text-amber-700">{t('aiShowcase.pass.noGym', { km: inputs.maxKm })}</span>}
                </span>
              </li>
            )
          })}
        </ul>
      </Section>

      {r.lines.length > 0 && (
        <Section title={t('aiShowcase.pass.payingDirect')}>
          <ul className="divide-y divide-ink-100">
            {r.lines.map(l => (
              <li key={l.facility.id} className="py-2.5 flex justify-between gap-3">
                <span className="min-w-0">
                  <span className="block text-[14px] font-semibold text-ink-900">{L(l.facility.name)}</span>
                  <span className="block text-caption text-ink-500">{list(l.activities.map(act))} · {t('aiShowcase.pass.visits', { n: l.visits })} · {t(`aiShowcase.pass.method.${l.method}`)}</span>
                  <span className="block text-caption text-ink-500 tabular-nums"><bdi>{working(l)}</bdi></span>
                </span>
                <span className="text-num-m text-ink-900 tabular-nums shrink-0">{l.cost.toLocaleString('en-US')}</span>
              </li>
            ))}
          </ul>
        </Section>
      )}

      <Section title={t('aiShowcase.common.assumptions')}>
        <ul className="text-[13px] text-ink-700 space-y-1 list-disc ps-5">
          <li>{t('aiShowcase.pass.a1', { n: WEEKS_PER_MONTH })}</li>
          <li>{t('aiShowcase.pass.a2')}</li>
          <li>{t('aiShowcase.pass.a3')}</li>
          <li>{t('aiShowcase.pass.a4', {
            heavy: list(ACTIVITIES.filter(a => CREDITS_PER_VISIT[a] > 1).map(a => t('aiShowcase.pass.credits', { activity: act(a), n: CREDITS_PER_VISIT[a] }))),
            tiers: list(PASS_TIERS.map(x => t('aiShowcase.pass.tier', { credits: x.credits, price: x.price }))) })}</li>
        </ul>
        <Note>{t('aiShowcase.pass.fictionalNote')}</Note>
      </Section>
    </div>
  )
}
