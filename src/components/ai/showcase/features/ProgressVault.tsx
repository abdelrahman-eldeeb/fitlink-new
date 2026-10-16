import { useTranslation } from 'react-i18next'
import { Award, X } from 'lucide-react'
import { useLanguage } from '../../../../context/LanguageContext'
import {
  BRANDS, DEMO_TODAY, GROUP_LABEL, KIND, demoVaultSource as source, estimatedMax, filterRecords, personalRecords, volume,
  type Comparability, type TrainingRecord, type VaultFilters,
} from '../../../../lib/ai/showcase/vault'
import { Note, Section, Select, Tag, useDemoState, useL } from '../kit'

const ID = 'client.progress-vault' as const
const START = Date.parse('2026-01-01'), END = Date.parse('2026-10-31')
const SERIES_COLORS = ['var(--color-brand-fill)', 'var(--amber-500)', 'var(--ink-500)', 'var(--color-border-brand)']

const STATUS_STYLE: Record<Comparability, string> = {
  direct: 'bg-success-tint text-success', limited: 'bg-amber-50 text-amber-800', 'not-comparable': 'bg-ink-100 text-ink-700',
}

function useDate() {
  const { locale } = useLanguage()
  return (d: string, opts: Intl.DateTimeFormatOptions = { day: 'numeric', month: 'short' }) =>
    new Date(d + 'T00:00:00').toLocaleDateString(locale ?? 'en-GB', opts)
}

export function ProgressVault() {
  const { t } = useTranslation()
  const L = useL()
  const fmtDate = useDate()
  const gyms = source.gyms()
  const all = source.records()
  const [filters, setFilters] = useDemoState<VaultFilters>(ID, 'filters', { gym: 'all', group: 'all', brand: 'all', range: 'all', category: 'all' })
  const [selected, setSelected] = useDemoState<string[]>(ID, 'selected', [])
  const [showFactor, setShowFactor] = useDemoState(ID, 'factor', false)
  const [trendGroup, setTrendGroup] = useDemoState(ID, 'trend', 'squat')
  const set = <K extends keyof VaultFilters>(k: K, v: VaultFilters[K]) => setFilters(f => ({ ...f, [k]: v }))

  const records = filterRecords(all, filters)
  const prs = personalRecords(all)
  const gymName = (id: string) => L(gyms.find(g => g.id === id)?.name ?? { en: id, ar: id })
  const pair = selected.map(id => all.find(r => r.id === id)!).filter(Boolean)
  const comparison = pair.length === 2 ? source.compare(pair[0], pair[1]) : null
  const kg = (n: number) => t('aiShowcase.common.kg', { n })
  const months = [0, 3, 6, 9].map(m => fmtDate(`2026-${String(m + 1).padStart(2, '0')}-01`, { month: 'short' }))

  function toggle(id: string) {
    setShowFactor(false)
    setSelected(s => s.includes(id) ? s.filter(x => x !== id) : s.length >= 2 ? [s[1], id] : [...s, id])
  }

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t('aiShowcase.vault.title')}</h3>
          <p className="text-[14px] text-ink-700 mt-1">{t('aiShowcase.vault.moat')}</p>
        </div>
        <Tag>{t('aiShowcase.vault.demoRecords')}</Tag>
      </div>

      <Section title={t('aiShowcase.vault.where')} className="mt-5">
        <div dir="ltr" className="relative h-9 rounded-input bg-ink-100 overflow-hidden" role="img"
          aria-label={gyms.map(g => t('aiShowcase.vault.stint', { gym: L(g.name), from: fmtDate(g.from), to: g.to ? fmtDate(g.to) : t('aiShowcase.vault.now') })).join('; ')}>
          {gyms.map(g => {
            const a = (Date.parse(g.from) - START) / (END - START)
            const b = (Date.parse(g.to ?? DEMO_TODAY) - START) / (END - START)
            return (
              <div key={g.id} className="absolute inset-y-0 flex items-center px-2 text-[11px] font-semibold text-on-fill truncate border-e border-surface"
                style={{ left: `${a * 100}%`, width: `${(b - a) * 100}%`, background: 'var(--color-brand-fill)' }}>
                {L(g.name)}
              </div>
            )
          })}
        </div>
        <div dir="ltr" className="flex justify-between text-[10px] text-ink-500 mt-1 tabular-nums">{months.map(m => <span key={m}>{m}</span>)}</div>
      </Section>

      <dl className="mt-5 grid grid-cols-4 divide-x divide-ink-100 rtl:divide-x-reverse">
        {[
          [t('aiShowcase.vault.records'), records.length],
          [t('aiShowcase.vault.gyms'), new Set(records.map(r => r.gymId)).size],
          [t('aiShowcase.vault.prs'), records.filter(r => prs.has(r.id)).length],
          [t('aiShowcase.vault.volume'), t('aiShowcase.vault.tonnes', { n: Math.round(records.reduce((s, r) => s + volume(r), 0) / 1000) })],
        ].map(([label, value], k) => (
          <div key={String(label)} className={k === 0 ? 'pe-3' : 'px-3'}>
            <dd className="text-num-l text-ink-900 tabular-nums">{value}</dd>
            <dt className="text-caption text-ink-500 mt-1">{label}</dt>
          </div>
        ))}
      </dl>

      <Section title={t('aiShowcase.vault.progress')} className="mt-6"
        aside={<Select label={t('aiShowcase.vault.exercise')} hideLabel value={trendGroup} onChange={setTrendGroup} className="w-36"
          options={Object.entries(GROUP_LABEL).map(([value, label]) => ({ value, label: L(label) }))} />}>
        <Trend records={all.filter(r => r.group === trendGroup)} gymName={gymName} />
      </Section>

      <Section title={t('aiShowcase.vault.records')}>
        <div className="grid grid-cols-2 gap-2">
          <Select label={t('aiShowcase.vault.gym')} value={filters.gym} onChange={v => set('gym', v)}
            options={[{ value: 'all', label: t('aiShowcase.vault.allGyms') }, ...gyms.map(g => ({ value: g.id, label: L(g.name) }))]} />
          <Select label={t('aiShowcase.vault.exercise')} value={filters.group} onChange={v => set('group', v)}
            options={[{ value: 'all', label: t('aiShowcase.vault.allExercises') }, ...Object.entries(GROUP_LABEL).map(([value, label]) => ({ value, label: L(label) }))]} />
          <Select label={t('aiShowcase.vault.brand')} value={filters.brand} onChange={v => set('brand', v)}
            options={[{ value: 'all', label: t('aiShowcase.vault.allBrands') }, ...BRANDS.map(b => ({ value: b, label: b === 'Any' ? t('aiShowcase.vault.freeWeights') : b }))]} />
          <Select label={t('aiShowcase.vault.range')} value={filters.range} onChange={v => set('range', v as VaultFilters['range'])}
            options={[{ value: 'all', label: t('aiShowcase.vault.thisYear') }, { value: '90d', label: t('aiShowcase.vault.last90') }, { value: '30d', label: t('aiShowcase.vault.last30') }]} />
          <Select label={t('aiShowcase.vault.category')} value={filters.category} onChange={v => set('category', v as VaultFilters['category'])} className="col-span-2"
            options={[{ value: 'all', label: t('aiShowcase.vault.allTraining') }, { value: 'strength', label: t('aiShowcase.vault.strength') }, { value: 'hypertrophy', label: t('aiShowcase.vault.hypertrophy') }]} />
        </div>
        <p className="text-caption text-ink-500 mt-3">{t('aiShowcase.vault.tickTwo')}</p>
        {records.length === 0 ? (
          <p className="py-6 text-center text-[14px] text-ink-500">{t('aiShowcase.vault.noRecords')}</p>
        ) : (
          <ul className="mt-1 divide-y divide-ink-100">
            {records.map(r => (
              <li key={r.id}>
                <label className={`flex items-start gap-3 py-3 cursor-pointer ${selected.includes(r.id) ? 'bg-surface-tint-1 -mx-4 px-4' : ''}`}>
                  <input type="checkbox" checked={selected.includes(r.id)} onChange={() => toggle(r.id)} data-record={`${r.exercise.en}|${r.date}`}
                    className="mt-1 w-4 h-4 accent-[var(--color-brand-fill)]" aria-label={t('aiShowcase.vault.compareRecord', { name: L(r.exercise), date: fmtDate(r.date) })} />
                  <span className="flex-1 min-w-0">
                    <span className="flex items-center gap-1.5">
                      <span className="text-[14px] font-semibold text-ink-900">{L(r.exercise)}</span>
                      {prs.has(r.id) && <span className="inline-flex items-center gap-0.5 text-[11px] font-semibold text-rating"><Award size={12} aria-hidden />{t('aiShowcase.vault.pr')}</span>}
                    </span>
                    <span className="block text-caption text-ink-500 mt-0.5">{fmtDate(r.date)} · {gymName(r.gymId)}</span>
                    <span className="block text-caption text-ink-500">{r.equipment.brand === 'Any' ? L(r.equipment.model) : `${r.equipment.brand} ${L(r.equipment.model)}`}</span>
                  </span>
                  <span className="text-end shrink-0">
                    <span className="block text-num-m text-ink-900 tabular-nums">{kg(r.loadKg)}</span>
                    <span className="block text-caption text-ink-500 tabular-nums"><bdi>{r.sets} × {r.reps}</bdi></span>
                  </span>
                </label>
              </li>
            ))}
          </ul>
        )}
        <Note>{t('aiShowcase.vault.prNote')}</Note>
      </Section>

      {pair.length > 0 && (
        <Section title={t('aiShowcase.common.compare')} className="mt-6"
          aside={<button type="button" onClick={() => setSelected([])} className="inline-flex items-center gap-1 text-sm font-semibold text-ink-500"><X size={15} aria-hidden />{t('aiShowcase.common.clear')}</button>}>
          <div className="grid grid-cols-2 gap-2">
            {[0, 1].map(k => {
              const r = pair[k]
              return r ? (
                <div key={r.id} className="rounded-card border p-3 min-w-0">
                  <p className="text-[14px] font-semibold text-ink-900">{L(r.exercise)}</p>
                  <p className="text-caption text-ink-500">{fmtDate(r.date)}</p>
                  <p className="text-num-l text-ink-900 tabular-nums mt-2">{kg(r.loadKg)}</p>
                  <p className="text-caption text-ink-500 tabular-nums"><bdi>{r.sets} × {r.reps}</bdi> · {t('aiShowcase.vault.volumeKg', { n: volume(r).toLocaleString('en-US') })}</p>
                  <p className="text-caption text-ink-700 mt-2">{gymName(r.gymId)}</p>
                  <p className="text-caption text-ink-500">{L(KIND[r.equipment.kind])}{r.equipment.brand !== 'Any' ? `${t('aiShowcase.vault.comma')} ${r.equipment.brand}` : ''}</p>
                  <p className="text-caption text-ink-500 mt-1">{t('aiShowcase.vault.normalised')} <span className="text-ink-700">{t('aiShowcase.vault.notYet')}</span></p>
                </div>
              ) : (
                <div key={k} className="rounded-card border border-dashed p-3 flex items-center justify-center text-caption text-ink-500 text-center">
                  {t('aiShowcase.vault.tickSecond')}
                </div>
              )
            })}
          </div>
          {comparison && (
            <div className="mt-3">
              <span className={`inline-flex items-center h-7 px-2.5 rounded-pill text-[12px] font-semibold ${STATUS_STYLE[comparison.status]}`} data-status={comparison.status}>
                {t(`aiShowcase.vault.status.${comparison.status}`)}
              </span>
              <ul className="mt-2 space-y-1.5 text-[14px] text-ink-700 list-disc ps-5">
                {comparison.reasons.map(x => <li key={x.en}>{L(x)}</li>)}
              </ul>
              {comparison.status === 'direct' && pair[0].equipment.kind === 'free-weight' && (
                <p className="mt-2 text-[14px] text-ink-900">
                  {t('aiShowcase.vault.estMax', { a: estimatedMax(pair[0]), b: estimatedMax(pair[1]) })}
                  <span className="text-ink-500"> {t('aiShowcase.vault.epley')}</span>
                </p>
              )}
              {comparison.illustrativeFactor !== null && (
                <div className="mt-3 rounded-card border p-3">
                  <label className="flex items-center gap-2 text-[14px] font-semibold text-ink-900">
                    <input type="checkbox" checked={showFactor} onChange={e => setShowFactor(e.target.checked)} data-factor
                      className="w-4 h-4 accent-[var(--color-brand-fill)]" />
                    {t('aiShowcase.vault.showConversion')}
                  </label>
                  {showFactor && <FactorNote a={pair[0]} b={pair[1]} factor={comparison.illustrativeFactor} />}
                </div>
              )}
            </div>
          )}
        </Section>
      )}
    </div>
  )
}

function FactorNote({ a, b, factor }: { a: TrainingRecord; b: TrainingRecord; factor: number }) {
  const { t } = useTranslation()
  const plate = a.equipment.kind === 'plate-loaded' ? a : b
  const stack = plate === a ? b : a
  return (
    <div className="mt-2 text-[13px] text-ink-700">
      <Tag>{t('aiShowcase.vault.simulatedFactor')}</Tag>
      <p className="mt-2">{t('aiShowcase.vault.factorText', {
        factor, kg: plate.loadKg, plate: plate.equipment.brand, approx: Math.round(plate.loadKg * factor), stack: stack.equipment.brand, logged: stack.loadKg })}</p>
      <p className="mt-1 text-ink-500">{t('aiShowcase.vault.factorWarning')}</p>
    </div>
  )
}

/** One line per comparable series: free weights together, each machine model on its own. */
function Trend({ records, gymName }: { records: TrainingRecord[]; gymName: (id: string) => string }) {
  const { t } = useTranslation()
  const L = useL()
  const fmtDate = useDate()
  const W = 340, H = 150, P = 28
  const seriesKey = (r: TrainingRecord) => (r.equipment.kind === 'free-weight' ? 'free' : `${r.equipment.brand}|${r.equipment.model.en}`)
  const seriesLabel = (r: TrainingRecord) => (r.equipment.kind === 'free-weight' ? t('aiShowcase.vault.freeSeries') : `${r.equipment.brand} ${L(r.equipment.model)}`)
  const value = (r: TrainingRecord) => (r.equipment.kind === 'free-weight' ? estimatedMax(r) : r.loadKg)
  const keys = [...new Set(records.map(seriesKey))]
  const vals = records.map(value)
  const lo = Math.floor(Math.min(...vals) * 0.9), hi = Math.ceil(Math.max(...vals) * 1.05)
  const x = (d: string) => P + ((Date.parse(d) - START) / (END - START)) * (W - P - 6)
  const y = (v: number) => H - 18 - ((v - lo) / (hi - lo || 1)) * (H - 30)
  return (
    <div>
      <svg viewBox={`0 0 ${W} ${H}`} className="w-full h-auto" role="img" direction="ltr"
        aria-label={keys.map(k => { const rs = records.filter(r => seriesKey(r) === k); return `${seriesLabel(rs[0])}: ${rs.map(r => `${fmtDate(r.date)} ${value(r)}`).join(', ')}` }).join('. ')}>
        {[lo, Math.round((lo + hi) / 2), hi].map(v => (
          <g key={v}>
            <line x1={P} x2={W - 4} y1={y(v)} y2={y(v)} stroke="var(--color-border)" strokeDasharray="2 3" />
            <text x={P - 4} y={y(v) + 3} textAnchor="end" fontSize="9" fill="var(--ink-500)">{v}</text>
          </g>
        ))}
        {keys.map((k, i) => {
          const pts = records.filter(r => seriesKey(r) === k).sort((a, b) => a.date.localeCompare(b.date))
          return (
            <g key={k}>
              <polyline fill="none" stroke={SERIES_COLORS[i % SERIES_COLORS.length]} strokeWidth={2} strokeLinejoin="round"
                points={pts.map(r => `${x(r.date)},${y(value(r))}`).join(' ')} />
              {pts.map(r => (
                <circle key={r.id} cx={x(r.date)} cy={y(value(r))} r={3.5} fill="var(--color-surface)" stroke={SERIES_COLORS[i % SERIES_COLORS.length]} strokeWidth={2}>
                  <title>{`${fmtDate(r.date)}, ${gymName(r.gymId)}: ${value(r)}`}</title>
                </circle>
              ))}
            </g>
          )
        })}
        {[0, 3, 6, 9].map(m => (
          <text key={m} x={x(`2026-${String(m + 1).padStart(2, '0')}-01`)} y={H - 4} fontSize="9" fill="var(--ink-500)">{fmtDate(`2026-${String(m + 1).padStart(2, '0')}-01`, { month: 'short' })}</text>
        ))}
      </svg>
      <ul className="mt-1 flex flex-wrap gap-x-4 gap-y-1">
        {keys.map((k, i) => (
          <li key={k} className="flex items-center gap-1.5 text-caption text-ink-700">
            <span aria-hidden className="w-2.5 h-2.5 rounded-full" style={{ background: SERIES_COLORS[i % SERIES_COLORS.length] }} />
            {seriesLabel(records.find(r => seriesKey(r) === k)!)}
          </li>
        ))}
      </ul>
      {keys.length > 1 && <Note>{t('aiShowcase.vault.notJoined')}</Note>}
    </div>
  )
}
