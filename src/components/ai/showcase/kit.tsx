import { useEffect, useRef, useState, useSyncExternalStore } from 'react'
import { useTranslation } from 'react-i18next'
import { Info } from 'lucide-react'
import { useLanguage } from '../../../context/LanguageContext'
import { showcase } from '../../../lib/ai/showcase/store'
import type { FeatureId } from '../../../lib/ai/showcase/registry'
import type { Lang, Text } from '../../../lib/ai/showcase/text'

/**
 * Small pieces the 14 FitLink AI previews are built from. Deliberately plain:
 * typography, hairlines and the app's tokens, so each preview reads as a
 * FitLink screen rather than a dashboard dropped into the chat.
 */

export function useShowcase() {
  return useSyncExternalStore(showcase.subscribe, showcase.get)
}

export function useLang(): Lang {
  return useLanguage().language === 'ar' ? 'ar' : 'en'
}

/** Picks a demo text in the app's language. */
export function useL() {
  const lang = useLang()
  return (x: Text) => x[lang]
}

/** Joins a list with the language's comma. */
export function useList() {
  const lang = useLang()
  return (xs: string[]) => xs.join(lang === 'ar' ? '، ' : ', ')
}

/** Grouped amount in the app's currency pattern ("EGP 2,400" / "2,400 ج.م"). */
export function useMoney() {
  const { t } = useTranslation()
  return (n: number) => t('common.currency.egp', { amount: n.toLocaleString('en-US') })
}

/** The short weekday name for 'Sat'..'Fri' or 'Saturday'..'Friday'. */
export function useDay() {
  const { t } = useTranslation()
  const KEY: Record<string, string> = { Sat: 'SATURDAY', Sun: 'SUNDAY', Mon: 'MONDAY', Tue: 'TUESDAY', Wed: 'WEDNESDAY', Thu: 'THURSDAY', Fri: 'FRIDAY' }
  return (d: string, long = false) => t(`weekday.${long ? 'long' : 'short'}.${KEY[d.slice(0, 3)]}`)
}

/**
 * useState that survives leaving the preview for the directory (the module
 * store keeps it) and starts over on the preview's Reset.
 */
export function useDemoState<T>(id: FeatureId, key: string, initial: T | (() => T)): [T, (next: T | ((prev: T) => T)) => void] {
  const [value, setValue] = useState<T>(() => {
    const saved = showcase.read<T>(id, key)
    if (saved !== undefined) return saved
    const v = typeof initial === 'function' ? (initial as () => T)() : initial
    showcase.write(id, key, v)
    return v
  })
  const set = (next: T | ((prev: T) => T)) => {
    setValue(prev => {
      const v = typeof next === 'function' ? (next as (p: T) => T)(prev) : next
      showcase.write(id, key, v)
      return v
    })
  }
  return [value, set]
}

/**
 * A short, honest "working" pause before a simulated result appears. It
 * never claims to contact a service: the label says what the screen is
 * preparing.
 */
export function useProcess(ms = 650) {
  const [label, setLabel] = useState<string | null>(null)
  const timer = useRef<number | null>(null)
  useEffect(() => () => { if (timer.current) window.clearTimeout(timer.current) }, [])
  function run(what: string, done: () => void) {
    if (timer.current) window.clearTimeout(timer.current)
    setLabel(what)
    timer.current = window.setTimeout(() => { timer.current = null; setLabel(null); done() }, ms)
  }
  return { busy: label, run }
}

export function Processing({ label }: { label: string }) {
  return (
    <div role="status" aria-live="polite" className="flex items-center gap-3 py-6 justify-center text-sm text-ink-500">
      <span aria-hidden className="w-4 h-4 rounded-full border-2 border-border-brand-subtle border-t-brand animate-spin" />
      {label}
    </div>
  )
}

/** "Demo data", "Simulated analysis", "Planned integration": small, never a banner. */
export function Tag({ children, tone = 'muted' }: { children: React.ReactNode; tone?: 'muted' | 'brand' }) {
  return (
    <span className={`inline-flex items-center h-6 px-2 rounded-pill border text-[11px] font-semibold whitespace-nowrap ${
      tone === 'brand' ? 'border-border-brand-subtle text-brand' : 'text-ink-500'}`}>
      {children}
    </span>
  )
}

export function Section({ title, aside, children, className = '' }: {
  title: string
  aside?: React.ReactNode
  children: React.ReactNode
  className?: string
}) {
  return (
    <section className={`mt-6 first:mt-0 ${className}`}>
      <div className="flex items-center justify-between gap-3 mb-2.5">
        <h3 className="text-h3 text-ink-900">{title}</h3>
        {aside}
      </div>
      {children}
    </section>
  )
}

export function Note({ children }: { children: React.ReactNode }) {
  return (
    <p className="flex gap-2 text-caption text-ink-500 mt-2">
      <Info size={14} className="shrink-0 mt-[1px]" aria-hidden />
      <span>{children}</span>
    </p>
  )
}

/** Chips for one or several choices. `multi` toggles; otherwise picks one. */
export function Chips<T extends string>({ options, value, onChange, label, multi = false }: {
  options: { value: T; label: string }[]
  value: T | T[]
  onChange: (next: T | T[]) => void
  label: string
  multi?: boolean
}) {
  const selected = (v: T) => (Array.isArray(value) ? value.includes(v) : value === v)
  return (
    <div role="group" aria-label={label} className="flex flex-wrap gap-2">
      {options.map(o => (
        <button key={o.value} type="button" aria-pressed={selected(o.value)}
          onClick={() => {
            if (!multi) return onChange(o.value)
            const arr = value as T[]
            onChange(arr.includes(o.value) ? arr.filter(x => x !== o.value) : [...arr, o.value])
          }}
          className={`min-h-[36px] rounded-pill px-3.5 py-1.5 text-[13px] font-medium border transition-colors
            focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand ${
            selected(o.value) ? 'bg-brand-fill text-on-fill border-transparent' : 'bg-surface text-ink-700 hover:bg-surface-tint-1'}`}>
          {o.label}
        </button>
      ))}
    </div>
  )
}

export function Select<T extends string>({ label, value, onChange, options, className = '', hideLabel = false }: {
  label: string
  hideLabel?: boolean
  value: T
  onChange: (v: T) => void
  options: { value: T; label: string }[]
  className?: string
}) {
  return (
    <label className={`block min-w-0 ${className}`}>
      <span className={hideLabel ? 'sr-only' : 'block text-caption text-ink-500 mb-1'}>{label}</span>
      <select value={value} onChange={e => onChange(e.target.value as T)}
        className="w-full h-11 rounded-input border bg-surface px-3 text-[15px] text-ink-900 outline-none focus:border-border-brand">
        {options.map(o => <option key={o.value} value={o.value}>{o.label}</option>)}
      </select>
    </label>
  )
}

/** Vertical bars, optionally with a lighter comparison bar behind each one. */
export function Bars({ items, height = 120, format = (v: number) => String(v), label }: {
  items: { label: string; value: number; compare?: number; highlight?: boolean }[]
  height?: number
  format?: (v: number) => string
  label: string
}) {
  const max = Math.max(1, ...items.flatMap(i => [i.value, i.compare ?? 0]))
  return (
    <figure aria-label={label} className="w-full" dir="ltr">
      <div className="flex items-end gap-1" style={{ height }}>
        {items.map(it => (
          <div key={it.label} className="relative flex-1 h-full flex items-end justify-center"
            title={`${it.label}: ${format(it.value)}${it.compare !== undefined ? ` (baseline ${format(it.compare)})` : ''}`}>
            {it.compare !== undefined && (
              <span aria-hidden className="absolute bottom-0 inset-x-0 rounded-t-[4px] bg-ink-100"
                style={{ height: `${(it.compare / max) * 100}%` }} />
            )}
            <span aria-hidden className={`relative rounded-t-[4px] ${it.compare !== undefined ? 'w-1/2' : 'w-full'} ${
              it.highlight ? 'bg-brand-fill' : 'bg-border-brand'}`}
              style={{ height: `${(it.value / max) * 100}%`, minHeight: it.value > 0 ? 2 : 0 }} />
          </div>
        ))}
      </div>
      <div className="flex gap-1 mt-1.5">
        {items.map(it => (
          <span key={it.label} className={`flex-1 text-center text-[10px] tabular-nums truncate ${it.highlight ? 'text-ink-900 font-semibold' : 'text-ink-500'}`}>
            {it.label}
          </span>
        ))}
      </div>
      <figcaption className="sr-only">
        {items.map(it => `${it.label} ${format(it.value)}`).join(', ')}
      </figcaption>
    </figure>
  )
}

/** A horizontal 0 to 1 meter with its value. */
export function Meter({ value, label, tone = 'brand', right }: { value: number; label: string; tone?: 'brand' | 'amber' | 'red' | 'success' | 'muted'; right?: string }) {
  const fill = tone === 'amber' ? 'bg-amber-500' : tone === 'red' ? 'bg-red-500' : tone === 'success' ? 'bg-success-fill' : tone === 'muted' ? 'bg-ink-300' : 'bg-brand-fill'
  return (
    <div>
      <div className="flex justify-between gap-3 text-[13px]">
        <span className="text-ink-700 truncate">{label}</span>
        <span className="text-ink-900 font-semibold tabular-nums shrink-0"><bdi>{right ?? `${Math.round(value * 100)}%`}</bdi></span>
      </div>
      <div className="mt-1 h-1.5 rounded-full bg-ink-100 overflow-hidden" role="meter" aria-label={label}
        aria-valuemin={0} aria-valuemax={100} aria-valuenow={Math.round(value * 100)}>
        <div className={`h-full rounded-full ${fill}`} style={{ width: `${Math.min(100, Math.max(0, value * 100))}%` }} />
      </div>
    </div>
  )
}

/** A small trend line; values share one scale. */
export function Spark({ values, max, label, width = 120, height = 32 }: { values: number[]; max?: number; label: string; width?: number; height?: number }) {
  const hi = max ?? Math.max(...values, 1)
  const lo = 0
  const pts = values.map((v, i) => {
    const x = values.length === 1 ? width / 2 : (i / (values.length - 1)) * (width - 4) + 2
    const y = height - 2 - ((v - lo) / (hi - lo || 1)) * (height - 4)
    return `${x.toFixed(1)},${y.toFixed(1)}`
  })
  const last = pts[pts.length - 1]?.split(',').map(Number)
  return (
    <svg viewBox={`0 0 ${width} ${height}`} width={width} height={height} role="img" aria-label={label} className="shrink-0" direction="ltr">
      <polyline points={pts.join(' ')} fill="none" stroke="var(--color-brand)" strokeWidth={1.75} strokeLinejoin="round" strokeLinecap="round" />
      {last && <circle cx={last[0]} cy={last[1]} r={2.5} fill="var(--color-brand)" />}
    </svg>
  )
}

/** A key/value line inside a detail list. */
export function Row({ label, children }: { label: string; children: React.ReactNode }) {
  return (
    <div className="flex items-start justify-between gap-4 py-2.5 border-b border-ink-100 last:border-0 text-[14px]">
      <span className="text-ink-500 shrink-0">{label}</span>
      <span className="text-ink-900 text-end min-w-0">{children}</span>
    </div>
  )
}

export const signed = (n: number) => (n > 0 ? `+${n.toLocaleString('en-US')}` : n < 0 ? `−${Math.abs(n).toLocaleString('en-US')}` : '0')
