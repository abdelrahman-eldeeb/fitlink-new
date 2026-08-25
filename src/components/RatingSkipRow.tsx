/**
 * The two ways out of a rating popup without rating.
 *
 * Skip answers for this one thing; "Don't remind me again" answers for all of
 * them, permanently. They sit side by side because the difference between them
 * is the whole point — a client who is only busy today should not have to reach
 * for the permanent option, and one who never wants to be asked should not have
 * to skip forever to get there. Neither costs them the ability to rate: the
 * stars stay on every completed card (see CardRating).
 *
 * Its own file rather than a local helper in PostSessionPrompt, because
 * ClassRatingPopup needs it too and importing it from there would close a
 * cycle.
 */
import { useTranslation } from 'react-i18next'

export function RatingSkipRow({
  onSkip, onDontRemind,
}: {
  onSkip: () => void
  onDontRemind: () => void
}) {
  const { t } = useTranslation()
  return (
    <div className="flex items-center justify-center gap-4 pt-1">
      <button className="text-xs text-ink-500 py-2" onClick={onSkip}>
        {t('rating.skip')}
      </button>
      <span className="text-ink-200">·</span>
      <button className="text-xs text-ink-500 py-2" onClick={onDontRemind}>
        {t('rating.dontRemind')}
      </button>
    </div>
  )
}
