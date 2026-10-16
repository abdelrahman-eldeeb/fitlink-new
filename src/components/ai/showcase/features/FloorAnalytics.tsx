import { useTranslation } from 'react-i18next'
import { Segmented } from '../../../Segmented'
import {
  CATEGORIES, DAYS, PERIODS, demoTrafficSource as source,
  type Day, type EquipmentCategory, type Period, type Range, type Recommendation,
} from '../../../../lib/ai/showcase/traffic'
import { Bars, Chips, Meter, Note, Section, Select, Tag, useDay, useDemoState, useL, useList } from '../kit'

const ID = 'gym.traffic-analytics' as const
const T = 'aiShowcase.floor'
const pct = (x: number) => `${Math.round(x * 100)}%`

export function FloorAnalytics() {
  const { t } = useTranslation()
  const L = useL()
  const day = useDay()
  const list = useList()
  const [period, setPeriod] = useDemoState<Period>(ID, 'period', 'evening')
  const [weekday, setWeekday] = useDemoState<Day>(ID, 'day', 'Mon')
  const [range, setRange] = useDemoState<Range>(ID, 'range', 'last-4-weeks')
  const [category, setCategory] = useDemoState<EquipmentCategory | 'all'>(ID, 'category', 'all')
  const [zoneId, setZoneId] = useDemoState<string>(ID, 'zone', 'free')
  const [comparePeriod, setComparePeriod] = useDemoState<Period | 'none'>(ID, 'compare', 'morning')
  const floor = source.read(period, weekday, range, category)
  const other = comparePeriod === 'none' || comparePeriod === period ? null : source.read(comparePeriod, weekday, range, category)
  const zone = floor.zones.find(z => z.zone.id === zoneId) ?? floor.zones[0]
  const relevant = (id: string) => category === 'all' || (floor.zones.find(z => z.zone.id === id)?.equipment.length ?? 0) > 0
  const periodLabel = (p: Period) => t(`${T}.period.${p}`)
  const recommendation = (r: Recommendation) => r.id === 'small-groups'
    ? t(`${T}.rec.small-groups`, { zones: list(r.zones.map(L)) }) : t(`${T}.rec.${r.id}`)

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${T}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${T}.hint`)}</p>
        </div>
        <Tag>{t(`${T}.demoData`)}</Tag>
      </div>

      <div className="mt-4">
        <Segmented value={period} onChange={v => setPeriod(v as Period)} options={PERIODS.map(p => ({ value: p.id, label: periodLabel(p.id) }))} />
      </div>
      <div className="mt-3">
        <Chips label={t(`${T}.dayOfWeek`)} value={weekday} onChange={v => setWeekday(v as Day)} options={DAYS.map(d => ({ value: d, label: day(d, true) }))} />
      </div>
      <div className="grid grid-cols-2 gap-2 mt-3">
        <Select label={t(`${T}.timePeriod`)} value={range} onChange={v => setRange(v as Range)}
          options={[{ value: 'this-week', label: t(`${T}.thisWeek`) }, { value: 'last-4-weeks', label: t(`${T}.fourWeek`) }]} />
        <Select label={t(`${T}.equipment`)} value={category} onChange={v => setCategory(v as EquipmentCategory | 'all')}
          options={[{ value: 'all', label: t(`${T}.allEquipment`) }, ...CATEGORIES.map(c => ({ value: c, label: t(`${T}.category.${c}`) }))]} />
      </div>

      <figure className="mt-4">
        <svg viewBox="0 0 360 240" className="w-full h-auto rounded-card border bg-surface" role="group" direction="ltr"
          aria-label={t(`${T}.mapLabel`, { period: periodLabel(period), day: day(weekday, true) })}>
          {floor.zones.map(z => {
            const { x, y, w, h } = z.zone.rect
            const on = z.zone.id === zone.zone.id
            const dim = !relevant(z.zone.id)
            return (
              <g key={z.zone.id} role="button" tabIndex={0} aria-pressed={on} data-zone={z.zone.id}
                aria-label={t(`${T}.zoneLabel`, { name: L(z.zone.name), pct: pct(z.occupancy) })}
                onClick={() => setZoneId(z.zone.id)}
                onKeyDown={e => { if (e.key === 'Enter' || e.key === ' ') { e.preventDefault(); setZoneId(z.zone.id) } }}
                className="cursor-pointer focus:outline-none" opacity={dim ? 0.35 : 1}>
                <rect x={x} y={y} width={w} height={h} rx={8} fill="var(--color-page)" />
                <rect x={x} y={y} width={w} height={h} rx={8} fill={z.occupancy >= 0.85 ? 'var(--amber-500)' : 'var(--color-brand-fill)'}
                  fillOpacity={0.12 + z.occupancy * 0.7} stroke={on ? 'var(--ink-900)' : 'var(--color-border)'} strokeWidth={on ? 2.5 : 1} />
                <text x={x + 8} y={y + 18} fontSize="11" fontWeight="600" fill="var(--ink-900)">{L(z.zone.short)}</text>
                <text x={x + 8} y={y + 38} fontSize="18" fontWeight="700" fill="var(--ink-900)">{pct(z.occupancy)}</text>
                <text x={x + 8} y={y + 52} fontSize="10" fill="var(--ink-700)">{z.people} / {z.zone.capacity}</text>
              </g>
            )
          })}
        </svg>
        <figcaption className="mt-2 flex items-center justify-between gap-3 text-caption text-ink-500">
          <span>{t(`${T}.legend`)}</span>
          <span className="tabular-nums shrink-0">{t(`${T}.average`, { pct: pct(floor.average) })}</span>
        </figcaption>
      </figure>

      <Section title={L(zone.zone.name)} className="mt-6" aside={<span className="text-caption text-ink-500">{list([periodLabel(period), day(weekday, true)])}</span>}>
        <div className="grid grid-cols-3 divide-x divide-ink-100 rtl:divide-x-reverse border-y border-ink-100 py-3">
          <div className="pe-3"><p className="text-num-l text-ink-900 tabular-nums">{pct(zone.occupancy)}</p><p className="text-caption text-ink-500">{t(`${T}.estOccupancy`)}</p></div>
          <div className="px-3"><p className="text-num-l text-ink-900 tabular-nums">{zone.people}</p><p className="text-caption text-ink-500">{t(`${T}.ofPeople`, { n: zone.zone.capacity })}</p></div>
          <div className="ps-3"><p className="text-num-l text-ink-900 tabular-nums"><bdi>{zone.relativeDemand.toFixed(1)}×</bdi></p><p className="text-caption text-ink-500">{t(`${T}.vsAverage`)}</p></div>
        </div>
        <p className="text-caption text-ink-500 mt-4 mb-2">{t(`${T}.utilisation`)}</p>
        {zone.equipment.length === 0 ? <p className="text-[14px] text-ink-500">{t(`${T}.noneHere`, { category: t(`${T}.category.${category}`) })}</p> : (
          <div className="space-y-2.5">
            {zone.equipment.map(e => <Meter key={e.id} label={L(e.name)} value={e.utilization} tone={e.utilization >= 0.85 ? 'amber' : 'brand'} />)}
          </div>
        )}
        <p className="text-caption text-ink-500 mt-5 mb-2">{t(`${T}.throughDay`)}</p>
        <Bars label={t(`${T}.throughDay`)} height={70} format={v => `${v}%`}
          items={PERIODS.map((p, k) => ({ label: periodLabel(p.id), value: Math.round(zone.byPeriod[k] * 100), highlight: p.id === period }))} />
        <p className="text-caption text-ink-500 mt-4 mb-2">{t(`${T}.acrossWeek`, { period: periodLabel(period) })}</p>
        <Bars label={t(`${T}.acrossWeek`, { period: periodLabel(period) })} height={70} format={v => `${v}%`}
          items={DAYS.map((d, k) => ({ label: day(d), value: Math.round(zone.byDay[k] * 100), highlight: d === weekday }))} />
        <p className="text-caption text-ink-500 mt-4 mb-2">{t(`${T}.otherZones`)}</p>
        <div className="space-y-2">
          {[...floor.zones].sort((a, b) => b.occupancy - a.occupancy).map(z => (
            <Meter key={z.zone.id} label={L(z.zone.name)} value={z.occupancy} tone={z.zone.id === zone.zone.id ? 'brand' : 'muted'} />
          ))}
        </div>
      </Section>

      <Section title={t(`${T}.comparePeriods`)}>
        <Select label={t(`${T}.compareWith`, { period: periodLabel(period) })} value={comparePeriod} onChange={v => setComparePeriod(v as Period | 'none')}
          options={[{ value: 'none', label: t('aiShowcase.common.noComparison') }, ...PERIODS.filter(p => p.id !== period).map(p => ({ value: p.id, label: periodLabel(p.id) }))]} />
        {other && (
          <ul className="mt-3 divide-y divide-ink-100">
            {floor.zones.map((z, k) => {
              const d = Math.round((z.occupancy - other.zones[k].occupancy) * 100)
              return (
                <li key={z.zone.id} className="py-2 flex items-center justify-between gap-3 text-[14px]">
                  <span className="text-ink-900">{L(z.zone.name)}</span>
                  <span className="tabular-nums text-ink-500"><bdi>{pct(other.zones[k].occupancy)} → <span className="text-ink-900">{pct(z.occupancy)}</span></bdi>
                    <span className={`ms-2 font-semibold ${d > 0 ? 'text-brand' : d < 0 ? 'text-amber-700' : 'text-ink-500'}`}><bdi>{t('aiShowcase.common.points', { n: `${d > 0 ? '+' : ''}${d}` })}</bdi></span></span>
                </li>
              )
            })}
          </ul>
        )}
      </Section>

      <Section title={t(`${T}.summary`)}>
        <p className="text-caption text-ink-500 mb-1">{t(`${T}.busiest`)}</p>
        <p className="text-[14px] text-ink-900">{floor.hot.length ? floor.hot.map(h => `${L(h.item)} ${pct(h.utilization)}`).join(' · ') : t(`${T}.noneSelection`)}</p>
        <p className="text-caption text-ink-500 mt-3 mb-1">{t(`${T}.constraints`)}</p>
        <p className="text-[14px] text-ink-900" data-constrained>{floor.constrained.length ? floor.constrained.map(z => `${L(z.zone.name)} ${pct(z.occupancy)}`).join(' · ') : t(`${T}.noConstraint`)}</p>
        <p className="text-caption text-ink-500 mt-3 mb-1">{t(`${T}.underused`)}</p>
        <p className="text-[14px] text-ink-900">{floor.underused.length ? floor.underused.map(z => `${L(z.zone.name)} ${pct(z.occupancy)}`).join(' · ') : t(`${T}.none`)}</p>
        <p className="text-caption text-ink-500 mt-4 mb-1">{t(`${T}.layoutIdeas`)} <Tag>{t(`${T}.illustrative`)}</Tag></p>
        <ul className="text-[14px] text-ink-700 list-disc ps-5 space-y-1">{floor.recommendations.map(r => <li key={r.id}>{recommendation(r)}</li>)}</ul>
        <Note>{t(`${T}.note`)}</Note>
      </Section>
    </div>
  )
}
