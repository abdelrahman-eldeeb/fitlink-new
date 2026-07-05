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
import { schedulesApi } from '../../api/schedules'
import type { ClientClassRegistration } from '../../api/schedules'
import { disputesApi } from '../../api/admin'
import type { BookingResponse, DisputeResponse } from '../../types'

// ── Helpers ───────────────────────────────────────────────────────────────────

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

function isPast(dateTimeStr: string) {
  return new Date(dateTimeStr) < new Date()
}

function isFuture(dateTimeStr: string) {
  return new Date(dateTimeStr) > new Date()
}

// Class registrations: combine date + time into a comparable datetime string
function classEnd(r: ClientClassRegistration) {
  return `${r.classDate}T${r.endTime}`
}

function classStart(r: ClientClassRegistration) {
  return `${r.classDate}T${r.startTime}`
}

// Popup: re-shown every open until completed or reported (remind-me-later = no storage write)
const DONE_KEY = 'fitlink_session_done'

function getDone(): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(DONE_KEY) ?? '[]')) }
  catch { return new Set() }
}

function markDone(id: number) {
  const s = getDone(); s.add(id)
  localStorage.setItem(DONE_KEY, JSON.stringify([...s]))
}

// ── Component ─────────────────────────────────────────────────────────────────

export function ClientMyBookings() {
  const { profileId, user } = useAuth()
  const [bookings, setBookings]   = useState<BookingResponse[]>([])
  const [classRegs, setClassRegs] = useState<ClientClassRegistration[]>([])
  const [disputes, setDisputes]   = useState<Record<number, DisputeResponse>>({})
  const [loading, setLoading]     = useState(true)
  const [busyId, setBusyId]       = useState<string | null>(null)
  const [toast, setToast]         = useState<string | null>(null)

  // Modals
  const [promptBooking, setPromptBooking]         = useState<BookingResponse | null>(null)
  const [disputeBookingId, setDisputeBookingId]   = useState<number | null>(null)
  const [cancelBookingId, setCancelBookingId]     = useState<number | null>(null)
  const [cancelClassReg, setCancelClassReg]       = useState<ClientClassRegistration | null>(null)

  function showToast(msg: string) {
    setToast(msg)
    setTimeout(() => setToast(null), 3000)
  }

  async function load() {
    if (!profileId) return
    try {
      const [list, regs] = await Promise.all([
        bookingsApi.listForClient(profileId),
        schedulesApi.getClientRegistrations(profileId).catch(() => [] as ClientClassRegistration[]),
      ])
      setBookings(list)
      setClassRegs(regs)

      const settled = await Promise.allSettled(
        list
          .filter(b => b.status === 'CONFIRMED')
          .map(b => disputesApi.getByBookingId(b.id).then(d => ({ bookingId: b.id, dispute: d })))
      )
      const map: Record<number, DisputeResponse> = {}
      settled.forEach(r => { if (r.status === 'fulfilled') map[r.value.bookingId] = r.value.dispute })
      setDisputes(map)

      const done = getDone()
      const needsPrompt = list.find(
        b => b.status === 'CONFIRMED' && isPast(b.scheduledEnd) && !done.has(b.id)
      )
      if (needsPrompt) setPromptBooking(needsPrompt)
    } finally {
      setLoading(false)
    }
  }

  useEffect(() => { load() }, [profileId])

  // ── Booking actions ────────────────────────────────────────────────────────

  async function handleComplete(bookingId: number) {
    setBusyId(`complete-${bookingId}`)
    try {
      await bookingsApi.complete(bookingId)
      markDone(bookingId)
      setPromptBooking(null)
      showToast('Session marked as completed ✓')
      await load()
    } catch (err: any) {
      showToast(err?.message || 'Could not mark as completed.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleCancelBooking(bookingId: number) {
    setBusyId(`cancel-booking-${bookingId}`)
    try {
      await bookingsApi.cancel(bookingId)
      setCancelBookingId(null)
      showToast('Booking cancelled.')
      await load()
    } catch (err: any) {
      showToast(err?.message || 'Could not cancel booking.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleCancelClassReg() {
    if (!cancelClassReg || !profileId) return
    setBusyId(`cancel-class-${cancelClassReg.id}`)
    try {
      await schedulesApi.cancelRegistration(cancelClassReg.classScheduleId, profileId)
      setCancelClassReg(null)
      showToast('Class registration cancelled.')
      await load()
    } catch (err: any) {
      showToast(err?.message || 'Could not cancel registration.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    if (promptBooking?.id === id) { markDone(id); setPromptBooking(null) }
    try {
      await disputesApi.raise({ bookingId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported — admin will review it.')
      await load()
    } catch { showToast('Could not submit issue.') }
  }

  // ── Render ─────────────────────────────────────────────────────────────────

  const hasItems = bookings.length > 0 || classRegs.length > 0

  return (
    <div>
      <TopHeader title="My Bookings" showBack={false} />
      <div className="px-5 pb-6">

        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl
                          px-4 py-3 mb-3">
            {toast}
          </div>
        )}

        {loading ? <Spinner /> : !hasItems ? (
          <EmptyState
            icon="📅"
            title="No bookings yet"
            description="Find a coach or gym class to get started."
          />
        ) : (
          <div className="space-y-3 mt-2">

            {/* ── 1-on-1 Session Bookings ── */}
            {bookings.length > 0 && (
              <>
                <p className="text-xs font-semibold text-ink-400 uppercase tracking-wider">
                  Sessions
                </p>
                {bookings.map(b => {
                  const dispute   = disputes[b.id]
                  const past      = isPast(b.scheduledEnd)
                  const future    = isFuture(b.scheduledStart)
                  const finalized = b.status !== 'CONFIRMED' || getDone().has(b.id)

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
                        {new Date(b.scheduledStart).toLocaleTimeString(undefined, {
                          hour: '2-digit', minute: '2-digit',
                        })}
                        {' – '}
                        {new Date(b.scheduledEnd).toLocaleTimeString(undefined, {
                          hour: '2-digit', minute: '2-digit',
                        })}
                        {' · '}{b.sessionType === 'IN_PERSON' ? 'In Person' : 'Online'}
                      </p>
                      <p className="text-sm font-semibold text-teal-700 mt-1">
                        {formatEGP(b.price)}
                      </p>

                      {/* Admin dispute feedback */}
                      {dispute?.resolvedAt && (
                        <div className={`mt-2 rounded-xl p-3 text-xs ${
                          dispute.refundIssued
                            ? 'bg-teal-50 border border-teal-100'
                            : 'bg-amber-50 border border-amber-100'
                        }`}>
                          <p className={`font-semibold ${
                            dispute.refundIssued ? 'text-teal-700' : 'text-amber-700'
                          }`}>
                            Admin: {dispute.refundIssued ? 'Refund issued ✓' : 'No refund issued'}
                          </p>
                          {dispute.resolutionNotes && (
                            <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                          )}
                        </div>
                      )}
                      {dispute && !dispute.resolvedAt && (
                        <p className="text-xs text-amber-600 font-medium mt-2">
                          ⏳ Issue under review
                        </p>
                      )}

                      {!finalized && (
                        <div className="flex gap-3 mt-2">
                          {future && (
                            <button
                              onClick={() => setCancelBookingId(b.id)}
                              className="text-xs text-red-600 font-semibold"
                            >
                              Cancel booking
                            </button>
                          )}
                          {past && !dispute && (
                            <button
                              onClick={() => setDisputeBookingId(b.id)}
                              className="text-xs text-red-600 font-semibold"
                            >
                              Report a problem
                            </button>
                          )}
                        </div>
                      )}
                    </Card>
                  )
                })}
              </>
            )}

            {/* ── Gym Class Registrations — same card structure as bookings ── */}
            {classRegs.length > 0 && (
              <>
                <p className="text-xs font-semibold text-ink-400 uppercase tracking-wider pt-1">
                  Gym Classes
                </p>
                {classRegs.map(r => {
                  const future = isFuture(classStart(r))
                  // Map registration status to badge tones matching booking status
                  const tone = r.status === 'REGISTERED' ? 'teal'
                             : r.status === 'CANCELLED'  ? 'red'
                             : 'amber'

                  return (
                    <Card key={r.id}>
                      {/* Row 1: date + status — identical layout to booking card */}
                      <div className="flex justify-between items-start mb-1">
                        <p className="font-semibold text-ink-900">
                          {new Date(r.classDate).toLocaleDateString(undefined, {
                            weekday: 'short', month: 'short', day: 'numeric',
                          })}
                        </p>
                        <Badge tone={tone}>{r.status}</Badge>
                      </div>

                      {/* Row 2: time range + session kind — mirrors "HH:mm – HH:mm · In Person" */}
                      <p className="text-sm text-ink-500">
                        {r.startTime} – {r.endTime}
                        {' · '}Gym Class
                      </p>

                      {/* Row 3: gym name in place of price */}
                      <p className="text-sm font-semibold text-teal-700 mt-1">{r.gymName}</p>

                      {/* Row 4: class name as secondary label */}
                      <p className="text-xs text-ink-400 mt-0.5">{r.className}</p>

                      {/* Cancel — only if upcoming and still registered */}
                      {r.status === 'REGISTERED' && future && (
                        <button
                          onClick={() => setCancelClassReg(r)}
                          className="text-xs text-red-600 font-semibold mt-2 block"
                        >
                          Cancel registration
                        </button>
                      )}
                    </Card>
                  )
                })}
              </>
            )}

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
              {' at '}
              {new Date(promptBooking.scheduledStart).toLocaleTimeString(undefined, {
                hour: '2-digit', minute: '2-digit',
              })}
            </p>
            <div className="space-y-3">
              <Button
                fullWidth
                disabled={busyId === `complete-${promptBooking.id}`}
                onClick={() => handleComplete(promptBooking.id)}
              >
                {busyId === `complete-${promptBooking.id}` ? 'Saving…' : '✓ Mark as completed'}
              </Button>
              <Button
                fullWidth
                variant="outline"
                onClick={() => {
                  setPromptBooking(null)
                  setDisputeBookingId(promptBooking.id)
                }}
              >
                Report an issue
              </Button>
              <button
                className="w-full text-xs text-ink-500 py-2"
                onClick={() => setPromptBooking(null)}
              >
                Remind me later
              </button>
            </div>
          </div>
        </div>
      )}

      {/* Report issue */}
      <PromptModal
        open={disputeBookingId !== null}
        title="Report a problem"
        label="What went wrong with this session?"
        onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute}
      />

      {/* Cancel booking confirm */}
      {cancelBookingId !== null && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-2">Cancel this booking?</p>
            <p className="text-sm text-ink-500 mb-5">This cannot be undone.</p>
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => setCancelBookingId(null)}>
                Keep it
              </Button>
              <Button
                fullWidth
                disabled={busyId === `cancel-booking-${cancelBookingId}`}
                onClick={() => handleCancelBooking(cancelBookingId!)}
                className="!bg-red-500 !border-red-500 hover:!bg-red-400"
              >
                {busyId === `cancel-booking-${cancelBookingId}` ? 'Cancelling…' : 'Yes, cancel'}
              </Button>
            </div>
          </div>
        </div>
      )}

      {/* Cancel class registration confirm */}
      {cancelClassReg !== null && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-2">Cancel class registration?</p>
            <p className="text-sm text-ink-500 mb-1">{cancelClassReg.className}</p>
            <p className="text-sm text-ink-500 mb-5">
              {new Date(cancelClassReg.classDate).toLocaleDateString(undefined, {
                weekday: 'short', month: 'short', day: 'numeric',
              })}
              {' · '}{cancelClassReg.startTime} – {cancelClassReg.endTime}
            </p>
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => setCancelClassReg(null)}>
                Keep it
              </Button>
              <Button
                fullWidth
                disabled={busyId === `cancel-class-${cancelClassReg.id}`}
                onClick={handleCancelClassReg}
                className="!bg-red-500 !border-red-500 hover:!bg-red-400"
              >
                {busyId === `cancel-class-${cancelClassReg.id}` ? 'Cancelling…' : 'Yes, cancel'}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
