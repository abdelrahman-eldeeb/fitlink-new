import { useState } from 'react'
import { Check } from 'lucide-react'
import { Button } from './Button'
import { RatingSkipRow } from './RatingSkipRow'
import { StarRating } from './StarRating'
import { isLowRating } from '../lib/rating'

/**
 * The "How was your class?" popup.
 *
 * Rendered by PostSessionPrompt at the layout level rather than by My Bookings,
 * so it follows the client across pages and takes its turn in that component's
 * one-at-a-time queue instead of opening on top of a session rating.
 */

export function ClassRatingPopup({
  busy, className, gymName, coachName, canReviewCoach, canReviewGym,
  onSubmit, onSubmitAndReport, onSkip, onDontRemind,
}: {
  busy: boolean
  className: string
  gymName: string
  coachName: string | null
  canReviewCoach: boolean
  canReviewGym: boolean
  onSubmit: (stars: number, reviewText: string) => void
  onSubmitAndReport: (stars: number, reviewText: string) => void
  onSkip: () => void
  onDontRemind: () => void
}) {
  const [stars, setStars] = useState(0)
  const [reviewText, setReviewText] = useState('')
  const lowRating = isLowRating(stars)

  // A written review is capped at one per gym and one per coach, independently.
  // The box stays as long as at least one side can still take it; the note says
  // where it will land so a half-eligible review isn't misread as covering both.
  const coachApplies = coachName != null && canReviewCoach
  const canWriteReview = canReviewGym || coachApplies
  const reviewTarget = canReviewGym && coachApplies ? `the gym and ${coachName}`
    : canReviewGym ? 'the gym'
    : coachApplies ? coachName
    : null

  return (
    <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
      <div className="bg-surface rounded-card w-full p-6 shadow-xl">
        <p className="font-bold text-ink-900 text-center mb-1">How was your class?</p>
        {/* Which class — the popup can fire days later, or for one of several
            the client attended, so naming it is the difference between a
            considered rating and a guess. */}
        <p className="text-sm text-ink-500 text-center mb-1">{className} · {gymName}</p>
        <p className="text-sm text-ink-500 text-center mb-4">
          Your feedback helps other clients choose.
        </p>
        {/* The one star value is recorded against both the gym and the coach who
            ran the class, so say so rather than letting it look gym-only. */}
        {coachName && (
          <p className="text-xs text-ink-500 text-center mb-4">
            This rates the gym and <span className="font-medium text-ink-700">{coachName}</span>,
            who ran the class.
          </p>
        )}
        <div className="flex justify-center mb-4">
          <StarRating value={stars} onChange={setStars} size={32} />
        </div>
        {canWriteReview ? (
          <>
            <textarea
              value={reviewText}
              onChange={e => setReviewText(e.target.value)}
              placeholder="Optional written review…"
              rows={3}
              className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                         focus:border-border-brand mb-1 resize-none"
            />
            <p className="text-xs text-ink-500 mb-4">Your review will be posted for {reviewTarget}.</p>
          </>
        ) : (
          <p className="text-xs text-ink-500 mb-4 text-center">
            You've already reviewed this gym{coachName ? ` and ${coachName}` : ''}, so your
            stars are recorded without a new written review.
          </p>
        )}
        <div className="space-y-3">
          <Button fullWidth loading={busy} disabled={stars === 0} onClick={() => onSubmit(stars, reviewText)}>
            {busy ? 'Submitting…' : (
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> Submit rating
              </span>
            )}
          </Button>
          {lowRating && (
            <Button fullWidth variant="outline" disabled={busy}
              onClick={() => onSubmitAndReport(stars, reviewText)}>
              Submit and report an issue
            </Button>
          )}
          <RatingSkipRow onSkip={onSkip} onDontRemind={onDontRemind} />
        </div>
      </div>
    </div>
  )
}
