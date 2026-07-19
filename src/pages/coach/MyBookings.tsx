import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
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

function formatEGP(price: number | string): string {
  return `EGP ${parseFloat(String(price)).toFixed(2)}`
}

function isPast(str: string)   { return new Date(str) < new Date() }
function isFuture(str: string) { return new Date(str) > new Date() }

const DONE_KEY = 'fitlink_coach_session_done'

function getDone(): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(DONE_KEY) ?? '[]')) }
  catch { return new Set() }
}
function markDone(id: number) {
  const s = getDone(); s.add(id)
  localStorage.setItem(DONE_KEY, JSON.stringify([...s]))
}

type StatusTab = 'upcoming' | 'pending' | 'completed'

export function CoachMyBookings() {
  const { profileId, user } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [bookingDisputes, setBookingDisputes] = useState<Record<number, DisputeResponse>>({})
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [toast, setToast] = useState<string | null>(null)
  const [statusTab, setStatusTab] = useState<StatusTab>('upcoming')

  // Modals
  const [promptBooking, setPromptBooking]       = useState<BookingResponse | null>(null)
  const [disputeBookingId, setDisputeBookingId] = useState<number | null>(null)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  async function load() {
    if (!profileId) return
    try {
      const list = await bookingsApi.listForCoach(profileId)
      setBookings(list)

      const settled = await Promise.allSettled(
        list.filter(b => b.status === 'CONFIRMED')
          .map(b => disputesApi.getByBookingId(b.id).then(d => ({ id: b.id, dispute: d })))
      )
      const map: Record<number, DisputeResponse> = {}
      settled.forEach(r => { if (r.status === 'fulfilled') map[r.value.id] = r.value.dispute })
      setBookingDisputes(map)

      const done = getDone()
      const needsPrompt = list.find(
        b => b.status === 'CONFIRMED' && isPast(b.scheduledEnd) && !done.has(b.id)
      )
      if (needsPrompt) setPromptBooking(needsPrompt)
    } finally { setLoading(false) }
  }

  useEffect(() => { load() }, [profileId])

  const filtered = bookings.filter(b => {
    const dispute = bookingDisputes[b.id]
    const awaitingReview = !!dispute && dispute.status === 'OPEN'
    const disputeResolved = !!dispute && !!dispute.resolvedAt
    if (statusTab === 'upcoming') {
      return b.status === 'CONFIRMED' && isFuture(b.scheduledStart)
    } else if (statusTab === 'pending') {
      // Ongoing (started but not ended), past-but-unfinalized, or awaiting admin review
      return awaitingReview || (b.status === 'CONFIRMED' && isPast(b.scheduledStart) && !disputeResolved)
    } else {
      // A resolved dispute (refund or not) always counts as completed
      return !awaitingReview && (
        b.status === 'COMPLETED' ||
        b.status === 'CANCELLED' ||
        disputeResolved ||
        (b.status === 'CONFIRMED' && isPast(b.scheduledEnd) && getDone().has(b.id))
      )
    }
  })

  async function handleComplete(bookingId: number) {
    setBusyId(`complete-${bookingId}`)
    try {
      await bookingsApi.complete(bookingId)
      markDone(bookingId); setPromptBooking(null)
      showToast('Session marked as completed ✓')
      await load()
    } catch (e: any) { showToast(e?.message || 'Could not mark as completed.') }
    finally { setBusyId(null) }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    markDone(id)
    if (promptBooking?.id === id) setPromptBooking(null)
    try {
      await disputesApi.raise({ bookingId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported.'); await load()
    } catch { showToast('Could not submit issue.') }
  }

  return (
    <div>
      <TopHeader title="My Bookings" showBack={false} />
      <div className="px-5 pb-6">

        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl
                          px-4 py-3 mb-3">{toast}</div>
        )}

        {/* Status toggle: Upcoming | Pending | Completed */}
        <div className="flex gap-2 mb-4">
          {(['upcoming', 'pending', 'completed'] as StatusTab[]).map(s => (
            <button key={s} onClick={() => setStatusTab(s)}
              className={`flex-1 h-9 rounded-pill text-xs font-medium border transition-colors ${
                statusTab === s
                  ? 'bg-teal-600 text-white border-teal-600'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {s === 'upcoming' ? 'Upcoming' : s === 'pending' ? 'Pending' : 'Completed'}
            </button>
          ))}
        </div>

        {loading ? (
          <Spinner />
        ) : filtered.length === 0 ? (
          <EmptyState
            icon="📅"
            title={statusTab === 'upcoming' ? 'No upcoming sessions' : statusTab === 'pending' ? 'No pending sessions' : 'No completed sessions'}
          />
        ) : (
          <div className="space-y-3">
            {filtered.map((b) => {
              const dispute = bookingDisputes[b.id]
              const past      = isPast(b.scheduledEnd)
              const done      = getDone()
              const finalized = b.status !== 'CONFIRMED' || done.has(b.id)
              return (
                <Card key={b.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">
                      {new Date(b.scheduledStart).toLocaleDateString(undefined, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                    </p>
                    {dispute && dispute.status === 'OPEN'
                      ? <Badge tone="amber">Awaiting Admin Review</Badge>
                      : <Badge tone={statusTone(b.status)}>{b.status}</Badge>
                    }
                  </div>
                  <p className="text-sm text-ink-500">
                    {new Date(b.scheduledStart).toLocaleTimeString(undefined, {
                      hour: '2-digit', minute: '2-digit',
                    })}
                    {' · '}
                    {b.sessionType === 'IN_PERSON' ? 'In Person' : 'Online'}
                    {' · '}
                    {formatEGP(b.price)}
                  </p>
                  <p className="text-sm text-ink-700 mt-1">
                    {b.clientFullName}
                    {b.status !== 'COMPLETED' && b.status !== 'CANCELLED' && !dispute && (
                      <>
                        {' · '}
                        <Link to={`/coach/clients/${b.clientProfileId}/profile`} className="text-teal-700 font-semibold">
                          View profile →
                        </Link>
                      </>
                    )}
                  </p>

                  {dispute?.resolvedAt && (
                    <div className={`mt-2 rounded-xl p-3 text-xs ${
                      dispute.refundIssued
                        ? 'bg-teal-50 border border-teal-100'
                        : 'bg-amber-50 border border-amber-100'
                    }`}>
                      <p className={`font-semibold ${
                        dispute.refundIssued ? 'text-teal-700' : 'text-amber-700'
                      }`}>
                        Admin: {dispute.refundIssued ? 'Refund issued ✓' : 'No refund'}
                      </p>
                      {dispute.resolutionNotes && (
                        <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                      )}
                    </div>
                  )}
                  {dispute && !dispute.resolvedAt && (
                    <p className="text-xs text-amber-600 font-medium mt-2">⏳ Under review</p>
                  )}

                  {b.status === 'CONFIRMED' && isFuture(b.scheduledEnd) && (
                    <Link
                      to={`/coach/clients/${b.clientProfileId}/plan`}
                      className="text-xs text-teal-700 font-semibold mt-2 inline-block"
                    >
                      Manage workout plan →
                    </Link>
                  )}

                  {!finalized && past && !dispute && (
                    <div className="flex gap-3 mt-2">
                      <button onClick={() => handleComplete(b.id)}
                        disabled={busyId === `complete-${b.id}`}
                        className="text-xs text-teal-700 font-semibold">
                        {busyId === `complete-${b.id}` ? 'Saving…' : 'Mark as completed'}
                      </button>
                      <button onClick={() => setDisputeBookingId(b.id)}
                        className="text-xs text-red-600 font-semibold">
                        Report a problem
                      </button>
                    </div>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>

      {/* Post-session popup */}
      {promptBooking && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-24">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">How did your session go?</p>
            <p className="text-sm text-ink-500 text-center mb-5">
              {new Date(promptBooking.scheduledStart).toLocaleDateString(undefined, {
                weekday: 'long', month: 'short', day: 'numeric',
              })}
            </p>
            <div className="space-y-3">
              <Button fullWidth disabled={busyId === `complete-${promptBooking.id}`}
                onClick={() => handleComplete(promptBooking.id)}>
                {busyId === `complete-${promptBooking.id}` ? 'Saving…' : '✓ Mark as completed'}
              </Button>
              <Button fullWidth variant="outline" onClick={() => {
                markDone(promptBooking.id)
                setPromptBooking(null); setDisputeBookingId(promptBooking.id)
              }}>
                Report an issue
              </Button>
              <button className="w-full text-xs text-ink-500 py-2"
                onClick={() => setPromptBooking(null)}>
                Remind me later
              </button>
            </div>
          </div>
        </div>
      )}

      <PromptModal open={disputeBookingId !== null} title="Report a problem"
        label="What went wrong?" onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute} />
    </div>
  )
}
