import i18n from 'i18next'
import { initReactI18next } from 'react-i18next'
import LanguageDetector from 'i18next-browser-languagedetector'
import en from '../locales/en/translation.json'
import ar from '../locales/ar/translation.json'

export const LANG_STORAGE_KEY = 'fitlink-lang'

export const SUPPORTED_LANGUAGES = ['en', 'ar'] as const
export type Language = (typeof SUPPORTED_LANGUAGES)[number]

/** The one place that knows which languages read right-to-left. */
export function directionOf(language: string): 'ltr' | 'rtl' {
  return language === 'ar' ? 'rtl' : 'ltr'
}

/**
 * BCP-47 tag handed to Intl for dates and times.
 *
 * English resolves to `undefined` on purpose — every existing call site passed
 * `undefined` (i.e. the browser's own locale) and English output has to stay
 * byte-identical to what it renders today, so this must not start pinning it
 * to en-US.
 *
 * `-u-nu-latn` pins Arabic to Latin digits (1, 2, 3) rather than Eastern
 * Arabic ones (١, ٢, ٣), which is what Alexandria price tags and gym clocks
 * use. Delete the suffix here — nowhere else — to switch to Arabic digits.
 */
export function intlLocaleOf(language: string): string | undefined {
  return language === 'ar' ? 'ar-EG-u-nu-latn' : undefined
}

i18n
  // Detection is deliberately localStorage-only: `navigator.language` is NOT
  // consulted, so a phone set to Arabic still opens FitLink in English and the
  // user opts in from their profile screen. Same stance ThemeContext takes on
  // prefers-color-scheme.
  .use(LanguageDetector)
  .use(initReactI18next)
  .init({
    resources: {
      en: { translation: en },
      ar: { translation: ar },
    },
    fallbackLng: 'en',
    supportedLngs: SUPPORTED_LANGUAGES as unknown as string[],
    detection: {
      order: ['localStorage'],
      caches: ['localStorage'],
      lookupLocalStorage: LANG_STORAGE_KEY,
    },
    interpolation: {
      // React already escapes everything it renders.
      escapeValue: false,
    },
    // A key missing from ar/translation.json renders its English value rather
    // than the raw key, so a half-finished Arabic file never shows the user
    // something like "client.profile.title".
    returnNull: false,
  })

export default i18n
