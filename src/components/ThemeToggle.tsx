import { Sun } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Card } from './Card'
import { useTheme } from '../context/ThemeContext'

/**
 * Light mode switch, shown on the client, coach and gym profile screens. Dark
 * is the default (owner, 2026-10-06), so the switch turns light mode on.
 *
 * A real <button role="switch"> rather than a styled checkbox, so it is
 * reachable by keyboard and announced with its on/off state by screen readers.
 */
/** `bare` drops the card for a screen that groups its settings as divided
 *  rows (the coach profile, 2026-10-02) instead of stacked cards. */
export function ThemeToggle({ bare = false }: { bare?: boolean } = {}) {
  const { t } = useTranslation()
  const { theme, toggleTheme } = useTheme()
  const isLight = theme === 'light'

  return (
    <Wrap bare={bare}>
      <div className={bare ? 'w-6 flex items-center justify-center flex-shrink-0' : 'w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0'}>
        <Sun className="w-5 h-5 text-brand" />
      </div>
      <div className="flex-1 min-w-0">
        <p className="font-semibold text-ink-900">{t('settings.theme.title')}</p>
        <p className="text-xs text-ink-500">{t('settings.theme.subtitle')}</p>
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={isLight}
        aria-label={t('settings.theme.ariaLabel')}
        onClick={toggleTheme}
        className={`relative w-12 h-7 rounded-pill flex-shrink-0 transition-colors ${
          isLight ? 'bg-brand-fill' : 'bg-ink-300'
        }`}
      >
        {/* start-0 anchors the knob to whichever edge is "off" for the current
            direction; translate-x is a physical axis, so RTL needs the sign
            flipped or the knob would slide out of the track. */}
        <span
          className={`absolute top-1 start-0 w-5 h-5 rounded-full bg-surface shadow-sm
                      transition-transform ${
                        isLight ? 'translate-x-6 rtl:-translate-x-6' : 'translate-x-1 rtl:-translate-x-1'
                      }`}
        />
      </button>
    </Wrap>
  )
}

function Wrap({ bare, children }: { bare: boolean; children: React.ReactNode }) {
  return bare
    ? <div className="flex items-center gap-3 py-3">{children}</div>
    : <Card className="flex items-center gap-3">{children}</Card>
}
