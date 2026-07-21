import { Button } from './Button'
import { PromptModal } from './PromptModal'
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
  busyId, toast,
  handleComplete, handleRaiseDispute,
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
          onComplete={() => handleComplete(promptBooking.id)}
          onReportIssue={() => { setPromptBooking(null); setDisputeBookingId(promptBooking.id) }}
          onDismiss={() => setPromptBooking(null)}
        />
      )}

      <PromptModal open={disputeBookingId !== null} title="Report a problem"
        label="What went wrong?" onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute} />
    </>
  )
}

function PostSessionPopup({
  promptBooking, busyId, onComplete, onReportIssue, onDismiss,
}: {
  promptBooking: BookingResponse
  busyId: string | null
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
          <Button fullWidth disabled={busyId === `complete-${promptBooking.id}`} onClick={onComplete}>
            {busyId === `complete-${promptBooking.id}` ? 'Saving…' : '✓ Mark as completed'}
          </Button>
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
