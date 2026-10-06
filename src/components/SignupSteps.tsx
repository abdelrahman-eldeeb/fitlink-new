import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router-dom'

/**
 * A sign-up split into short steps (client 3, coach 5), kept as ONE form: the
 * answers live in the page's state and are sent once, by the last step.
 *
 * Each step is a history entry on the page's own path (`state.step`), so the
 * screen's Back, the phone's Back and the iOS edge swipe all step back without
 * losing anything typed — pair with useUnsavedChangesGuard(…, { samePathFree }).
 * `firstIncomplete` is the first step whose required answers are missing: a
 * refresh (state kept, answers gone) or a link lands there, not past it.
 */
export function useSignupStep(firstIncomplete: number) {
  const location = useLocation()
  const navigate = useNavigate()
  const requested = (location.state as { step?: number } | null)?.step ?? 1
  const step = Math.min(requested, firstIncomplete)

  function goTo(next: number) {
    navigate(location.pathname + location.search, {
      state: { ...(location.state as object | null), step: next },
    })
  }

  /** Back through the steps' own history entries, e.g. to the step a server
   *  refusal is about. */
  function backTo(target: number) {
    if (target < step) navigate(target - step)
  }

  return { step, goTo, backTo }
}

/** Thin segments, done and current filled — fills from the right in Arabic,
 *  since the row follows the page's direction. */
export function SignupProgress({ step, total }: { step: number; total: number }) {
  const { t } = useTranslation()
  const label = t('auth.register.stepOf', { current: step, total })
  return (
    <div className="px-5 pb-2">
      <div className="flex gap-1.5" role="progressbar" aria-valuemin={1} aria-valuemax={total}
        aria-valuenow={step} aria-label={label}>
        {Array.from({ length: total }, (_, i) => (
          <span key={i} className={`h-1 flex-1 rounded-full transition-colors ${i < step ? 'bg-brand-fill' : 'bg-ink-300'}`} />
        ))}
      </div>
      <p className="text-xs text-ink-500 mt-2">{label}</p>
    </div>
  )
}
