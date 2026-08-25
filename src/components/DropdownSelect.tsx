import { useState } from 'react'
import { ChevronDown, Check } from 'lucide-react'
import { useTranslation } from 'react-i18next'

export interface DropdownOption<T extends string | number> {
  value: T
  label: string
}

/** Criteria-picker dropdown: a pill button showing the current selection
 *  that expands into a tappable options list, for choosing ONE value out
 *  of a specific set (e.g. "which day's log"). Use CollapsibleSection
 *  instead when a section just needs to show/hide everything it contains
 *  rather than pick a single value. */
export function DropdownSelect<T extends string | number>({
  label, value, options, onChange, placeholder,
}: {
  label?: string
  value: T | null
  options: DropdownOption<T>[]
  onChange: (value: T) => void
  placeholder?: string
}) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const selected = options.find(o => o.value === value)

  return (
    <div>
      {label && <p className="text-xs font-medium text-ink-600 mb-1">{label}</p>}
      <button
        type="button"
        onClick={() => setOpen(v => !v)}
        className={`w-full h-11 px-4 rounded-pill border text-sm font-semibold flex items-center justify-between
                    transition-colors ${
          open ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900 bg-surface'
        }`}
      >
        <span className="truncate">{selected ? selected.label : (placeholder ?? t('common.choose'))}</span>
        <ChevronDown className={`w-4 h-4 flex-shrink-0 ms-2 transition-transform ${open ? 'rotate-180' : ''}`} />
      </button>

      {open && (
        <div className="mt-1.5 rounded-card border border-ink-100 shadow-card bg-surface overflow-hidden">
          {options.map(o => (
            <button
              key={o.value}
              type="button"
              onClick={() => { onChange(o.value); setOpen(false) }}
              className={`w-full flex items-center justify-between px-4 py-3 text-sm text-start
                          border-b border-ink-100 last:border-0 transition-colors ${
                o.value === value ? 'text-brand font-semibold bg-surface-tint-1' : 'text-ink-700'
              }`}
            >
              {o.label}
              {o.value === value && <Check className="w-4 h-4 text-brand" />}
            </button>
          ))}
        </div>
      )}
    </div>
  )
}
