import { Search, X } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { useFormat } from '../lib/format'
import { DropdownSelect } from './DropdownSelect'

/**
 * The narrowing controls a coach or gym uses to find one client in a long
 * list: search by name everywhere, plus whichever second axis the list has —
 * a day for things that happen at a time, a lifecycle stage for things that
 * are bought and used up.
 *
 * All of it filters what is already on screen rather than re-querying, because
 * these lists are a single roster the page has already loaded.
 */

/** Search by client name. Its own component so every list gets the same
 *  affordances — the icon, the clear button, and the search keyboard on
 *  mobile — rather than each page hand-rolling an input. */
export function ClientSearchField({
  value, onChange, placeholder,
}: {
  value: string
  onChange: (value: string) => void
  placeholder?: string
}) {
  const { t } = useTranslation()
  const label = placeholder ?? t('filters.searchClient')
  return (
    <div className="relative">
      {/* start-anchored, not left: the icon swaps sides in Arabic. */}
      <Search className="w-4 h-4 text-ink-400 absolute top-1/2 -translate-y-1/2 start-4 pointer-events-none" />
      <input
        type="search"
        value={value}
        onChange={e => onChange(e.target.value)}
        placeholder={label}
        aria-label={label}
        className="w-full h-11 ps-11 pe-10 rounded-pill border border-ink-200 bg-surface text-sm
                   text-ink-900 placeholder:text-ink-400
                   focus:border-border-brand focus:ring-1 focus:ring-border-brand focus:outline-none"
      />
      {value && (
        <button
          type="button"
          onClick={() => onChange('')}
          aria-label={t('common.clear')}
          className="absolute top-1/2 -translate-y-1/2 end-2 p-2 text-ink-400"
        >
          <X className="w-4 h-4" />
        </button>
      )}
    </div>
  )
}

export const ALL_DAYS = 'ALL'

/**
 * Which day's bookings or classes to show. The options are the days the list
 * actually contains, so the coach can never pick a day and land on nothing —
 * which is what a plain date picker over a sparse schedule does most of the
 * time.
 */
export function DayFilter({
  value, onChange, days,
}: {
  value: string
  onChange: (value: string) => void
  /** `yyyy-mm-dd` keys, in the order they should be offered. */
  days: string[]
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const options = [
    { value: ALL_DAYS, label: t('filters.allDays') },
    ...days.map(d => ({
      value: d,
      // Midday, so a timezone nudge can't roll the label onto a neighbouring
      // date — the key itself is already the local day.
      label: fmt.date(`${d}T12:00:00`, { weekday: 'short', month: 'short', day: 'numeric' }),
    })),
  ]
  return <DropdownSelect value={value} options={options} onChange={onChange} />
}

export type Lifecycle = 'active' | 'completed'

/**
 * Active or completed, with the expiring-soon narrowing that only makes sense
 * inside active — a finished package can't be about to finish. The toggle
 * therefore disappears rather than greys out when Completed is selected, since
 * a control that can never apply is better absent than disabled.
 */
export function LifecycleFilter({
  value, onChange, expiringSoon, onExpiringSoonChange, expiringCount,
}: {
  value: Lifecycle
  onChange: (value: Lifecycle) => void
  expiringSoon: boolean
  onExpiringSoonChange: (value: boolean) => void
  /** Shown on the toggle so the number is visible before it's pressed. */
  expiringCount?: number
}) {
  const { t } = useTranslation()
  return (
    <div className="space-y-2">
      <DropdownSelect
        value={value}
        options={[
          { value: 'active' as Lifecycle, label: t('filters.active') },
          { value: 'completed' as Lifecycle, label: t('filters.completed') },
        ]}
        onChange={onChange}
      />
      {value === 'active' && (
        <button
          type="button"
          role="switch"
          aria-checked={expiringSoon}
          onClick={() => onExpiringSoonChange(!expiringSoon)}
          className={`w-full h-10 rounded-pill border text-sm font-semibold transition-colors ${
            expiringSoon
              ? 'bg-brand-fill text-on-fill border-border-brand'
              : 'border-ink-200 text-ink-600 bg-surface'
          }`}
        >
          {t('filters.expiringSoon')}
          {expiringCount ? ` (${expiringCount})` : ''}
        </button>
      )}
    </div>
  )
}
