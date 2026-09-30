import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { useLanguage } from '../context/LanguageContext'

const WEEKDAYS: Record<string, string> = {
  Mon: 'MONDAY', Tue: 'TUESDAY', Wed: 'WEDNESDAY', Thu: 'THURSDAY', Fri: 'FRIDAY', Sat: 'SATURDAY', Sun: 'SUNDAY',
}
const MONTHS = ['Jan', 'Feb', 'Mar', 'Apr', 'May', 'Jun', 'Jul', 'Aug', 'Sep', 'Oct', 'Nov', 'Dec']

/**
 * Locale-aware date, time and money formatting.
 *
 * Every screen used to call `toLocaleDateString(undefined, …)`, which pins the
 * output to the browser's locale and stays English even after the user picks
 * Arabic. These helpers pass the *app's* locale instead. In English that value
 * is `undefined`, so English output is unchanged from before.
 *
 * Money is not Intl-formatted: `Intl.NumberFormat` would start inserting
 * thousands separators into prices that render without them today. Instead the
 * amount is interpolated into a translated pattern, so the currency word and
 * its side of the number are decided by the translation file rather than by
 * string concatenation in a component.
 */
export function useFormat() {
  const { locale } = useLanguage()
  const { t } = useTranslation()

  return useMemo(
    () => ({
      /** e.g. fmt.date(iso, { weekday: 'short', month: 'short', day: 'numeric' }) */
      date: (value: string | number | Date, options?: Intl.DateTimeFormatOptions) =>
        new Date(value).toLocaleDateString(locale, options),

      time: (value: string | number | Date, options?: Intl.DateTimeFormatOptions) =>
        new Date(value).toLocaleTimeString(locale, options),

      /** "EGP 250.00" in English, "٢٥٠٫٠٠ ج.م" shape in Arabic — pattern lives in translation.json. */
      egp: (amount: number | null | undefined) =>
        t('common.currency.egp', { amount: (amount ?? 0).toFixed(2) }),

      /** A plain count with the locale's grouping — "8,421". Not for money,
       *  which keeps its ungrouped pattern above. */
      count: (value: number) => value.toLocaleString(locale, { maximumFractionDigits: 0 }),

      /** A distance the server computed — "450 m", "2.4 km", "18 km". */
      distance: (km: number) =>
        km < 1
          ? t('common.distanceM', { m: (Math.max(10, Math.round(km * 100) * 10)).toLocaleString(locale) })
          : t('common.distanceKm', {
              km: km.toLocaleString(locale, { maximumFractionDigits: km < 10 ? 1 : 0 }),
            }),

      /** Same as egp() but without forced decimals, for whole-pound figures. */
      egpWhole: (amount: number | null | undefined) =>
        t('common.currency.egp', { amount: String(amount ?? 0) }),

      /** A reporting trend's bucket label. The server sends them in English —
       *  "09:00", "Mon 14", "Week 2", "Sep 2026" (TrendBucketUtil) — so they are
       *  re-rendered here; anything unrecognised passes through unchanged. */
      trendLabel: (label: string) => {
        const week = /^Week (\d)$/.exec(label)
        if (week) return t('chart.weekN', { n: Number(week[1]).toLocaleString(locale) })
        const day = /^(Mon|Tue|Wed|Thu|Fri|Sat|Sun) (\d{1,2})$/.exec(label)
        if (day) return `${t(`weekday.short.${WEEKDAYS[day[1]]}`)} ${Number(day[2]).toLocaleString(locale)}`
        const month = /^([A-Z][a-z]{2}) (\d{4})$/.exec(label)
        if (month && MONTHS.includes(month[1])) {
          return new Date(Number(month[2]), MONTHS.indexOf(month[1]), 1)
            .toLocaleDateString(locale, { month: 'short', year: 'numeric' })
        }
        return label
      },
    }),
    [locale, t]
  )
}
