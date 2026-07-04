import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { disputesApi } from '../../api/admin'
import type { BookingResponse, DisputeResponse } from '../../types'

const SEEN_KEY = 'fitlink_seen_complete_prompt'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

function isPast(b: BookingResponse) {
  return new Date(b.scheduledEnd) < new Date()
}

function isFuture(b: BookingResponse) {
  return new Date(b.scheduledStart) > new Date()
}

export function ClientMyBookings() {
  const { profileId, user } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [disputes, setDisputes] = useState<Record<number, DisputeResponse>>({})
  const [loading, setLoading] = useState(true)

  // Post-session popup
  const [promptBooking, setPromptBooking] = useState<BookingResponse | null>(null)

  // Dispute modal
  const [disputeBookingId, setDisputeBookingId] = useState<number | null>(null)

  // Cancel confirm
  const [cancelBookingId, setCancelBookingId] = useState<number | null>(null)

  const [busyId, setBusyId] = useState<number | null>(null)
  const [toast, setToast] = useState<string | null>(null)

  function showToast(msg: string) {
    setToast(msg)
    setTimeout(() => setToast(null), 3000)
  }

  function getSeen(): Set<number> {
    try {
      return new Set(JSON.parse(localStorage.getItem(SEEN_KEY) ?? '[]'))
    } catch { return new Set() }
  }

  function markSeen(id: number) {
    const s = getSeen()
    s.add(id)
    localStorage.setItem(SEEN_KEY, JSON.stringify([...s]))
  }

  async function load() {
    if (!profileId) return
    const list = await bookingsApi.listForClient(profileId)
    setBookings(list)

    // Fetch dispute status
    const settled = await Promise.allSettled(
      list.filter(b => b.status === 'CONFIRMED').map(b =>
        disputesApi.getByBookingId(b.id).then(d => ({ bookingId: b.id, dispute: d }))
      )
    )
    const map: Record<number, DisputeResponse> = {}
    settled.forEach(r => { if (r.status === 'fulfilled') map[r.value.bookingId] = r.value.dispute })
    setDisputes(map)

    // Find the first past CONFIRMED booking that hasn't had its popup shown
    const seen = getSeen()
    const needsPrompt = list.find(
      b => b.status === 'CONFIRMED' && isPast(b) && !seen.has(b.id)
    )
    if (needsPrompt) setPromptBooking(needsPrompt)

    setLoading(false)
  }

  useEffect(() => { load() }, [profileId])

  async function handleComplete(bookingId: number) {
    setBusyId(bookingId)
    try {
      await bookingsApi.complete(bookingId)
      markSeen(bookingId)
      setPromptBooking(null)
      await load()
      showToast('Session marked as completed.')
    } catch { showToast('Could not update booking.') }
    finally { setBusyId(null) }
  }

  async function handleCancel(bookingId: number) {
    setBusyId(bookingId)
    try {
      await bookingsApi.cancel(bookingId)
      setCancelBookingId(null)
      await load()
      showToast('Booking cancelled.')
    } catch { showToast('Could not cancel booking.') }
    finally { setBusyId(null) }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    if (promptBooking?.id === id) { markSeen(id); setPromptBooking(null) }
    try {
      await disputesApi.raise({ bookingId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported — admin will review it.')
      await load()
    } catch { showToast('Could not submit issue.') }
  }

  return (
    <div>
      <TopHeader title="My Bookings" showBack={false} />
      <div className="px-5 pb-6">
        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl px-4 py-3 mb-3">
            {toast}
          </div>
        )}

        {loading ? <Spinner /> : bookings.length === 0 ? (
          <EmptyState icon="📅" title="No bookings yet" description="Find a coach to book your first session." />
        ) : (
          <div className="space-y-3">
            {bookings.map(b => {
              const dispute = disputes[b.id]
              const past = isPast(b)
              const future = isFuture(b)
              return (
                <Card key={b.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">
                      {new Date(b.scheduledStart).toLocaleDateString(undefined, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                    </p>
                    <Badge tone={statusTone(b.status)}>{b.status}</Badge>
                  </div>
                  <p className="text-sm text-ink-500">
                    {new Date(b.scheduledStart).toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' })}
                    {' · '}{b.sessionType === 'IN_PERSON' ? 'In Person' : 'Online'}
                  </p>
                  <p className="text-sm font-semibold text-teal-700 mt-1">{formatEGP(b.price)}</p>

                  {/* Admin dispute feedback */}
                  {dispute?.resolvedAt && (
                    <div className={`mt-3 rounded-xl p-3 text-xs ${
                      dispute.refundIssued ? 'bg-teal-50 border border-teal-100' : 'bg-amber-50 border border-amber-100'
                    }`}>
                      <p className={`font-semibold ${dispute.refundIssued ? 'text-teal-700' : 'text-amber-700'}`}>
                        Admin response: {dispute.refundIssued ? 'Refund issued ✓' : 'No refund'}
                      </p>
                      {dispute.resolutionNotes && (
                        <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                      )}
                    </div>
                  )}
                  {dispute && !dispute.resolvedAt && (
                    <p className="text-xs text-amber-600 font-medium mt-2">⏳ Issue under review by admin</p>
                  )}

                  {/* Actions */}
                  <div className="flex gap-2 mt-3 flex-wrap">
                    {/* Cancel — only for future confirmed bookings */}
                    {b.status === 'CONFIRMED' && future && (
                      <button
                        onClick={() => setCancelBookingId(b.id)}
                        className="text-xs text-red-600 font-semibold"
                      >
                        Cancel booking
                      </button>
                    )}
                    {/* Report a problem — confirmed, past, no dispute yet */}
                    {b.status === 'CONFIRMED' && past && !dispute && (
                      <button
                        onClick={() => setDisputeBookingId(b.id)}
                        className="text-xs text-red-600 font-semibold"
                      >
                        Report a problem
                      </button>
                    )}
                  </div>
                </Card>
              )
            })}
          </div>
        )}
      </div>

      {/* Post-session popup — fires once per booking after scheduledEnd passes */}
      {promptBooking && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-6">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">How did your session go?</p>
            <p className="text-sm text-ink-500 text-center mb-5">
              {new Date(promptBooking.scheduledStart).toLocaleDateString(undefined, {
                weekday: 'long', month: 'short', day: 'numeric',
              })}
            </p>
            <div className="space-y-3">
              <Button
                fullWidth
                disabled={busyId === promptBooking.id}
                onClick={() => handleComplete(promptBooking.id)}
              >
                {busyId === promptBooking.id ? 'Saving…' : '✓ Mark as completed'}
              </Button>
              <Button
                fullWidth
                variant="outline"
                onClick={() => {
                  markSeen(promptBooking.id)
                  setPromptBooking(null)
                  setDisputeBookingId(promptBooking.id)
                }}
              >
                Report an issue
              </Button>
              <button
                className="w-full text-xs text-ink-500 py-2"
                onClick={() => { markSeen(promptBooking.id); setPromptBooking(null) }}
              >
                Remind me later
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Report issue modal */}
      <PromptModal
        open={disputeBookingId !== null}
        title="Report a problem"
        label="What went wrong with this session?"
        onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute}
      />

      {/* Cancel confirm modal */}
      {cancelBookingId !== null && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-2">Cancel this booking?</p>
            <p className="text-sm text-ink-500 mb-5">This action cannot be undone.</p>
            <div className="flex gap-3">
              <Button
                fullWidth
                variant="outline"
                onClick={() => setCancelBookingId(null)}
              >
                Keep it
              </Button>
              <Button
                fullWidth
                disabled={busyId === cancelBookingId}
                onClick={() => handleCancel(cancelBookingId)}
                className="bg-red-500 hover:bg-red-400 border-red-500"
              >
                {busyId === cancelBookingId ? 'Cancelling…' : 'Cancel booking'}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
