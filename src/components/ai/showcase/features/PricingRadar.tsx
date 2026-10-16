import { useTranslation } from 'react-i18next'
import { Stepper } from '../../../CoachUI'
import {
  OBJECTIVES, SEGMENTS, demoPricingSource as source, median, promotions, scenario,
  type Objective, type PromoOption, type Segment,
} from '../../../../lib/ai/showcase/pricing'
import { Bars, Note, Row, Section, Select, Tag, signed, useDemoState, useL, useMoney } from '../kit'

const ID = 'gym.pricing-radar' as const
const R = 'aiShowcase.pricing'

export function PricingRadar() {
  const { t } = useTranslation()
  const L = useL()
  const money = useMoney()
  const own = source.own()
  const competitors = source.competitors()
  const [benchmarkId, setBenchmarkId] = useDemoState(ID, 'benchmark', 'forge')
  const [segment, setSegment] = useDemoState<Segment>(ID, 'segment', 'everyone')
  const [objective, setObjective] = useDemoState<Objective>(ID, 'objective', 'grow')
  const [price, setPrice] = useDemoState(ID, 'price', own.prices.monthly)
  const [members, setMembers] = useDemoState(ID, 'members', own.members)
  const benchmark = competitors.find(c => c.id === benchmarkId)!
  const s = scenario(price, members, benchmark)
  const promos = promotions(price, members, objective, segment)
  const med = median(competitors.map(c => c.prices.monthly))
  const n = (x: number) => x.toLocaleString('en-US')
  const pack = (p: { visits: number; price: number } | null) => (p ? t(`${R}.packOf`, { visits: p.visits, price: p.price }) : '–')
  const shortName = (x: { en: string; ar: string }) => L(x).replace(/^(The |ذا )/, '').split(' ')[0]

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${R}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${R}.hint`)}</p>
        </div>
        <Tag>{t(`${R}.fictional`)}</Tag>
      </div>

      <Section title={t(`${R}.nearby`)} className="mt-5" aside={<span className="text-caption text-ink-500 tabular-nums">{t(`${R}.median`, { n: med })}</span>}>
        <Bars label={t(`${R}.barsLabel`)} height={110} format={v => money(v)}
          items={[{ label: t(`${R}.you`), value: own.prices.monthly, highlight: true },
            ...competitors.map(c => ({ label: shortName(c.name), value: c.prices.monthly, highlight: c.id === benchmarkId }))]} />
        <div className="mt-4 overflow-x-auto -mx-4 px-4">
          <table className="w-full min-w-[440px] text-[13px]">
            <thead><tr className="text-ink-500">
              <th className="text-start font-medium py-2 pe-2">{t(`${R}.gym`)}</th><th className="text-end font-medium py-2 pe-2">{t(`${R}.monthly`)}</th>
              <th className="text-end font-medium py-2 pe-2">{t(`${R}.dropIn`)}</th><th className="text-end font-medium py-2">{t(`${R}.classPack`)}</th>
            </tr></thead>
            <tbody className="divide-y divide-ink-100 tabular-nums">
              <tr className="bg-surface-tint-1"><td className="py-2 pe-2 font-semibold text-ink-900">{t(`${R}.yourGym`)}</td>
                <td className="py-2 pe-2 text-end">{own.prices.monthly}</td><td className="py-2 pe-2 text-end">{own.prices.dropIn}</td>
                <td className="py-2 text-end">{pack(own.prices.classPack)}</td></tr>
              {competitors.map(c => (
                <tr key={c.id} className={c.id === benchmarkId ? 'font-semibold text-ink-900' : 'text-ink-700'}>
                  <td className="py-2 pe-2"><span className="block">{L(c.name)}</span><span className="block text-ink-500 font-normal">{L(c.type)} · {t('aiShowcase.pass.km', { n: c.km })}</span></td>
                  <td className="py-2 pe-2 text-end">{c.prices.monthly}</td><td className="py-2 pe-2 text-end">{c.prices.dropIn}</td>
                  <td className="py-2 text-end">{pack(c.prices.classPack)}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      </Section>

      <Section title={t(`${R}.benchmark`)}>
        <Select label={t(`${R}.compareAgainst`)} value={benchmarkId} onChange={setBenchmarkId}
          options={competitors.map(c => ({ value: c.id, label: L(c.name) }))} />
        <p className="text-[13px] text-ink-700 mt-2">{benchmark.services.map(L).join(' · ')}</p>
        <p className="text-[13px] text-ink-500 mt-0.5">{t(`${R}.currentOffer`, { offer: benchmark.promo ? L(benchmark.promo) : t(`${R}.noneListed`) })}</p>
      </Section>

      <Section title={t(`${R}.testPrice`)}>
        <label className="block">
          <span className="flex justify-between text-[14px]"><span className="text-ink-700">{t(`${R}.monthlyPrice`)}</span><span className="font-semibold text-ink-900 tabular-nums">{money(price)}</span></span>
          <input type="range" min={500} max={2000} step={25} value={price} onChange={e => setPrice(Number(e.target.value))}
            className="w-full mt-2 accent-[var(--color-brand-fill)]" aria-label={t(`${R}.priceLabel`)} data-price />
        </label>
        <p className="text-caption text-ink-500 mt-3 mb-1.5">{t(`${R}.membersAssumption`)}</p>
        <Stepper label={t(`${R}.expectedMembers`)} value={members} onChange={setMembers} min={1} max={2000} suffix={t(`${R}.membersSuffix`)} />
        <div className="mt-4" data-rows>
          <Row label={t(`${R}.revenueToday`)}><bdi>{money(s.currentRevenue)}</bdi> <span className="text-ink-500">(<bdi>{own.prices.monthly} × {own.members}</bdi>)</span></Row>
          <Row label={t(`${R}.revenueAt`)}><bdi>{money(s.scenarioRevenue)}</bdi> <span className="text-ink-500">(<bdi>{price} × {members}</bdi>)</span></Row>
          <Row label={t(`${R}.difference`)}><span className={s.difference < 0 ? 'text-amber-700 font-semibold' : s.difference > 0 ? 'text-brand font-semibold' : ''}>{t(`${R}.perMonth`, { amount: t('common.currency.egp', { amount: signed(s.difference) }) })}</span></Row>
          <Row label={t(`${R}.toMatch`)}>{n(s.breakEvenMembers)} <span className="text-ink-500">(<bdi>{n(s.currentRevenue)} ÷ {price}</bdi>)</span></Row>
          <Row label={t(`${R}.vsBenchmark`, { name: L(benchmark.name) })}><bdi>{signed(s.vsBenchmark.amount)} ({signed(s.vsBenchmark.pct)}%)</bdi></Row>
          <Row label={t(`${R}.vsMedian`)}><bdi>{signed(s.vsMedian.amount)}</bdi></Row>
        </div>
        <Note>{t(`${R}.revenueNote`)}</Note>
      </Section>

      <Section title={t(`${R}.promotions`)}>
        <div className="grid grid-cols-2 gap-2">
          <Select label={t(`${R}.segment`)} value={segment} onChange={v => setSegment(v as Segment)}
            options={SEGMENTS.map(k => ({ value: k, label: t(`${R}.segmentName.${k}`) }))} />
          <Select label={t(`${R}.goal`)} value={objective} onChange={v => setObjective(v as Objective)}
            options={OBJECTIVES.map(k => ({ value: k, label: t(`${R}.objective.${k}`) }))} />
        </div>
        <ul className="mt-3 space-y-2">
          {promos.map(p => <Promo key={p.id} p={p} />)}
        </ul>
        <Note>{t(`${R}.decisionNote`)}</Note>
      </Section>
    </div>
  )
}

function Promo({ p }: { p: PromoOption }) {
  const { t } = useTranslation()
  const base = `${R}.promo.${p.id}`
  const values = Object.fromEntries(Object.entries(p).map(([k, v]) => [k, typeof v === 'number' ? v.toLocaleString('en-US') : v]))
  return (
    <li className="rounded-card border p-3.5" data-promo={p.id}>
      <p className="text-h3 text-ink-900">{t(`${base}.name`)}</p>
      <p className="text-[14px] text-brand font-semibold mt-0.5">{t(`${base}.offer`, values)}</p>
      <p className="text-[13px] text-ink-700 mt-1.5">{t(`${base}.working`, values)}</p>
      <p className="text-[13px] text-ink-500 mt-1">{t(`${R}.tradeOff`, { text: t(`${base}.tradeOff`) })}</p>
    </li>
  )
}
