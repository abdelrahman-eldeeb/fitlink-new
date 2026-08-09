import { useEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { CalendarClock, ChevronLeft, Check, Minus, Plus } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { bookingsApi } from '../../api/bookings'
import { workingHoursApi, type DeliveryMode } from '../../api/workingHours'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, AvailabilitySlotResponse } from '../../types'

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']

/** Kept in step with AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS — the
 *  same window the coach's own Availability page enforces. */
const SLOT_CANCEL_NOTICE_HOURS = 6

interface DayState {
  enabled: boolean
  startTime: string
  endTime: string
}

function emptyDays(): Record<string, DayState> {
  return Object.fromEntries(
    DAYS.map(d => [d, { enabled: false, startTime: '09:00', endTime: '17:00' }])
  )
}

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
          <EmptyState icon={<CalendarClock className="w-6 h-6 text-teal-600" />} title="No affiliated coaches yet"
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
  const [days, setDays] = useState<Record<string, DayState>>(emptyDays)
  const [scheduleMaxClients, setScheduleMaxClients] = useState('1')
  const [slotDuration, setSlotDuration] = useState('60')
  const [deliveryMode, setDeliveryMode] = useState<DeliveryMode>('IN_PERSON')
  const [slots, setSlots] = useState<AvailabilitySlotResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)
  const [busySlotId, setBusySlotId] = useState<number | null>(null)
  // '' = every weekday. Sorting slots by day is really "show me one day",
  // since the list is already chronological within a day.
  const [dayFilter, setDayFilter] = useState('')
  const { showToast } = useToast()

  /* The weekly-hours form and the slot list are separate regions fed by
     separate endpoints — one Promise.all meant a failure in either silently
     emptied both. */
  function loadHours() {
    workingHoursApi.get(coach.id).then(hours => {
      if (hours.length === 0) return
      setDays(prev => {
        const next = { ...prev }
        hours.forEach(h => {
          next[h.dayOfWeek] = {
            enabled: true,
            startTime: h.startTime.slice(0, 5),
            endTime: h.endTime.slice(0, 5),
          }
        })
        return next
      })
      // Stored per weekday, edited as one number — show the highest so a
      // schedule that already varies isn't silently reported as 1.
      setScheduleMaxClients(String(Math.max(...hours.map(h => h.maxClientsPerSlot ?? 1))))
    }).catch(() => {})
  }

  function loadSlots() {
    // The "all" window, not listOpenSlots — a full slot has to stay visible
    // for the gym to see it is full and who it is holding.
    bookingsApi.listUpcomingSlots(coach.id).then(setSlots).catch(() => {})
  }

  function load() {
    loadHours()
    loadSlots()
  }
  useEffect(load, [coach.id])

  async function handleSave() {
    setSaving(true); setError(null)
    try {
      const entries = Object.entries(days)
        .filter(([, d]) => d.enabled)
        .map(([dayOfWeek, d]) => ({
          dayOfWeek, startTime: d.startTime, endTime: d.endTime,
          slotDurationMinutes: Math.max(5, Number(slotDuration) || 60),
          maxClientsPerSlot: Math.max(1, Number(scheduleMaxClients) || 1),
          deliveryMode,
        }))
      await workingHoursApi.set(coach.id, entries)
      showToast('Working hours saved')
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save opening hours.')
    } finally {
      setSaving(false)
    }
  }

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
        <button onClick={onBack} className="flex items-center gap-1 text-sm font-semibold text-teal-600">
          <ChevronLeft className="w-4 h-4" /> All coaches
        </button>

        {embedded && <p className="font-bold text-ink-900">{coach.fullName}</p>}

        {error && <ErrorBanner message={error} />}

        <CollapsibleSection title="Weekly opening hours">
          <div className="pt-3">
            <p className="text-xs text-ink-500 mb-3">
              Saving generates session slots for {coach.fullName} over the next 4 weeks. Existing
              slots are left alone — edit or remove those below.
            </p>
            {/* One capacity for the whole schedule rather than a fifth control
                on every row — two native time inputs already fill a phone
                width, and a slot that needs a different number is edited
                directly in the list below. */}
            <div className="flex items-center justify-between gap-3 pb-3 mb-3 border-b border-ink-100">
              <div className="min-w-0">
                <p className="text-sm font-medium text-ink-700">Clients per slot</p>
                <p className="text-[11px] text-ink-400">1 keeps them individual sessions.</p>
              </div>
              <input type="number" min={1} value={scheduleMaxClients}
                onChange={e => setScheduleMaxClients(e.target.value)}
                className="w-16 h-9 px-2 text-center rounded-xl border border-ink-200 text-sm outline-none
                           focus:border-teal-500 flex-shrink-0" />
            </div>

            {/* Slot length drives generation: a shift is cut into slots of this
                many minutes, and whatever is left at the end becomes a shorter
                final slot rather than being dropped. */}
            <div className="flex items-center justify-between gap-3 pb-3 mb-3 border-b border-ink-100">
              <div className="min-w-0">
                <p className="text-sm font-medium text-ink-700">Slot length</p>
                <p className="text-[11px] text-ink-400">
                  A leftover tail becomes a shorter last slot.
                </p>
              </div>
              <select value={slotDuration}
                onChange={e => setSlotDuration(e.target.value)}
                className="h-9 px-2 rounded-xl border border-ink-200 text-sm outline-none
                           focus:border-teal-500 flex-shrink-0">
                {[30, 45, 60, 90, 120].map(m => (
                  <option key={m} value={m}>{m} min</option>
                ))}
              </select>
            </div>

            <div className="flex items-center justify-between gap-3 pb-3 mb-3 border-b border-ink-100">
              <div className="min-w-0">
                <p className="text-sm font-medium text-ink-700">Delivered</p>
                <p className="text-[11px] text-ink-400">
                  Online and in-person hours are kept separate.
                </p>
              </div>
              <select value={deliveryMode}
                onChange={e => setDeliveryMode(e.target.value as DeliveryMode)}
                className="h-9 px-2 rounded-xl border border-ink-200 text-sm outline-none
                           focus:border-teal-500 flex-shrink-0">
                <option value="IN_PERSON">In person</option>
                <option value="ONLINE">Online</option>
              </select>
            </div>
            <div className="space-y-3">
              {DAYS.map(day => (
                <div key={day} className="flex items-center gap-2">
                  <button type="button" onClick={() => setDays(prev => ({
                    ...prev, [day]: { ...prev[day], enabled: !prev[day].enabled },
                  }))}
                    className={`w-16 h-11 rounded-pill text-xs font-semibold border flex-shrink-0 ${
                      days[day].enabled ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-300 text-ink-500'
                    }`}>
                    {day.slice(0, 3)}
                  </button>
                  <input type="time" value={days[day].startTime} disabled={!days[day].enabled}
                    onChange={e => setDays(prev => ({ ...prev, [day]: { ...prev[day], startTime: e.target.value } }))}
                    className="flex-1 min-w-0 h-9 px-2 rounded-xl border border-ink-200 text-sm outline-none
                               focus:border-teal-500 disabled:opacity-40" />
                  <span className="text-ink-400 text-xs">–</span>
                  <input type="time" value={days[day].endTime} disabled={!days[day].enabled}
                    onChange={e => setDays(prev => ({ ...prev, [day]: { ...prev[day], endTime: e.target.value } }))}
                    className="flex-1 min-w-0 h-9 px-2 rounded-xl border border-ink-200 text-sm outline-none
                               focus:border-teal-500 disabled:opacity-40" />
                </div>
              ))}
            </div>
            <Button fullWidth className="mt-4" loading={saving} onClick={handleSave}>
              {saved
                ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
                : saving ? 'Saving…' : 'Save & Generate Slots'}
            </Button>
          </div>
        </CollapsibleSection>

        <div>
          <div className="flex items-center justify-between mb-2">
            <p className="font-semibold text-ink-900">Upcoming slots</p>
            <select value={dayFilter} onChange={e => setDayFilter(e.target.value)}
              className="h-9 px-2 rounded-pill border border-ink-200 text-xs bg-white outline-none focus:border-teal-500">
              <option value="">Every day</option>
              {DAYS.map(d => (
                <option key={d} value={d}>{d.charAt(0) + d.slice(1).toLowerCase()}</option>
              ))}
            </select>
          </div>

          {dates.length === 0 ? (
            <EmptyState icon={<CalendarClock className="w-6 h-6 text-teal-600" />}
              title={dayFilter ? `No slots on a ${dayFilter.toLowerCase()}` : 'No slots yet'}
              description={dayFilter ? undefined : 'Set opening hours above to generate them.'} />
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
          full ? 'text-ink-500 bg-ink-100' : 'text-teal-600 bg-teal-50'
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
