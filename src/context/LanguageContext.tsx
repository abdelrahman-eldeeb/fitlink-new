import { createContext, useContext, useEffect, type ReactNode } from 'react'
import { useTranslation } from 'react-i18next'
import { directionOf, intlLocaleOf, type Language } from '../i18n'

interface LanguageContextValue {
  language: Language
  /** 'rtl' while Arabic is active, 'ltr' otherwise. */
  direction: 'ltr' | 'rtl'
  /** BCP-47 tag for Intl date/time formatting; undefined in English (see intlLocaleOf). */
  locale: string | undefined
  setLanguage: (language: Language) => void
}

const LanguageContext = createContext<LanguageContextValue | null>(null)

/**
 * Keeps <html lang> and <html dir> in step with i18next's active language.
 *
 * Deliberately shaped like ThemeContext: the switch is a plain state change,
 * so React re-renders in place — no remount, no reload, no route change. Only
 * the two html attributes and the resource bundle differ afterwards.
 *
 * Persistence is handled by i18next's LanguageDetector cache (localStorage key
 * `fitlink-lang`), so changeLanguage() is the only write path and there is no
 * second copy of the value to keep in sync.
 */
export function LanguageProvider({ children }: { children: ReactNode }) {
  const { i18n } = useTranslation()
  const language = (i18n.resolvedLanguage ?? 'en') as Language
  const direction = directionOf(language)

  useEffect(() => {
    document.documentElement.lang = language
    document.documentElement.dir = direction
  }, [language, direction])

  const setLanguage = (next: Language) => {
    if (next !== language) i18n.changeLanguage(next)
  }

  return (
    <LanguageContext.Provider
      value={{ language, direction, locale: intlLocaleOf(language), setLanguage }}
    >
      {children}
    </LanguageContext.Provider>
  )
}

export function useLanguage() {
  const context = useContext(LanguageContext)
  if (!context) throw new Error('useLanguage must be used inside a LanguageProvider')
  return context
}
