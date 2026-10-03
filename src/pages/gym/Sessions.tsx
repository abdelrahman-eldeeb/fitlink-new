import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { useLocation } from 'react-router-dom'
import { CalendarClock, ChevronDown, Minus, Plus } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { WorkingHoursEditor } from '../../components/WorkingHoursEditor'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { DayFilter, ALL_DAYS } from '../../components/ListFilters'
import { useToast } from '../../components/Toast'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, AvailabilitySlotResponse } from '../../types'

/** Kept in step with AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS — the
 *  same window the coach's own Availability page enforces. */
const SLOT_CANCEL_NOTICE_HOURS = 6

/**
 * One coach's slots and weekly in-person hours, opened from "Manage sessions"
 * on the Coaches roster. The coach rides in the history entry, so Back — in
 * the app or the phone's — returns to the roster. There is no coach picker
 * any more: the Sessions tab it lived on was removed (owner, 2026-10-03)
 * because the roster's per-coach button already does that job.
 */
export function GymSessions() {
  const location = useLocation()
  const selectedCoach = (location.state as { coach?: CoachProfileResponse } | null)?.coach ?? null
  if (!selectedCoach) return null
  return <CoachSessionsPanel coach={selectedCoach} listPath="/gym/coaches" />
}

function CoachSessionsPanel({
  coach, listPath,
}: { coach: CoachProfileResponse; listPath: string }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [slots, setSlots] = useState<AvailabilitySlotResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [busySlotId, setBusySlotId] = useState<number | null>(null)
  /* A specific date, not a weekday. "Every Tuesday" answers what the recurring
     shape of the week is; the question actually being asked here is what this
     coach is running on one particular day, which a weekday can't narrow to. */
  const [dayFilter, setDayFilter] = useState<string>(ALL_DAYS)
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
      setError(err instanceof ApiError ? err.message : t('gym.sessions.changeFailed'))
    } finally {
      setBusySlotId(null)
    }
  }

  async function handleDelete(slot: AvailabilitySlotResponse) {
    setBusySlotId(slot.id); setError(null)
    try {
      await bookingsApi.cancelSlot(coach.id, slot.id)
      setSlots(prev => prev.filter(s => s.id !== slot.id))
      showToast(t('gym.sessions.slotRemoved'))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.sessions.removeFailed'))
    } finally {
      setBusySlotId(null)
    }
  }

  // Group into dates so the list reads as a schedule rather than a flat run of
  // times, honouring the day filter above it.
  const slotDays = [...new Set(slots.map(s => String(s.slotDate)))].sort()
  const visible = slots.filter(s =>
    dayFilter === ALL_DAYS || String(s.slotDate) === dayFilter)
  const byDate = visible.reduce<Record<string, AvailabilitySlotResponse[]>>((acc, s) => {
    (acc[String(s.slotDate)] ??= []).push(s)
    return acc
  }, {})
  const dates = Object.keys(byDate).sort()

  return (
    <div>
      <TopHeader title={coach.fullName} subtitle={t('gym.sessions.slotsSubtitle')} backFallback={listPath} />
      <div className="px-5 space-y-4 pb-6 pt-1">
        {error && <ErrorBanner message={error} />}

        {/* Weekly hours fold away: they are set once and rarely touched, while
            the slots below are what the gym checks day to day. */}
        <section className="border-y border-ink-100">
          <button type="button" onClick={() => setHoursOpen(o => !o)} aria-expanded={hoursOpen}
            className="w-full flex items-center gap-3 py-3.5 text-start">
            <CalendarClock className="w-5 h-5 text-brand shrink-0" aria-hidden />
            <span className="flex-1 text-[15px] font-semibold text-ink-900">{t('gym.sessions.weeklyHours')}</span>
            <ChevronDown className={`w-4 h-4 text-ink-500 transition-transform ${hoursOpen ? 'rotate-180' : ''}`} aria-hidden />
          </button>
          {hoursOpen && (
            <div className="pb-4 fl-fade-in">
              <WorkingHoursEditor coachProfileId={coach.id} inPersonOnly onSaved={load} />
            </div>
          )}
        </section>

        <div>
          <h2 className="text-[17px] font-bold text-ink-900 mb-2">{t('coach.availability.upcomingSlots')}</h2>
          {slotDays.length > 0 && (
            <div className="mb-3">
              <DayFilter value={dayFilter} onChange={setDayFilter} days={slotDays} />
            </div>
          )}

          {dates.length === 0 ? (
            <EmptyState icon={<CalendarClock className="w-6 h-6 text-brand" />}
              title={dayFilter !== ALL_DAYS
                ? t('gym.sessions.noSlotsOnDay', {
                    day: fmt.date(`${dayFilter}T12:00:00`, { weekday: 'long', month: 'short', day: 'numeric' }),
                  })
                : t('gym.sessions.noSlotsYet')}
              description={t(dayFilter !== ALL_DAYS ? 'gym.sessions.otherDays' : 'gym.sessions.setHoursHint')}
              /* Filtered to nothing is a dead end with the filter still on —
                 the way out is dropping it, not hunting for the control. */
              action={dayFilter !== ALL_DAYS
                ? { label: t('gym.sessions.showEveryDay'), onClick: () => setDayFilter(ALL_DAYS) }
                : { label: t('gym.sessions.setHours'), onClick: () => setHoursOpen(true) }} />
          ) : (
            <div className="space-y-4">
              {dates.map(date => (
                <div key={date}>
                  <p className="text-sm font-bold text-ink-900 mb-0.5">
                    {fmt.date(`${date}T00:00`, {
                      weekday: 'long', month: 'short', day: 'numeric',
                    })}
                  </p>
                  <div className="divide-y divide-ink-100">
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
  const { t } = useTranslation()
  const full = slot.bookedCount >= slot.maxClients
  // Online sessions are the coach's own (owner, 2026-10-03): shown so the gym
  // sees the whole day, but the server refuses a gym's edit, so none is offered.
  const online = slot.deliveryMode === 'ONLINE'
  return (
    <div className="flex items-center gap-3 py-3">
      <div className="flex-1 min-w-0">
        <p className="text-sm font-bold text-ink-900 tabular-nums">
          {slot.startTime.slice(0, 5)} – {slot.endTime.slice(0, 5)}
        </p>
        <p className="text-xs mt-0.5">
          <span className={`font-semibold tabular-nums ${full ? 'text-ink-700' : 'text-brand'}`}>
            {t('gym.sessions.bookedOf', { booked: slot.bookedCount, total: slot.maxClients })}
          </span>
          <span className="text-ink-500">
            {' · '}
            {online ? t('gym.sessions.onlineByCoach')
              : slot.bookedCount > 0 ? t('gym.sessions.bookedLocked')
              : editable ? null : t('gym.sessions.lockedWithin', { hours: SLOT_CANCEL_NOTICE_HOURS })}
          </span>
          {!online && slot.bookedCount === 0 && editable && (
            <button disabled={busy} onClick={onDelete}
              className="font-semibold text-red-600 disabled:opacity-60">
              {busy ? t('common.working') : t('gym.sessions.removeSlot')}
            </button>
          )}
        </p>
      </div>
      {/* Seats: − n +, never below what is already booked. */}
      {!online && (
      <div className="flex items-center rounded-full border border-ink-100 shrink-0" aria-label={t('gym.sessions.seats')} role="group">
        <button
          disabled={busy || slot.maxClients <= Math.max(1, slot.bookedCount)}
          onClick={() => onCapacity(slot.maxClients - 1)}
          aria-label={t('gym.sessions.fewerSeats')}
          className="w-10 h-10 flex items-center justify-center text-ink-700 disabled:opacity-30">
          <Minus className="w-4 h-4" aria-hidden="true" />
        </button>
        <span className="text-sm font-bold text-ink-900 w-5 text-center tabular-nums">{slot.maxClients}</span>
        <button
          disabled={busy}
          onClick={() => onCapacity(slot.maxClients + 1)}
          aria-label={t('gym.sessions.moreSeats')}
          className="w-10 h-10 flex items-center justify-center text-ink-700 disabled:opacity-30">
          <Plus className="w-4 h-4" aria-hidden="true" />
        </button>
      </div>
      )}
    </div>
  )
}
