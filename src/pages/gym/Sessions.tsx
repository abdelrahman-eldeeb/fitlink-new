import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router-dom'
import { CalendarClock, ChevronLeft, Check, Minus, Plus } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { BackButton } from '../../components/BackButton'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { WorkingHoursEditor } from '../../components/WorkingHoursEditor'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { DayFilter, ALL_DAYS } from '../../components/ListFilters'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, AvailabilitySlotResponse } from '../../types'

/** Kept in step with AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS — the
 *  same window the coach's own Availability page enforces. */
const SLOT_CANCEL_NOTICE_HOURS = 6

/** `embedded` drops the page header when this renders inside the Coaches tabs. */
export function GymSessions({ embedded = false }: { embedded?: boolean } = {}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  // The open coach lives in the history entry, as on gym Packages: picking one
  // (here, or "Manage sessions" on the roster tab) pushes an entry, and Back —
  // in the app or the phone's — pops to the picker instead of leaving Coaches.
  const selectedCoach = (location.state as { coach?: CoachProfileResponse } | null)?.coach ?? null
  const here = `${location.pathname}${location.search}`

  useEffect(() => {
    if (profileId) gymsApi.listAffiliatedCoaches(profileId).then(setCoaches)
  }, [profileId])

  if (selectedCoach) {
    return (
      <CoachSessionsPanel
        coach={selectedCoach}
        embedded={embedded}
        listPath={here}
      />
    )
  }

  return (
    <div>
      {!embedded && (
        <TopHeader title={t('nav.sessions')} subtitle={t('gym.sessions.subtitle')} showBack={false} />
      )}
      <div className="px-5 space-y-4 pb-6 pt-4">
        {coaches.length === 0 ? (
          <EmptyState icon={<CalendarClock className="w-6 h-6 text-brand" />} title={t('gym.myCoaches.empty')}
            description={t('gym.myCoaches.emptyHint')}
            action={{ label: t('gym.coaches.browse'), to: '/gym/browse-coaches' }} />
        ) : (
          <div className="space-y-2">
            {coaches.map(c => (
              <button key={c.id} onClick={() => navigate(here, { state: { coach: c } })} className="w-full text-start">
                <Card className="flex items-center justify-between hover:shadow-card-md transition-shadow">
                  <div>
                    <p className="font-semibold text-ink-900">{c.fullName}</p>
                    {c.city && <p className="text-xs text-ink-500">{c.city}</p>}
                  </div>
                  <ChevronLeft className="w-4 h-4 text-ink-400 ltr:rotate-180" />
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
  coach, embedded, listPath,
}: { coach: CoachProfileResponse; embedded: boolean; listPath: string }) {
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
      {!embedded && <TopHeader title={coach.fullName} subtitle={t('gym.sessions.slotsSubtitle')} backFallback={listPath} />}
      <div className="px-5 space-y-4 pb-6 pt-4">
        {/* Inside the Coaches tabs there is no page header to carry Back, so
            the same button leads this panel's own title row. */}
        {embedded && (
          <div className="flex items-center gap-3">
            <BackButton fallback={listPath} />
            <div className="min-w-0">
              <p className="font-bold text-ink-900">{coach.fullName}</p>
              <p className="text-xs text-ink-500">{t('gym.sessions.slotsSubtitle')}</p>
            </div>
          </div>
        )}

        {error && <ErrorBanner message={error} />}

        {/* Cash owed on this coach's sessions, scoped to the coach whose panel
            the gym is looking at. Revenue shows the same queue across every
            affiliated coach; this is the one-coach view, next to their slots. */}
        <PendingCashPayments
          title={t('coach.earnings.pendingCash')}
          load={() => cashPaymentsApi.pendingSessionsForCoach(coach.id)}
        />

        <CollapsibleSection title={t('gym.sessions.weeklyHours')}
          open={hoursOpen} onOpenChange={setHoursOpen}>
          <WorkingHoursEditor
            coachProfileId={coach.id}
            onSaved={load}
          />
        </CollapsibleSection>

        <div>
          <p className="font-semibold text-ink-900 mb-2">{t('coach.availability.upcomingSlots')}</p>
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
                  <p className="text-xs font-semibold text-ink-500 mb-1.5">
                    {fmt.date(`${date}T00:00`, {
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
  const { t } = useTranslation()
  const full = slot.bookedCount >= slot.maxClients
  return (
    <Card className="py-3">
      <div className="flex justify-between items-center">
        <p className="text-sm font-medium text-ink-900">
          {slot.startTime.slice(0, 5)} – {slot.endTime.slice(0, 5)}
        </p>
        <span className={`text-xs font-medium px-2 py-1 rounded-full ${
          full ? 'text-ink-700 bg-ink-100' : 'text-brand bg-surface-tint-1'
        }`}>
          {t('gym.sessions.bookedOf', { booked: slot.bookedCount, total: slot.maxClients })}
        </span>
      </div>

      <div className="flex items-center justify-between mt-2">
        <div className="flex items-center gap-2">
          <span className="text-xs text-ink-500">{t('gym.sessions.seats')}</span>
          <button
            disabled={busy || slot.maxClients <= Math.max(1, slot.bookedCount)}
            onClick={() => onCapacity(slot.maxClients - 1)}
            aria-label={t('gym.sessions.fewerSeats')}
            className="w-7 h-7 rounded-full border border-ink-200 flex items-center justify-center
                       text-ink-600 disabled:opacity-30">
            <Minus className="w-3.5 h-3.5" aria-hidden="true" />
          </button>
          <span className="text-sm font-semibold text-ink-900 w-4 text-center">{slot.maxClients}</span>
          <button
            disabled={busy}
            onClick={() => onCapacity(slot.maxClients + 1)}
            aria-label={t('gym.sessions.moreSeats')}
            className="w-7 h-7 rounded-full border border-ink-200 flex items-center justify-center
                       text-ink-600 disabled:opacity-30">
            <Plus className="w-3.5 h-3.5" aria-hidden="true" />
          </button>
        </div>

        {slot.bookedCount > 0 ? (
          <span className="text-[11px] text-ink-400">{t('gym.sessions.bookedLocked')}</span>
        ) : editable ? (
          <button disabled={busy} onClick={onDelete}
            className="text-xs font-semibold text-red-600 disabled:opacity-60">
            {busy ? t('common.working') : t('gym.sessions.removeSlot')}
          </button>
        ) : (
          <span className="text-[11px] text-ink-400">
            {t('gym.sessions.lockedWithin', { hours: SLOT_CANCEL_NOTICE_HOURS })}
          </span>
        )}
      </div>
    </Card>
  )
}
