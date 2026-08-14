import { useEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { CalendarClock, ChevronLeft, Check, Minus, Plus } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { WorkingHoursEditor } from '../../components/WorkingHoursEditor'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, AvailabilitySlotResponse } from '../../types'

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']

/** Kept in step with AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS — the
 *  same window the coach's own Availability page enforces. */
const SLOT_CANCEL_NOTICE_HOURS = 6

/** `embedded` drops the page header when this renders inside the Coaches tabs.
 *  `initialCoach` is how the roster tab hands a coach straight over. */
export function GymSessions({
  embedded = false, initialCoach = null,
}: { embedded?: boolean; initialCoach?: CoachProfileResponse | null } = {}) {
  const { profileId } = useAuth()
  const location = useLocation()
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  // Arriving from the coach list's "Manage sessions" button skips straight to
  // that coach's panel instead of the picker below.
  const [selectedCoach, setSelectedCoach] = useState<CoachProfileResponse | null>(
    initialCoach ?? (location.state as { coach?: CoachProfileResponse } | null)?.coach ?? null
  )

  // A later hand-over (the roster tab is still mounted behind this one) has to
  // move the panel too, not just the first one at mount time.
  useEffect(() => {
    if (initialCoach) setSelectedCoach(initialCoach)
  }, [initialCoach])

  useEffect(() => {
    if (profileId) gymsApi.listAffiliatedCoaches(profileId).then(setCoaches)
  }, [profileId])

  if (selectedCoach) {
    return (
      <CoachSessionsPanel
        coach={selectedCoach}
        embedded={embedded}
        onBack={() => setSelectedCoach(null)}
      />
    )
  }

  return (
    <div>
      {!embedded && (
        <TopHeader title="Sessions" subtitle="Manage session slots for your affiliated coaches" showBack={false} />
      )}
      <div className="px-5 space-y-4 pb-6 pt-4">
        {coaches.length === 0 ? (
          <EmptyState icon={<CalendarClock className="w-6 h-6 text-brand" />} title="No affiliated coaches yet"
            description="Affiliate a coach and their sessions show up here."
            action={{ label: 'Browse coaches', to: '/gym/browse-coaches' }} />
        ) : (
          <div className="space-y-2">
            {coaches.map(c => (
              <button key={c.id} onClick={() => setSelectedCoach(c)} className="w-full text-left">
                <Card className="flex items-center justify-between hover:shadow-card-md transition-shadow">
                  <div>
                    <p className="font-semibold text-ink-900">{c.fullName}</p>
                    {c.city && <p className="text-xs text-ink-500">{c.city}</p>}
                  </div>
                  <ChevronLeft className="w-4 h-4 text-ink-400 rotate-180" />
                </Card>
              </button>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}

function CoachSessionsPanel({
  coach, embedded, onBack,
}: { coach: CoachProfileResponse; embedded: boolean; onBack: () => void }) {
  const [slots, setSlots] = useState<AvailabilitySlotResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [busySlotId, setBusySlotId] = useState<number | null>(null)
  // '' = every weekday. Sorting slots by day is really "show me one day",
  // since the list is already chronological within a day.
  const [dayFilter, setDayFilter] = useState('')
  // Controlled so the empty state below can open the editor that fills it.
  const [hoursOpen, setHoursOpen] = useState(false)
  const { showToast } = useToast()

  function loadSlots() {
    // The "all" window, not listOpenSlots — a full slot has to stay visible
    // for the gym to see it is full and who it is holding.
    bookingsApi.listUpcomingSlots(coach.id).then(setSlots).catch(() => {})
  }

  function load() {
    loadSlots()
  }
  useEffect(load, [coach.id])

  /** Mirrors the server rule so the control isn't offered when it would fail. */
  function withinNotice(s: AvailabilitySlotResponse) {
    const start = new Date(`${s.slotDate}T${s.startTime}`)
    return Date.now() < start.getTime() - SLOT_CANCEL_NOTICE_HOURS * 3600_000
  }

  async function handleCapacity(slot: AvailabilitySlotResponse, next: number) {
    if (next < Math.max(1, slot.bookedCount)) return
    setBusySlotId(slot.id); setError(null)
    try {
      const updated = await bookingsApi.updateSlot(coach.id, slot.id, { maxClients: next })
      setSlots(prev => prev.map(s => (s.id === slot.id ? updated : s)))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not change this slot.')
    } finally {
      setBusySlotId(null)
    }
  }

  async function handleDelete(slot: AvailabilitySlotResponse) {
    setBusySlotId(slot.id); setError(null)
    try {
      await bookingsApi.cancelSlot(coach.id, slot.id)
      setSlots(prev => prev.filter(s => s.id !== slot.id))
      showToast('Slot removed')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not remove that slot.')
    } finally {
      setBusySlotId(null)
    }
  }

  // Group into dates so the list reads as a schedule rather than a flat run of
  // times, honouring the weekday filter above it.
  // getDay() is Sunday-first; DAYS is Monday-first.
  const weekdayOf = (date: string) => DAYS[(new Date(`${date}T00:00`).getDay() + 6) % 7]
  const visible = slots.filter(s => !dayFilter || weekdayOf(String(s.slotDate)) === dayFilter)
  const byDate = visible.reduce<Record<string, AvailabilitySlotResponse[]>>((acc, s) => {
    (acc[String(s.slotDate)] ??= []).push(s)
    return acc
  }, {})
  const dates = Object.keys(byDate).sort()

  return (
    <div>
      {!embedded && <TopHeader title={coach.fullName} subtitle="Session slots" showBack={false} />}
      <div className="px-5 space-y-4 pb-6 pt-4">
        <button onClick={onBack} className="flex items-center gap-1 text-sm font-semibold text-brand">
          <ChevronLeft className="w-4 h-4" /> All coaches
        </button>

        {embedded && <p className="font-bold text-ink-900">{coach.fullName}</p>}

        {error && <ErrorBanner message={error} />}

        {/* Cash owed on this coach's sessions, scoped to the coach whose panel
            the gym is looking at. Revenue shows the same queue across every
            affiliated coach; this is the one-coach view, next to their slots. */}
        <PendingCashPayments
          title="Pending cash payments"
          load={() => cashPaymentsApi.pendingSessionsForCoach(coach.id)}
        />

        <CollapsibleSection title="Weekly opening hours"
          open={hoursOpen} onOpenChange={setHoursOpen}>
          <WorkingHoursEditor
            coachProfileId={coach.id}
            onSaved={load}
          />
        </CollapsibleSection>

        <div>
          <div className="flex items-center justify-between mb-2">
            <p className="font-semibold text-ink-900">Upcoming slots</p>
            <select value={dayFilter} onChange={e => setDayFilter(e.target.value)}
              className="h-9 px-2 rounded-pill border border-ink-200 text-xs bg-surface outline-none focus:border-border-brand">
              <option value="">Every day</option>
              {DAYS.map(d => (
                <option key={d} value={d}>{d.charAt(0) + d.slice(1).toLowerCase()}</option>
              ))}
            </select>
          </div>

          {dates.length === 0 ? (
            <EmptyState icon={<CalendarClock className="w-6 h-6 text-brand" />}
              title={dayFilter ? `No slots on a ${dayFilter.toLowerCase()}` : 'No slots yet'}
              description={dayFilter
                ? 'This coach has slots on other days.'
                : 'Set opening hours above to generate them.'}
              /* Filtered to nothing is a dead end with the filter still on —
                 the way out is dropping it, not hunting for the select. */
              action={dayFilter
                ? { label: 'Show every day', onClick: () => setDayFilter('') }
                : { label: 'Set opening hours', onClick: () => setHoursOpen(true) }} />
          ) : (
            <div className="space-y-4">
              {dates.map(date => (
                <div key={date}>
                  <p className="text-xs font-semibold text-ink-500 mb-1.5">
                    {new Date(`${date}T00:00`).toLocaleDateString(undefined, {
                      weekday: 'long', month: 'short', day: 'numeric',
                    })}
                  </p>
                  <div className="space-y-2">
                    {byDate[date]
                      .slice()
                      .sort((a, b) => a.startTime.localeCompare(b.startTime))
                      .map(s => (
                        <SlotRow key={s.id} slot={s}
                          busy={busySlotId === s.id}
                          editable={withinNotice(s)}
                          onCapacity={next => handleCapacity(s, next)}
                          onDelete={() => handleDelete(s)} />
                      ))}
                  </div>
                </div>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}

function SlotRow({
  slot, busy, editable, onCapacity, onDelete,
}: {
  slot: AvailabilitySlotResponse
  busy: boolean
  editable: boolean
  onCapacity: (next: number) => void
  onDelete: () => void
}) {
  const full = slot.bookedCount >= slot.maxClients
  return (
    <Card className="py-3">
      <div className="flex justify-between items-center">
        <p className="text-sm font-medium text-ink-900">
          {slot.startTime.slice(0, 5)} – {slot.endTime.slice(0, 5)}
        </p>
        <span className={`text-xs font-medium px-2 py-1 rounded-full ${
          full ? 'text-ink-500 bg-ink-100' : 'text-brand bg-surface-tint-1'
        }`}>
          {slot.bookedCount}/{slot.maxClients} booked
        </span>
      </div>

      <div className="flex items-center justify-between mt-2">
        <div className="flex items-center gap-2">
          <span className="text-xs text-ink-500">Seats</span>
          <button
            disabled={busy || slot.maxClients <= Math.max(1, slot.bookedCount)}
            onClick={() => onCapacity(slot.maxClients - 1)}
            className="w-7 h-7 rounded-full border border-ink-200 flex items-center justify-center
                       text-ink-600 disabled:opacity-30">
            <Minus className="w-3.5 h-3.5" />
          </button>
          <span className="text-sm font-semibold text-ink-900 w-4 text-center">{slot.maxClients}</span>
          <button
            disabled={busy}
            onClick={() => onCapacity(slot.maxClients + 1)}
            className="w-7 h-7 rounded-full border border-ink-200 flex items-center justify-center
                       text-ink-600 disabled:opacity-30">
            <Plus className="w-3.5 h-3.5" />
          </button>
        </div>

        {slot.bookedCount > 0 ? (
          <span className="text-[11px] text-ink-400">Booked — cancel the session to free it</span>
        ) : editable ? (
          <button disabled={busy} onClick={onDelete}
            className="text-xs font-semibold text-red-600 disabled:opacity-60">
            {busy ? 'Working…' : 'Remove slot'}
          </button>
        ) : (
          <span className="text-[11px] text-ink-400">
            Locked — within {SLOT_CANCEL_NOTICE_HOURS}h of start
          </span>
        )}
      </div>
    </Card>
  )
}
