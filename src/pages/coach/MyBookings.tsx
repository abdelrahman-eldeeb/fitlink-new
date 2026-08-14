import { useEffect, useState } from 'react'
import { Calendar, Check, Clock } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { RescheduleWidget } from '../../components/RescheduleWidget'
import { useToast } from '../../components/Toast'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { disputesApi } from '../../api/admin'
import { CoachMyClasses } from './MyClasses'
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
type TypeTab   = 'sessions' | 'classes'

export function CoachMyBookings() {
  const { profileId, user } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [bookingDisputes, setBookingDisputes] = useState<Record<number, DisputeResponse>>({})
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [statusTab, setStatusTab] = useState<StatusTab>('upcoming')
  const [searchParams, setSearchParams] = useSearchParams()
  /* Home's "N classes today" row links here with ?tab=classes, so landing on
     the Sessions tab would drop the coach one tap short of what they clicked. */
  const [typeTab, setTypeTab]     = useState<TypeTab>(
    searchParams.get('tab') === 'classes' ? 'classes' : 'sessions')
  /* Only a gym-affiliated coach is ever assigned classes, so the toggle is
     hidden for independents rather than offering a permanently empty tab. */
  const [isAffiliated, setIsAffiliated] = useState(false)
  const { showToast } = useToast()

  // Modals
  const [disputeBookingId, setDisputeBookingId] = useState<number | null>(null)
  const [cancelBookingId, setCancelBookingId] = useState<number | null>(null)
  const [cancelling, setCancelling] = useState(false)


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
    } finally { setLoading(false) }
  }

  useEffect(() => { load() }, [profileId])

  useEffect(() => {
    if (!profileId) return
    coachesApi.getById(profileId)
      .then(c => setIsAffiliated(!c.isIndependent))
      .catch(() => setIsAffiliated(false))
  }, [profileId])

  /* Arriving from a slot on the Availability page (?slotId=) narrows the list
     to that slot's bookings, so "who is in this slot" is one tap away. */
  const slotFilter = searchParams.get('slotId')
  const slotFilterId = slotFilter ? Number(slotFilter) : null

  const filtered = bookings.filter(b => {
    if (slotFilterId != null && b.availabilitySlotId !== slotFilterId) return false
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
      markDone(bookingId)
      showToast('Session marked as completed')
      await load()
    } catch (e: any) { showToast(e?.message || 'Could not mark as completed.', 'error') }
    finally { setBusyId(null) }
  }

  async function handleCoachCancel() {
    if (!profileId || cancelBookingId === null) return
    setCancelling(true)
    try {
      await bookingsApi.coachCancel(cancelBookingId, profileId)
      setCancelBookingId(null)
      showToast('Session cancelled — client refunded in full')
      await load()
    } catch (e: any) {
      showToast(e?.message || 'Could not cancel this session.', 'error')
    } finally {
      setCancelling(false)
    }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    markDone(id)
    try {
      await disputesApi.raise({ bookingId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported'); await load()
    } catch { showToast('Could not submit issue.', 'error') }
  }

  return (
    <div>
      <TopHeader title="My Bookings" showBack={false} />
      {/* Make the narrowed view obvious and easy to leave — otherwise an empty
          tab looks like the coach has no bookings at all. */}
      {slotFilterId != null && (
        <div className="mx-5 mt-3 flex items-center justify-between gap-3 rounded-card
                        bg-surface-tint-1 border border-border-brand-subtle px-3 py-2">
          <p className="text-xs text-brand-strong">Showing one slot's bookings.</p>
          <button
            onClick={() => setSearchParams({})}
            className="text-xs font-semibold text-brand flex-shrink-0">
            Show all
          </button>
        </div>
      )}
      <div className="px-5 pb-6 pt-4">

        {/* Cash still owed on sessions this coach ran. It belongs here as well
            as on Earnings: Bookings is where a coach looks after a session,
            which is exactly when the money question comes up. Inside the page
            container so it picks up the same gutters and sits clear of the
            status tabs rather than flush against them. */}
        {profileId && (
          <div className="mb-4">
            <PendingCashPayments
              title="Pending cash payments"
              load={() => cashPaymentsApi.pendingSessionsForCoach(profileId)}
            />
          </div>
        )}

        {/* Type toggle: Sessions | Classes — the same split the client's
            bookings page uses. Only affiliated coaches get assigned classes, so
            an independent coach never sees the toggle at all rather than
            being offered a tab that is always empty. */}
        {isAffiliated && (
          <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-3">
            {(['sessions', 'classes'] as TypeTab[]).map(t => (
              <button key={t} onClick={() => setTypeTab(t)}
                className={`flex-1 py-1.5 text-sm font-semibold rounded-full transition-colors ${
                  typeTab === t ? 'bg-surface text-ink-900 shadow-sm' : 'text-ink-500'
                }`}>
                {t === 'sessions' ? 'Sessions' : 'Classes'}
              </button>
            ))}
          </div>
        )}

        {/* Classes bring their own upcoming/completed tabs and accept/decline
            actions, so the session status toggle below steps aside for them. */}
        {typeTab === 'classes' ? <CoachMyClasses embedded /> : (
        <>
        {/* Status toggle: Upcoming | Pending | Completed */}
        <div className="flex gap-2 mb-4">
          {(['upcoming', 'pending', 'completed'] as StatusTab[]).map(s => (
            <button key={s} onClick={() => setStatusTab(s)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                statusTab === s
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {s === 'upcoming' ? 'Upcoming' : s === 'pending' ? 'Pending' : 'Completed'}
            </button>
          ))}
        </div>

        {loading ? (
          <SkeletonList rows={3} />
        ) : filtered.length === 0 ? (
          <EmptyState
            icon={<Calendar className="w-6 h-6 text-brand" />}
            title={statusTab === 'upcoming' ? 'No upcoming sessions' : statusTab === 'pending' ? 'No pending sessions' : 'No completed sessions'}
            description={statusTab === 'upcoming' ? 'Open some slots and clients can book you.' : undefined}
            action={statusTab === 'upcoming' ? { label: 'Set availability', to: '/coach/availability' } : undefined}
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
                    {/* deliveryMode is the slot's own flag; sessionType alone
                        labelled every in-person type but the legacy IN_PERSON
                        as Online. Same rule as the client's list, so the two
                        sides of a session never disagree about its format. */}
                    {(b.deliveryMode
                      ? b.deliveryMode === 'ONLINE'
                      : b.sessionType.includes('ONLINE')) ? 'Online' : 'In Person'}
                    {' · '}
                    {formatEGP(b.price)}
                  </p>
                  <p className="text-sm text-ink-700 mt-1">
                    {b.clientFullName}
                    {b.status !== 'COMPLETED' && b.status !== 'CANCELLED' && !dispute && (
                      <>
                        {' · '}
                        <Link to={`/coach/clients/${b.clientProfileId}/profile`} className="text-brand font-semibold">
                          View profile →
                        </Link>
                      </>
                    )}
                  </p>

                  {dispute?.resolvedAt && (
                    <div className={`mt-2 rounded-xl p-3 text-xs ${
                      dispute.refundIssued
                        ? 'bg-surface-tint-1 border border-border-brand-subtle'
                        : 'bg-amber-50 border border-amber-100'
                    }`}>
                      <p className={`font-semibold inline-flex items-center gap-1 ${
                        dispute.refundIssued ? 'text-brand' : 'text-amber-700'
                      }`}>
                        Admin: {dispute.refundIssued ? <><Check className="w-3.5 h-3.5" /> Refund issued</> : 'No refund'}
                      </p>
                      {dispute.resolutionNotes && (
                        <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                      )}
                    </div>
                  )}
                  {dispute && !dispute.resolvedAt && (
                    <p className="text-xs text-amber-600 font-medium mt-2 inline-flex items-center gap-1">
                      <Clock className="w-3.5 h-3.5" /> Under review
                    </p>
                  )}

                  {b.status === 'CONFIRMED' && isFuture(b.scheduledEnd) && (
                    <div className="flex items-center justify-between mt-2">
                      <Link
                        to={`/coach/bookings/${b.id}/plan`}
                        className="text-xs text-brand font-semibold"
                      >
                        Manage workout plan →
                      </Link>
                      {isFuture(b.scheduledStart) && (
                        <button onClick={() => setCancelBookingId(b.id)}
                          className="text-xs text-red-600 font-semibold">
                          Cancel session
                        </button>
                      )}
                    </div>
                  )}
                  {b.status === 'CONFIRMED' && isFuture(b.scheduledStart) && profileId && (
                    <RescheduleWidget booking={b} myRole="COACH" myProfileId={profileId} onChanged={load} />
                  )}
                  {b.status === 'COMPLETED' && (
                    <Link
                      to={`/coach/bookings/${b.id}/plan`}
                      className="text-xs text-brand font-semibold mt-2 inline-block"
                    >
                      View workout plan →
                    </Link>
                  )}

                  {!finalized && past && !dispute && (
                    <div className="flex gap-3 mt-2">
                      <button onClick={() => handleComplete(b.id)}
                        disabled={busyId === `complete-${b.id}`}
                        className="text-xs text-brand font-semibold">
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
        </>
        )}
      </div>

      <PromptModal open={disputeBookingId !== null} title="Report a problem"
        label="What went wrong?" onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute} />

      {cancelBookingId !== null && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">Cancel this session?</p>
            <p className="text-sm text-ink-500 mb-4">
              Your client will be refunded in full. You'll be charged a EGP 100 cancellation fee,
              and this counts as a strike — 3 strikes flags your account for admin review.
            </p>
            <div className="flex gap-3">
              <button
                className="flex-1 h-11 rounded-pill border border-ink-200 text-ink-700 text-sm font-semibold"
                onClick={() => setCancelBookingId(null)}>
                Keep session
              </button>
              <button
                className="flex-1 h-11 rounded-pill bg-danger-fill text-white text-sm font-semibold disabled:opacity-60"
                disabled={cancelling} onClick={handleCoachCancel}>
                {cancelling ? 'Cancelling…' : 'Cancel session'}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
