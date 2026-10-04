import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { ChevronDown, ChevronRight, Lock, Minus, Plus } from 'lucide-react'
import type { ReportPeriod } from '../types'
import { Skeleton } from './Skeleton'
import { Dialog } from './Dialog'
import { buttonClass } from './Button'

/**
 * The small pieces the coach screens are composed from (2026-10-02 redesign);
 * the gym screens use the same ones (2026-10-03) so the two roles match.
 * Deliberately few: a bottom sheet, a switch, a stepper, a row of status tabs,
 * an initials mark and the revenue donut. Everything else on those screens is
 * typography, rows and dividers rather than another container.
 */

/** A bottom sheet over the phone column. Closes from the backdrop and Escape. */
export function Sheet({ label, onClose, children }: {
  label: string
  onClose: () => void
  children: React.ReactNode
}) {
  return (
    <Dialog label={label} onClose={onClose}
      className="fixed inset-0 z-[60] bg-black/40 flex items-end justify-center fl-fade-in"
      onClick={e => { if (e.target === e.currentTarget) onClose() }}>
      <div className="fl-sheet-up w-full max-w-[430px] bg-surface rounded-t-sheet px-5 pt-3
                      pb-[max(1.25rem,env(safe-area-inset-bottom))] shadow-[0_-12px_40px_-12px_rgba(15,23,42,0.35)]">
        <span aria-hidden className="block mx-auto mb-4 h-1 w-10 rounded-full bg-ink-300" />
        {children}
      </div>
    </Dialog>
  )
}

/** One action line in a sheet. `danger` for the destructive one, kept last. */
export function SheetAction({ icon, label, hint, onClick, danger = false, disabled = false }: {
  icon?: React.ReactNode
  label: string
  hint?: string
  onClick: () => void
  danger?: boolean
  disabled?: boolean
}) {
  return (
    <button type="button" onClick={onClick} disabled={disabled}
      className={`w-full flex items-center gap-3 py-3.5 text-start border-b border-ink-100 last:border-0
                  disabled:opacity-50 active:opacity-70 ${danger ? 'text-red-600' : 'text-ink-900'}`}>
      {icon && <span className={`w-5 h-5 shrink-0 ${danger ? '' : 'text-brand'}`} aria-hidden>{icon}</span>}
      <span className="flex-1 min-w-0">
        <span className="block text-[15px] font-semibold">{label}</span>
        {hint && <span className="block text-xs text-ink-500 mt-0.5">{hint}</span>}
      </span>
    </button>
  )
}

/** An on/off switch. The label is for screen readers; the row carries the visible one. */
export function Switch({ checked, onChange, label, disabled = false }: {
  checked: boolean
  onChange: (next: boolean) => void
  label: string
  disabled?: boolean
}) {
  return (
    <button type="button" role="switch" aria-checked={checked} aria-label={label} disabled={disabled}
      onClick={() => onChange(!checked)}
      className={`relative w-11 h-[26px] shrink-0 rounded-full transition-colors duration-200 disabled:opacity-50 ${
        checked ? 'bg-brand-fill' : 'bg-ink-300'
      }`}>
      <span aria-hidden className="absolute top-[3px] w-5 h-5 rounded-full bg-white shadow transition-[inset-inline-start] duration-200"
        style={{ insetInlineStart: checked ? 21 : 3 }} />
    </button>
  )
}

/** − value + for small whole numbers (sessions, days, clients per slot). */
export function Stepper({ value, onChange, min = 1, max = 999, label, suffix }: {
  value: number
  onChange: (next: number) => void
  min?: number
  max?: number
  label: string
  suffix?: string
}) {
  const { t } = useTranslation()
  const clamp = (n: number) => Math.min(max, Math.max(min, Number.isFinite(n) ? Math.round(n) : min))
  return (
    <div className="flex items-center h-12 rounded-2xl border border-ink-100 bg-surface">
      <button type="button" aria-label={t('coachUi.decrease', { label })} disabled={value <= min}
        onClick={() => onChange(clamp(value - 1))}
        className="w-12 h-full flex items-center justify-center text-ink-700 disabled:opacity-30">
        <Minus className="w-4 h-4" />
      </button>
      <label className="flex-1 flex items-baseline justify-center gap-1.5">
        <span className="sr-only">{label}</span>
        <input type="number" inputMode="numeric" value={value} min={min} max={max}
          onChange={e => onChange(clamp(Number(e.target.value)))}
          className="w-14 bg-transparent text-center text-lg font-bold text-ink-900 tabular-nums outline-none" />
        {suffix && <span className="text-xs text-ink-500">{suffix}</span>}
      </label>
      <button type="button" aria-label={t('coachUi.increase', { label })} disabled={value >= max}
        onClick={() => onChange(clamp(value + 1))}
        className="w-12 h-full flex items-center justify-center text-ink-700 disabled:opacity-30">
        <Plus className="w-4 h-4" />
      </button>
    </div>
  )
}

/**
 * Text tabs with counts — "Active 12 · Expiring soon 3 · Completed". An
 * underline marks the current one instead of a filled pill, so filters stay
 * quieter than the list they filter.
 */
export function StatusTabs<T extends string>({ value, onChange, options }: {
  value: T
  onChange: (v: T) => void
  /** `icon` is a small mark before the label (gym Members' tabs). */
  options: { value: T; label: string; count?: number; tone?: 'amber'; icon?: React.ReactNode }[]
}) {
  return (
    <div role="tablist" className="flex gap-5 border-b border-ink-100">
      {options.map(o => {
        const on = o.value === value
        return (
          <button key={o.value} type="button" role="tab" aria-selected={on} onClick={() => onChange(o.value)}
            className={`relative -mb-px h-10 inline-flex items-center gap-1.5 text-sm font-semibold transition-colors ${
              on ? 'text-ink-900' : 'text-ink-500'
            }`}>
            {o.icon && <span className={`shrink-0 ${on ? 'text-brand' : ''}`} aria-hidden>{o.icon}</span>}
            {o.label}
            {o.count != null && o.count > 0 && (
              <span className={`min-w-5 h-5 px-1.5 rounded-full text-[11px] font-bold inline-flex items-center justify-center tabular-nums ${
                o.tone === 'amber' ? 'bg-amber-50 text-amber-700'
                  : on ? 'bg-brand-fill text-on-fill' : 'bg-ink-100 text-ink-700'
              }`}>{o.count}</span>
            )}
            <span aria-hidden className={`absolute inset-x-0 bottom-0 h-[2px] rounded-full transition-colors ${
              on ? 'bg-brand-fill' : 'bg-transparent'}`} />
          </button>
        )
      })}
    </div>
  )
}

/** Two initials on a tinted square. Coach lists have no client photos. */
export function Initials({ name, size = 44 }: { name: string; size?: number }) {
  const letters = name.trim().split(/\s+/).slice(0, 2).map(w => w[0] ?? '').join('').toUpperCase()
  return (
    <span aria-hidden className="shrink-0 rounded-input bg-surface-tint-1 text-brand-strong font-bold flex items-center justify-center"
      style={{ width: size, height: size, fontSize: size * 0.34 }}>
      {letters || '·'}
    </span>
  )
}

/** A small status word with a dot — "Active", "Expiring", "Inactive". */
export function StatusDot({ tone, children }: { tone: 'brand' | 'success' | 'amber' | 'muted' | 'red'; children: React.ReactNode }) {
  const color = tone === 'brand' ? 'text-brand' : tone === 'success' ? 'text-success' : tone === 'amber' ? 'text-amber-700'
    : tone === 'red' ? 'text-red-600' : 'text-ink-500'
  const dot = tone === 'brand' ? 'bg-brand-fill' : tone === 'success' ? 'bg-success' : tone === 'amber' ? 'bg-amber-500'
    : tone === 'red' ? 'bg-red-500' : 'bg-ink-300'
  return (
    <span className={`inline-flex items-center gap-1.5 text-xs font-semibold ${color}`}>
      <span aria-hidden className={`w-1.5 h-1.5 rounded-full ${dot}`} />
      {children}
    </span>
  )
}

/** Segment colours for the revenue donut, strongest first. */
export const DONUT_COLORS = ['var(--color-brand-fill)', 'var(--color-border-brand)', 'var(--donut-3)', 'var(--donut-4)']

/**
 * The revenue ring. Segments are drawn with small gaps and no labels — the
 * dashboard shows the total only; the breakdown is one tap away. An empty
 * period draws a quiet full track rather than nothing.
 */
export function RevenueDonut({ segments, size = 132, stroke = 14, children }: {
  segments: number[]
  size?: number
  stroke?: number
  children?: React.ReactNode
}) {
  const r = (size - stroke) / 2
  const c = 2 * Math.PI * r
  const total = segments.reduce((a, b) => a + Math.max(0, b), 0)
  const parts = segments.map(v => Math.max(0, v)).filter(v => v > 0)
  const gap = parts.length > 1 ? Math.min(6, c * 0.02) : 0
  let offset = 0
  return (
    <div className="relative shrink-0" style={{ width: size, height: size }}>
      <svg width={size} height={size} viewBox={`0 0 ${size} ${size}`} className="-rotate-90" aria-hidden>
        <circle cx={size / 2} cy={size / 2} r={r} fill="none" stroke="var(--color-surface-tint-1)" strokeWidth={stroke} />
        {total > 0 && parts.map((v, i) => {
          const len = Math.max(0, (v / total) * c - gap)
          const el = (
            <circle key={i} cx={size / 2} cy={size / 2} r={r} fill="none"
              stroke={DONUT_COLORS[i % DONUT_COLORS.length]} strokeWidth={stroke} strokeLinecap="round"
              strokeDasharray={`${len} ${c - len}`} strokeDashoffset={-offset}
              className="fl-donut-seg" style={{ animationDelay: `${i * 90}ms` }} />
          )
          offset += (v / total) * c
          return el
        })}
      </svg>
      <div className="absolute inset-0 flex flex-col items-center justify-center text-center">{children}</div>
    </div>
  )
}

/**
 * A quiet uppercase label over a group of rows — "COACHING TOOLS". Groups are
 * separated by space and this label, not by a card around them.
 */
export function SectionLabel({ children, className = '' }: { children: React.ReactNode; className?: string }) {
  return (
    <h2 className={`text-overline uppercase rtl:tracking-normal text-ink-500 mb-1 ${className}`}>
      {children}
    </h2>
  )
}

/**
 * One navigation line: a teal icon, a label with an optional hint, an optional
 * trailing value, and an arrow. `to` makes it a link, `onClick` a button (a
 * sub-view). Rows in a group divide themselves; the last one has no rule.
 */
export function NavRow({ icon, label, hint, value, to, onClick, tile = false }: {
  icon: React.ReactNode
  label: string
  /** The icon on a tinted square, as the card-style rows draw it (gym Profile). */
  tile?: boolean
  hint?: string
  /** A short fact at the end of the row — a balance, "Not set", a count. */
  value?: React.ReactNode
  to?: string
  onClick?: () => void
}) {
  const body = (
    <>
      <span className={`shrink-0 flex items-center justify-center text-brand ${
        tile ? 'w-10 h-10 rounded-2xl bg-surface-tint-1' : 'w-6 h-6'}`} aria-hidden>{icon}</span>
      <span className="flex-1 min-w-0">
        <span className="block text-[15px] font-semibold text-ink-900">{label}</span>
        {hint && <span className="block text-xs text-ink-500 mt-0.5">{hint}</span>}
      </span>
      {value != null && <span className="text-xs font-semibold text-ink-700 shrink-0 tabular-nums">{value}</span>}
      <ChevronRight className="w-4 h-4 text-ink-500 rtl-mirror shrink-0" aria-hidden />
    </>
  )
  const cls = 'w-full flex items-center gap-3 py-3.5 text-start border-b border-ink-100 last:border-0 active:opacity-70 transition-opacity'
  return to
    ? <Link to={to} className={cls}>{body}</Link>
    : <button type="button" onClick={onClick} className={cls}>{body}</button>
}

/**
 * A feature the coach has not unlocked yet (diet plans, grocery lists): one
 * lock mark, what is missing, and the single action that fixes it. Calm on
 * purpose — it is a step still to take, not an error.
 */
export function LockedState({ title, body, action }: {
  title: string
  body: string
  action?: { label: string; to: string }
}) {
  return (
    <div className="flex flex-col items-center text-center px-6 pt-10 pb-8">
      <span className="w-16 h-16 rounded-full bg-surface-tint-1 text-brand flex items-center justify-center mb-5" aria-hidden>
        <Lock className="w-7 h-7" strokeWidth={1.75} />
      </span>
      <h2 className="text-lg font-bold text-ink-900 leading-snug">{title}</h2>
      <p className="text-sm text-ink-500 mt-2 max-w-[19rem] leading-relaxed">{body}</p>
      {action && (
        <Link to={action.to} className={`${buttonClass({})} mt-6 inline-flex items-center justify-center`}>
          {action.label}
        </Link>
      )}
    </div>
  )
}

/** One figure in a row of inline stats ("12 Sessions | 8 Clients | EGP 2,400"), inside a <dl>. */
export function TodayStat({ label, value, loading, small = false }: {
  label: string; value: string; loading: boolean; small?: boolean
}) {
  return (
    <div className="px-3 first:ps-0 last:pe-0">
      <dd className={`font-bold text-ink-900 tabular-nums ${small ? 'text-lg leading-[30px]' : 'text-[26px] leading-[30px]'}`}>
        {loading ? <Skeleton className="h-6 w-10 rounded-md mt-1" /> : <bdi>{value}</bdi>}
      </dd>
      <dt className="text-xs text-ink-500 mt-0.5">{label}</dt>
    </div>
  )
}

/** "This month ▾" — the period as plain text with a native picker behind it. */
export function PeriodSelect({ value, onChange }: { value: ReportPeriod; onChange: (p: ReportPeriod) => void }) {
  const { t } = useTranslation()
  return (
    <label className="relative inline-flex items-center gap-1 text-xs font-semibold text-ink-700">
      <span className="sr-only">{t('coach.revenue.period')}</span>
      {t(`period.label.${value}`)}
      <ChevronDown className="w-3.5 h-3.5" aria-hidden />
      <select value={value} onChange={e => onChange(e.target.value as ReportPeriod)}
        className="absolute inset-0 opacity-0 cursor-pointer">
        {(['DAY', 'WEEK', 'MONTH'] as ReportPeriod[]).map(p => (
          <option key={p} value={p}>{t(`period.label.${p}`)}</option>
        ))}
      </select>
    </label>
  )
}

/** 1,240 → "1,240"; 12,400 → "12.4k". The ring's centre has room for five characters. */
export function compact(n: number) {
  if (Math.abs(n) < 10000) return Math.round(n).toLocaleString('en-US')
  return `${(n / 1000).toFixed(n < 100000 ? 1 : 0).replace(/\.0$/, '')}k`
}

/**
 * A count on a card with its icon on a tinted square — the owner's draft
 * stat tiles (gym Members, Coaches, Classes). `amber` marks the figure that
 * asks for attention or is a different kind of thing from its neighbour.
 */
export function StatTile({ icon, value, label, tone = 'teal', loading = false }: {
  icon: React.ReactNode
  value: React.ReactNode
  label: string
  tone?: 'teal' | 'amber'
  loading?: boolean
}) {
  return (
    <div className="flex-1 min-w-0 flex items-center gap-3 rounded-card bg-surface shadow-card px-3.5 py-3">
      <span className={`w-10 h-10 shrink-0 rounded-2xl flex items-center justify-center ${
        tone === 'amber' ? 'bg-amber-50 text-amber-700' : 'bg-surface-tint-1 text-brand'}`} aria-hidden>
        {icon}
      </span>
      <span className="min-w-0">
        <span className="block text-xl font-bold text-ink-900 leading-tight tabular-nums">
          {loading ? <Skeleton className="h-5 w-8 rounded-md my-0.5" /> : <bdi>{value}</bdi>}
        </span>
        <span className="block text-xs text-ink-500 truncate">{label}</span>
      </span>
    </div>
  )
}

// ─── Redesign kit (2026-10-03) ──────────────────────────────────────────────
// Presentational wrappers only: every one renders props the screens already
// hold. See design-system/fitlink/MASTER.md.

/** A section's title with an optional trailing link ("See all"). */
export function SectionHeader({ title, subtitle, action, id }: {
  title: string
  subtitle?: string
  action?: { label: string; to: string }
  id?: string
}) {
  return (
    <div className="flex items-end justify-between gap-3">
      <div className="min-w-0">
        <h2 id={id} className="text-h2 text-ink-900">{title}</h2>
        {subtitle && <p className="text-caption text-ink-500 mt-1">{subtitle}</p>}
      </div>
      {action && (
        <Link to={action.to} className="shrink-0 inline-flex items-center gap-0.5 h-8 text-sm font-semibold text-brand">
          {action.label}
          <ChevronRight className="w-4 h-4 rtl-mirror" aria-hidden />
        </Link>
      )}
    </div>
  )
}

/** Up to four figures in a row, number over a small muted label, hairlines between. */
export function MetricStrip({ items, className = '', size = 'l' }: {
  items: { label: string; value: React.ReactNode; loading?: boolean }[]
  className?: string
  /** 'm' where values carry a currency or a unit and three must share 375px. */
  size?: 'l' | 'm'
}) {
  return (
    <dl className={`grid divide-x divide-ink-100 rtl:divide-x-reverse ${className}`}
      style={{ gridTemplateColumns: `repeat(${items.length}, minmax(0, 1fr))` }}>
      {items.map(it => (
        <div key={it.label} className="px-3 first:ps-0 last:pe-0 min-w-0">
          <dd className={`${size === 'm' ? 'text-num-m' : 'text-num-l'} text-ink-900 tabular-nums truncate`}>
            {it.loading ? <Skeleton className="h-6 w-10 rounded-md mt-1" /> : <bdi>{it.value}</bdi>}
          </dd>
          <dt className="text-caption text-ink-500 mt-1 truncate">{it.label}</dt>
        </div>
      ))}
    </dl>
  )
}

/** The one big number on a screen: a balance, a total, a current weight. */
export function HeroNumber({ label, value, unit, note, size = 'xl' }: {
  label: string
  value: React.ReactNode
  /** Muted unit after the number ("Tokens", "kg"). */
  unit?: string
  note?: React.ReactNode
  size?: 'xl' | 'xxl'
}) {
  return (
    <div>
      <p className="text-caption text-ink-500">{label}</p>
      <p className="mt-1 flex items-baseline gap-2 flex-wrap">
        <span className={`text-num-xl text-ink-900 tabular-nums ${size === 'xxl' ? '!text-[56px]' : ''}`}><bdi>{value}</bdi></span>
        {unit && <span className="text-h3 text-ink-500 font-medium">{unit}</span>}
      </p>
      {note && <div className="mt-1.5 text-caption text-ink-500">{note}</div>}
    </div>
  )
}

/** One line of a ledger or history: a mark, what happened, when, and the amount. */
export function ActivityRow({ icon, title, caption, value, valueTone = 'ink' }: {
  icon: React.ReactNode
  title: React.ReactNode
  caption?: React.ReactNode
  value?: React.ReactNode
  valueTone?: 'ink' | 'brand' | 'success' | 'red'
}) {
  const tone = valueTone === 'brand' ? 'text-brand' : valueTone === 'success' ? 'text-success'
    : valueTone === 'red' ? 'text-red-600' : 'text-ink-900'
  return (
    <div className="flex items-center gap-3 py-3">
      <span className="w-9 h-9 shrink-0 rounded-full bg-ink-100 text-ink-700 flex items-center justify-center" aria-hidden>{icon}</span>
      <span className="flex-1 min-w-0">
        <span className="block text-sm font-semibold text-ink-900 truncate">{title}</span>
        {caption && <span className="block text-caption text-ink-500 mt-0.5 truncate">{caption}</span>}
      </span>
      {value != null && <span className={`text-num-m tabular-nums shrink-0 ${tone}`}><bdi>{value}</bdi></span>}
    </div>
  )
}

/**
 * A full-bleed photo with the title set on it over a bottom scrim (the one
 * photo treatment). No photo: the dark hero panel, so white type still reads.
 */
export function PhotoHero({ image, alt = '', aspect = '4 / 3', children, topSlot }: {
  image?: string | null
  alt?: string
  aspect?: string
  children: React.ReactNode
  /** Controls pinned to the top of the photo (back button, share). */
  topSlot?: React.ReactNode
}) {
  return (
    <div className="relative w-full overflow-hidden bg-hero-panel" style={{ aspectRatio: aspect }}>
      {image && <img src={image} alt={alt} className="absolute inset-0 w-full h-full object-cover" />}
      <div aria-hidden className="absolute inset-0 bg-gradient-to-t from-black/75 via-black/20 to-black/30" />
      {topSlot && <div className="absolute inset-x-0 top-0 px-4 pt-4 flex items-center justify-between">{topSlot}</div>}
      <div className="absolute inset-x-0 bottom-0 px-5 pb-5 text-white">{children}</div>
    </div>
  )
}
