import { useTranslation } from 'react-i18next'
import { ChevronLeft, ChevronRight } from 'lucide-react'
import { useFormat } from '../lib/format'

/** A local calendar day as YYYY-MM-DD — never via toISOString, which converts
 *  to UTC and hands back yesterday before 2am in Egypt. */
export function isoDay(d: Date) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

function shift(iso: string, days: number) {
  const [y, m, d] = iso.split('-').map(Number)
  return isoDay(new Date(y, m - 1, d + days, 12))
}

/**
 * ‹ Tue 29 · Wed 30 · [Thu 1 Oct] · Fri 2 · Sat 3 › — the diet screen's day
 * picker. The picked day sits in the middle; the arrows step a day at a time,
 * and tapping the picked day opens the phone's own calendar for a far jump.
 */
export function DayStrip({ value, onChange }: { value: string; onChange: (iso: string) => void }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const days = [-2, -1, 0, 1, 2].map(n => shift(value, n))
  const at = (iso: string) => `${iso}T12:00:00`

  return (
    <div className="flex items-center gap-1">
      <button type="button" onClick={() => onChange(shift(value, -1))} aria-label={t('trainee.diet.prevDay')}
        className="w-8 h-12 shrink-0 rounded-full flex items-center justify-center text-ink-900">
        <ChevronLeft className="w-5 h-5 rtl-mirror" />
      </button>
      <div className="flex-1 grid grid-cols-5 gap-1.5">
        {days.map(iso => {
          const on = iso === value
          const firstOfMonth = iso.endsWith('-01')
          const body = (
            <>
              <span className={`block text-[11px] ${on ? 'text-on-fill opacity-90' : 'text-ink-500'}`}>
                {fmt.date(at(iso), { weekday: 'short' })}
              </span>
              <span className={`block text-sm font-semibold mt-0.5 ${on ? 'text-on-fill' : 'text-ink-900'}`}>
                {on || firstOfMonth
                  ? fmt.date(at(iso), { day: 'numeric', month: 'short' })
                  : fmt.date(at(iso), { day: 'numeric' })}
              </span>
            </>
          )
          return on ? (
            <label key={iso} className="relative h-[58px] rounded-2xl bg-brand-fill flex flex-col items-center justify-center
                                        shadow-card cursor-pointer fl-pop">
              {body}
              <input type="date" value={value} aria-label={t('client.diet.pickDay')}
                onChange={e => e.target.value && onChange(e.target.value)}
                onClick={e => { try { (e.currentTarget as HTMLInputElement).showPicker?.() } catch { /* opens on focus */ } }}
                className="absolute inset-0 opacity-0 cursor-pointer" />
            </label>
          ) : (
            <button key={iso} type="button" onClick={() => onChange(iso)}
              className="h-[58px] rounded-2xl border border-ink-100 bg-surface flex flex-col items-center justify-center
                         active:scale-95 transition-transform">
              {body}
            </button>
          )
        })}
      </div>
      <button type="button" onClick={() => onChange(shift(value, 1))} aria-label={t('trainee.diet.nextDay')}
        className="w-8 h-12 shrink-0 rounded-full flex items-center justify-center text-ink-900">
        <ChevronRight className="w-5 h-5 rtl-mirror" />
      </button>
    </div>
  )
}
