import { useState } from 'react'
import { Check } from 'lucide-react'
import { Button } from './Button'
import { PromptModal } from './PromptModal'
import { StarRating } from './StarRating'
import { usePostSessionPrompt } from '../hooks/usePostSessionPrompt'
import type { BookingResponse } from '../types'

type Hook = ReturnType<typeof usePostSessionPrompt>

/** Renders the "How did your session go?" popup + its report-a-problem
 *  modal + toast, driven by usePostSessionPrompt. Shared between
 *  ClientLayout and CoachLayout so it stays mounted (and visible) across
 *  every page in that role's section, not just Home/My Bookings. */
export function PostSessionPrompt({
  promptBooking, setPromptBooking,
  disputeBookingId, setDisputeBookingId,
  ratingBooking, setRatingBooking,
  busyId, toast, role,
  handleComplete, handleRaiseDispute, submitRating,
}: Hook) {
  return (
    <>
      {toast && (
        <div className="fixed top-3 left-1/2 -translate-x-1/2 z-[60] bg-teal-50 border border-teal-100
                        text-teal-700 text-sm rounded-xl px-4 py-3 shadow-lg max-w-[90%]">
          {toast}
        </div>
      )}

      {promptBooking && (
        <PostSessionPopup
          promptBooking={promptBooking}
          busyId={busyId}
          // US-21 — in-person completion stays coach-confirmed; a client
          // can only self-complete an online session.
          canComplete={role === 'COACH' || promptBooking.sessionType === 'ONLINE'
            || promptBooking.sessionType === 'ASSESSMENT_ONLINE'}
          onComplete={() => handleComplete(promptBooking.id)}
          onReportIssue={() => { setPromptBooking(null); setDisputeBookingId(promptBooking.id) }}
          onDismiss={() => setPromptBooking(null)}
        />
      )}

      {ratingBooking && (
        <RatingPopup
          busyId={busyId}
          onSubmit={(stars, review) => submitRating(stars, review)}
          onSkip={() => setRatingBooking(null)}
        />
      )}

      <PromptModal open={disputeBookingId !== null} title="Report a problem"
        label="What went wrong?" onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute} />
    </>
  )
}

function RatingPopup({
  busyId, onSubmit, onSkip,
}: {
  busyId: string | null
  onSubmit: (stars: number, reviewText: string) => void
  onSkip: () => void
}) {
  const [stars, setStars] = useState(0)
  const [reviewText, setReviewText] = useState('')
  const submitting = busyId?.startsWith('rate-') ?? false

  return (
    <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
      <div className="bg-white rounded-card w-full p-6 shadow-xl">
        <p className="font-bold text-ink-900 text-center mb-1">Rate your coach</p>
        <p className="text-sm text-ink-500 text-center mb-4">
          How was your session? Your feedback helps other clients choose.
        </p>
        <div className="flex justify-center mb-4">
          <StarRating value={stars} onChange={setStars} size={32} />
        </div>
        <textarea
          value={reviewText}
          onChange={e => setReviewText(e.target.value)}
          placeholder="Optional written review…"
          rows={3}
          className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                     focus:border-teal-500 mb-4 resize-none"
        />
        <div className="space-y-3">
          <Button fullWidth disabled={stars === 0 || submitting}
            onClick={() => onSubmit(stars, reviewText)}>
            {submitting ? 'Submitting…' : (
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> Submit rating
              </span>
            )}
          </Button>
          <button className="w-full text-xs text-ink-500 py-2" onClick={onSkip}>
            Skip
          </button>
        </div>
      </div>
    </div>
  )
}

function PostSessionPopup({
  promptBooking, busyId, canComplete, onComplete, onReportIssue, onDismiss,
}: {
  promptBooking: BookingResponse
  busyId: string | null
  canComplete: boolean
  onComplete: () => void
  onReportIssue: () => void
  onDismiss: () => void
}) {
  return (
    <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
      <div className="bg-white rounded-card w-full p-6 shadow-xl">
        <p className="font-bold text-ink-900 text-center mb-1">How did your session go?</p>
        <p className="text-sm text-ink-500 text-center mb-5">
          {new Date(promptBooking.scheduledStart).toLocaleDateString(undefined, {
            weekday: 'long', month: 'short', day: 'numeric',
          })}
        </p>
        <div className="space-y-3">
          {canComplete ? (
            <Button fullWidth disabled={busyId === `complete-${promptBooking.id}`} onClick={onComplete}>
              {busyId === `complete-${promptBooking.id}` ? 'Saving…' : (
                <span className="inline-flex items-center justify-center gap-1.5">
                  <Check className="w-4 h-4" /> Mark as completed
                </span>
              )}
            </Button>
          ) : (
            <p className="text-xs text-ink-500 text-center">
              Your coach will mark this in-person session as completed.
            </p>
          )}
          <Button fullWidth variant="outline" onClick={onReportIssue}>
            Report an issue
          </Button>
          <button className="w-full text-xs text-ink-500 py-2" onClick={onDismiss}>
            Remind me later
          </button>
        </div>
      </div>
    </div>
  )
}
