import { useCallback } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { ArrowLeftIcon } from './Icons'
import { hasInAppHistory, parentOf } from '../lib/navigation'

/**
 * Back, the one way: to the screen the user came from, or — when this tab has
 * no FitLink screen behind it (deep link, notification, fresh tab) — to the
 * screen's parent, replacing the current entry so the system Back button does
 * not return to it.
 *
 * `fallback` overrides the parent for a screen that knows better, such as a
 * sub-view held in history state whose parent is the same path without it.
 *
 * It only ever navigates. It never signs anyone out, submits or confirms; a
 * screen with unsaved input guards the leave itself (useUnsavedChangesGuard),
 * which catches this button, the tab bar and the system Back alike.
 */
export function useBack(fallback?: string) {
  const navigate = useNavigate()
  const { pathname } = useLocation()
  return useCallback(() => {
    if (hasInAppHistory()) navigate(-1)
    else navigate(fallback ?? parentOf(pathname), { replace: true })
  }, [navigate, pathname, fallback])
}

export function BackButton({ fallback, className = '' }: { fallback?: string; className?: string }) {
  const { t } = useTranslation()
  const back = useBack(fallback)
  return (
    <button
      type="button"
      onClick={back}
      aria-label={t('common.goBack')}
      /* 44px is the iOS HIG minimum tap target. The arrow mirrors in Arabic
         (rtl-mirror), and the button sits at the start edge either way. */
      className={`w-11 h-11 shrink-0 flex items-center justify-center rounded-full bg-ink-100 hover:bg-ink-300 transition-colors ${className}`}
    >
      <ArrowLeftIcon size={18} />
    </button>
  )
}
