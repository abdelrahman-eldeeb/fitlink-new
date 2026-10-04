import { useEffect } from 'react'
import { BackButton } from './BackButton'

interface TopHeaderProps {
  title: string
  subtitle?: string
  /** False only on a role's tab-bar screens and other entry points, which have
   *  nothing to go back to. Every screen reached from another one keeps it. */
  showBack?: boolean
  /** Where Back goes when there is no history — see BackButton. */
  backFallback?: string
  action?: React.ReactNode
}

export function TopHeader({ title, subtitle, showBack = true, backFallback, action }: TopHeaderProps) {
  // The header's title is the screen's name, already translated, so it doubles
  // as the tab and history title — every tab used to read just "FitLink".
  // Screens without a header (the role homes, sign-in) keep the app name; the
  // cleanup restores it so they never inherit the previous screen's title.
  useEffect(() => {
    if (!title) return
    document.title = `${title} · FitLink`
    return () => { document.title = 'FitLink' }
  }, [title])

  return (
    <div className="flex items-center justify-between px-5 pt-5 pb-4">
      <div className="flex items-center gap-3 min-w-0">
        {showBack && <BackButton fallback={backFallback} />}
        <div className="min-w-0">
          {/* Tab roots (no Back) get the large screen title; pushed screens a compact one. */}
          {title && <h1 className={`text-ink-900 ${showBack ? 'text-lg font-bold leading-tight' : 'text-h1'}`}>{title}</h1>}
          {subtitle && <p className="text-xs text-ink-500 mt-0.5">{subtitle}</p>}
        </div>
      </div>
      {action}
    </div>
  )
}
