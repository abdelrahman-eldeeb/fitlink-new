import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { useLanguage } from '../context/LanguageContext'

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

      /** Same as egp() but without forced decimals, for whole-pound figures. */
      egpWhole: (amount: number | null | undefined) =>
        t('common.currency.egp', { amount: String(amount ?? 0) }),
    }),
    [locale, t]
  )
}
