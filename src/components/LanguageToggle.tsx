import { Languages } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Card } from './Card'
import { useLanguage } from '../context/LanguageContext'
import { SUPPORTED_LANGUAGES, type Language } from '../i18n'

/**
 * Language switcher, shown on the client, coach and gym profile screens
 * directly alongside ThemeToggle and built from the same Card + icon + control
 * skeleton so the two read as one settings group.
 *
 * A radiogroup rather than a two-state switch: with more than an on/off choice
 * a switch has no way to announce *which* language is selected. Each option is
 * labelled in its own language (never "Arabic" in English), which is the
 * convention users expect from a language menu.
 */
/** `bare` drops the card for a screen that groups its settings as divided
 *  rows (the coach profile, 2026-10-02) instead of stacked cards. */
export function LanguageToggle({ bare = false }: { bare?: boolean } = {}) {
  const { t } = useTranslation()
  const { language, setLanguage } = useLanguage()

  return (
    <Wrap bare={bare}>
      <div className={bare ? 'w-6 flex items-center justify-center flex-shrink-0' : 'w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0'}>
        <Languages className="w-5 h-5 text-brand" />
      </div>
      <div className="flex-1 min-w-0">
        <p className="font-semibold text-ink-900">{t('settings.language.title')}</p>
        <p className="text-xs text-ink-500">{t('settings.language.subtitle')}</p>
      </div>
      <div
        role="radiogroup"
        aria-label={t('settings.language.title')}
        className="flex items-center gap-1 p-1 rounded-pill bg-ink-100 flex-shrink-0"
      >
        {SUPPORTED_LANGUAGES.map((code: Language) => {
          const selected = language === code
          return (
            <button
              key={code}
              type="button"
              role="radio"
              aria-checked={selected}
              /* The visible label is already in the target language, so the
                 accessible name has to carry a lang hint for screen readers
                 announcing it inside the opposite-language page. */
              lang={code}
              onClick={() => setLanguage(code)}
              className={`min-h-[32px] px-3 rounded-pill text-xs font-semibold transition-colors ${
                selected ? 'bg-brand-fill text-on-fill' : 'text-ink-700'
              }`}
            >
              {t(`settings.language.option.${code}`)}
            </button>
          )
        })}
      </div>
    </Wrap>
  )
}

function Wrap({ bare, children }: { bare: boolean; children: React.ReactNode }) {
  return bare
    ? <div className="flex items-center gap-3 py-3">{children}</div>
    : <Card className="flex items-center gap-3">{children}</Card>
}
