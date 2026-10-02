import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { AlertCircle, Check, Clock, Star } from 'lucide-react'
import { Button } from './Button'
import { StarRating } from './StarRating'
import { isLowRating } from '../lib/rating'

/**
 * The rating strip on a completed session / class / package / membership card.
 *
 * Three states, and which one shows is decided by the server's my-ratings map
 * rather than anything local:
 *
 *  - not yet rated — five live stars. Picking one doesn't send it; it opens
 *    the step below, so the client can add a written review the way the popup
 *    lets them. The stars stay live until they submit, so a misplaced tap is
 *    just re-tapped rather than being a permanent rating.
 *  - picked, not submitted — the optional review box, a submit button, and on
 *    a low rating the same "submit and report an issue" the popup offers.
 *  - already rated — the same five stars, read-only. A rating is one per thing
 *    on the server (submitting twice is a 409), so an editable-looking control
 *    would be a lie.
 *
 * The problem-report offer follows the popup's rule exactly — low ratings only
 * (see LOW_RATING_THRESHOLD) — and disappears once a report exists, since a
 * dispute is likewise one per thing.
 */
export function CardRating({
  stars, busy = false, onRate,
  canReport = false, reported = false, onReport,
  label,
  prompt,
  canWriteReview = true,
  reviewTargetNote = null,
  reviewSpentNote,
  unavailable = false,
  onRetry,
  starSize = 18,
  roomy = false,
}: {
  /** Stars already submitted, or null if this hasn't been rated yet. */
  stars: number | null
  busy?: boolean
  /** Submits. `report` asks the caller to open its report form afterwards. */
  onRate: (stars: number, reviewText: string, report: boolean) => void
  /** Sessions, classes, packages and memberships can all be disputed. */
  canReport?: boolean
  /** A report already exists for this one, so it can't be raised again. */
  reported?: boolean
  onReport?: () => void
  label?: string
  prompt?: string
  /**
   * Whether this client still has their one written review left for whoever
   * this card is about. False hides the box rather than accepting prose the
   * server would silently drop — the cap is one review per coach and one per
   * gym, and stars are never affected either way.
   */
  canWriteReview?: boolean
  /** Who the review will be posted for, when that isn't obvious — a class
   *  rating can land on the gym, the coach, or both. A whole translated
   *  sentence: see reviewTargetNote. */
  reviewTargetNote?: string | null
  /** Shown in place of the box once the review is spent. */
  reviewSpentNote?: string
  /**
   * The ratings map failed to load, so whether this is rated is unknown.
   *
   * Distinct from "not rated": drawing live stars here would invite a rating
   * that the server may reject as a duplicate, which is exactly the confusion
   * this state exists to prevent.
   */
  unavailable?: boolean
  onRetry?: () => void
  /** Bigger stars and label, for the My Bookings cards. */
  starSize?: number
  /** More room above the strip, matching those cards' spacing. */
  roomy?: boolean
}) {
  const { t } = useTranslation()
  const rated = stars != null
  const [picked, setPicked] = useState(0)
  const [reviewText, setReviewText] = useState('')

  // Nothing is known about this rating, so nothing is offered or claimed.
  if (unavailable && !rated) {
    return (
      <div className={`${roomy ? 'mt-1 pt-3' : 'mt-2 pt-2'} border-t border-ink-100`}>
        <p className="text-xs text-ink-500 inline-flex items-center gap-1.5">
          <AlertCircle className="w-3.5 h-3.5 text-amber-500" />
          {t('rating.loadFailed')}
          {onRetry && (
            <button onClick={onRetry} className="text-brand font-semibold underline">
              {t('rating.retry')}
            </button>
          )}
        </p>
      </div>
    )
  }

  return (
    <div className={`${roomy ? 'mt-1 pt-3' : 'mt-2 pt-2'} border-t border-ink-100`}>
      <div className="flex items-center gap-2">
        <span className={`${roomy ? 'text-sm me-1' : 'text-xs'} text-ink-500 inline-flex items-center gap-1`}>
          <Star className={`${roomy ? 'w-[18px] h-[18px]' : 'w-3.5 h-3.5'} text-amber-500`} />
          {rated ? (label ?? t('rating.yourRating')) : (prompt ?? t('rating.rateThis'))}
        </span>
        {/* Omitting onChange is what makes StarRating read-only. */}
        <StarRating
          value={rated ? stars : picked}
          onChange={rated || busy ? undefined : setPicked}
          size={starSize}
        />
        {busy && <span className="text-xs text-ink-400">{t('common.saving')}</span>}
      </div>

      {!rated && picked > 0 && (
        <div className="mt-2">
          {canWriteReview ? (
            <>
              <textarea
                value={reviewText}
                onChange={e => setReviewText(e.target.value)}
                placeholder={t('rating.reviewPlaceholder')}
                rows={2}
                disabled={busy}
                className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                           focus:border-border-brand mb-2 resize-none"
              />
              {reviewTargetNote && (
                <p className="text-xs text-ink-500 mb-2">{reviewTargetNote}</p>
              )}
            </>
          ) : (
            <p className="text-xs text-ink-500 mb-2">{reviewSpentNote ?? t('rating.reviewSpent')}</p>
          )}
          <div className="flex gap-2">
            <Button className="flex-1 h-10" loading={busy}
              onClick={() => onRate(picked, reviewText, false)}>
              {busy ? t('common.submitting') : (
                <span className="inline-flex items-center justify-center gap-1.5">
                  <Check className="w-4 h-4" /> {t('rating.submit')}
                </span>
              )}
            </Button>
            {canReport && isLowRating(picked) && (
              <Button variant="outline" className="flex-1 h-10" disabled={busy}
                onClick={() => onRate(picked, reviewText, true)}>
                {t('rating.submitAndReport')}
              </Button>
            )}
          </div>
        </div>
      )}

      {rated && canReport && (
        reported ? (
          <p className="text-xs text-amber-700 font-medium mt-1.5 inline-flex items-center gap-1">
            <Clock className="w-3.5 h-3.5" /> {t('rating.issueReported')}
          </p>
        ) : isLowRating(stars!) && (
          <button onClick={onReport} className="text-xs text-red-600 font-semibold mt-1.5">
            {t('rating.reportIssue')}
          </button>
        )
      )}
    </div>
  )
}
