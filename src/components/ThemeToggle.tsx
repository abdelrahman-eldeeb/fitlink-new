import { Moon } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Card } from './Card'
import { useTheme } from '../context/ThemeContext'

/**
 * Dark mode switch, shown on the client, coach and gym profile screens.
 *
 * A real <button role="switch"> rather than a styled checkbox, so it is
 * reachable by keyboard and announced with its on/off state by screen readers.
 */
export function ThemeToggle() {
  const { t } = useTranslation()
  const { theme, toggleTheme } = useTheme()
  const isDark = theme === 'dark'

  return (
    <Card className="flex items-center gap-3">
      <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
        <Moon className="w-5 h-5 text-brand" />
      </div>
      <div className="flex-1 min-w-0">
        <p className="font-semibold text-ink-900">{t('settings.theme.title')}</p>
        <p className="text-xs text-ink-500">{t('settings.theme.subtitle')}</p>
      </div>
      <button
        type="button"
        role="switch"
        aria-checked={isDark}
        aria-label={t('settings.theme.ariaLabel')}
        onClick={toggleTheme}
        className={`relative w-12 h-7 rounded-pill flex-shrink-0 transition-colors ${
          isDark ? 'bg-brand-fill' : 'bg-ink-300'
        }`}
      >
        {/* start-0 anchors the knob to whichever edge is "off" for the current
            direction; translate-x is a physical axis, so RTL needs the sign
            flipped or the knob would slide out of the track. */}
        <span
          className={`absolute top-1 start-0 w-5 h-5 rounded-full bg-surface shadow-sm
                      transition-transform ${
                        isDark ? 'translate-x-6 rtl:-translate-x-6' : 'translate-x-1 rtl:-translate-x-1'
                      }`}
        />
      </button>
    </Card>
  )
}
