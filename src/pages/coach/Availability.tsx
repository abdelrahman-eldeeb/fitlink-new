import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Link, useLocation, useNavigate } from 'react-router-dom'
import {
  CalendarPlus, CalendarRange, Check, ChevronRight, ClipboardList, Clock,
  MoreHorizontal, Pencil, Trash2, UserPlus, Users, X,
} from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { Segmented } from '../../components/Segmented'
import { Sheet, SheetAction, Stepper, StatusDot } from '../../components/CoachUI'
import { workingHoursApi } from '../../api/workingHours'
import { WorkingHoursEditor } from '../../components/WorkingHoursEditor'
import { ErrorBanner } from '../../components/Spinner'
import { InPersonPausedNotice } from '../../components/InPersonPausedNotice'
import { ExternalClientDialog } from '../../components/ExternalBooking'
import { useToast } from '../../components/Toast'
import { SkeletonList } from '../../components/Skeleton'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import { coachesApi } from '../../api/coaches'
import { sessionTypesApi } from '../../api/sessionTypes'
import type { PricingResponse } from '../../api/sessionTypes'
import type { AvailabilitySlotResponse, SessionTypeResponse } from '../../types'

function isIndividualSessionType(name: string) {
  return name.toLowerCase().includes('individual')
}

// ── helpers ───────────────────────────────────────────────────────────────────

function todayStr()       { return new Date().toISOString().slice(0, 10) }
function currentTimeStr() {
  const n = new Date()
  return `${String(n.getHours()).padStart(2,'0')}:${String(n.getMinutes()).padStart(2,'0')}`
}

// ── Component ─────────────────────────────────────────────────────────────────

type View = 'hub' | 'hours' | 'oneoff' | 'upcoming'

/** Kept in step with AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS. */
const SLOT_CANCEL_NOTICE_HOURS = 6

export function CoachAvailability() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  /* Sub-views are history entries (location.state.view), so the header Back,
     the phone's Back and a refresh all behave — the pattern My Progress uses. */
  const view: View = (location.state as { view?: View } | null)?.view ?? 'hub'
  const openView = (v: View, replace = false) => navigate(location.pathname, { state: { view: v }, replace })
  useEffect(() => { document.querySelector('.app-scroll')?.scrollTo(0, 0) }, [view])
  const [editingPrice, setEditingPrice] = useState<{ id: number; value: string } | null>(null)
  const [slotMenu, setSlotMenu] = useState<AvailabilitySlotResponse | null>(null)
  const [hoursSummary, setHoursSummary] = useState<string | null>(null)
  const [slots, setSlots]           = useState<AvailabilitySlotResponse[]>([])
  const [loading, setLoading]       = useState(true)
  const [error, setError]           = useState<string | null>(null)
  const { showToast }               = useToast()
  const [upcomingDate, setUpcomingDate] = useState('')
  // '' = both. Filters the upcoming list, not the schedule itself.
  const [modeFilter, setModeFilter] = useState<'' | 'IN_PERSON' | 'ONLINE'>('')

  const [slotDate, setSlotDate]     = useState('')
  const [startTime, setStartTime]   = useState('')
  const [endTime, setEndTime]       = useState('')
  const [deliveryMode, setDeliveryMode] = useState<'IN_PERSON' | 'ONLINE'>('IN_PERSON')
  const [slotMaxClients, setSlotMaxClients] = useState('1')
  const [addingSlot, setAddingSlot] = useState(false)
  const [cancellingId, setCancellingId] = useState<number | null>(null)
  /* The slot an external booking is being added to (phase_bq). */
  const [externalSlot, setExternalSlot] = useState<AvailabilitySlotResponse | null>(null)

  const [sessionTypes, setSessionTypes]   = useState<SessionTypeResponse[]>([])
  const [prices, setPrices]               = useState<Record<number, string>>({})
  const [savingPrices, setSavingPrices]   = useState(false)
  const [gymAffiliated, setGymAffiliated] = useState(false)

  /* Pricing and the slot list are two independent regions of this page; they
     used to share one Promise.all, so neither appeared until both had. */
  const pricingSection = useSection(
    () => {
      if (!profileId) return null
      return Promise.all([
        sessionTypesApi.listActive('COACH'),
        sessionTypesApi.getCoachPricing(profileId),
        coachesApi.getById(profileId),
      ]).then(([types, existing, coach]) => ({ types, existing, gymAffiliated: coach.affiliatedGymId != null }))
    },
    [profileId],
    { types: [] as SessionTypeResponse[], existing: [] as PricingResponse[], gymAffiliated: false },
    t('coach.availability.pricingFailed'),
  )

  useEffect(() => {
    const { types, existing, gymAffiliated } = pricingSection.data
    setSessionTypes(types)
    setGymAffiliated(gymAffiliated)
    const map: Record<number, string> = {}
    types.forEach(t => {
      const found = existing.find(p => p.sessionTypeId === t.id)
      map[t.id] = found ? String(found.priceEgp) : ''
    })
    setPrices(map)
  }, [pricingSection.data])


  async function loadAll() {
    if (!profileId) return
    setLoading(true)
    try {
      /* Full slots too: a slot filled by external bookings is still the
         coach's to see, to open and to free a place in. */
      const slotList = await bookingsApi.listUpcomingSlots(profileId)
      setSlots(slotList)
    } finally { setLoading(false) }
  }

  useEffect(() => { loadAll() }, [profileId])

  // Upcoming Slots — group by the dates slots were actually generated for,
  // so browsing them is a date dropdown + the times within that date
  // instead of one long flat list.
  // Upcoming Slots — every day by default, grouped under its date; the date
  // dropdown narrows to one day ('' = all of them).
  const upcomingDates = [...new Set(slots.map(s => String(s.slotDate)))].sort()
  useEffect(() => {
    if (upcomingDate && !upcomingDates.includes(upcomingDate)) setUpcomingDate('')
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [slots])
  const groupedSlots: [string, AvailabilitySlotResponse[]][] = upcomingDates
    .filter(d => upcomingDate === '' || d === upcomingDate)
    .map(d => [d, slots
      .filter(s => String(s.slotDate) === d)
      .filter(s => modeFilter === '' || s.deliveryMode === modeFilter)
      .sort((a, b) => a.startTime.localeCompare(b.startTime))] as [string, AvailabilitySlotResponse[]])
    .filter(([, list]) => list.length > 0)

  /* One line for the hub: which days, and how many of them. */
  function loadHoursSummary() {
    if (!profileId) return
    workingHoursApi.get(profileId).then(hours => {
      if (hours.length === 0) { setHoursSummary(t('coach.availability.noHoursYet')); return }
      const days = [...new Set(hours.map(h => h.dayOfWeek))]
      const order = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
      const names = order.filter(d => days.includes(d)).map(d => t(`weekday.short.${d}`))
      setHoursSummary(t('coach.availability.hoursSummary', { count: days.length, days: names.join(' · ') }))
    }).catch(() => setHoursSummary(null))
  }
  useEffect(loadHoursSummary, [profileId])

  // Minimum time is now if the selected date is today
  const isToday = slotDate === todayStr()
  const minTime = isToday ? currentTimeStr() : '00:00'

  /** Mirrors the server rule so the button isn't offered when it would fail. */
  function isSlotCancellable(s: { slotDate: string; startTime: string }) {
    const start = new Date(`${s.slotDate}T${s.startTime}`)
    return Date.now() < start.getTime() - SLOT_CANCEL_NOTICE_HOURS * 3600_000
  }

  async function handleCancelSlot(slotId: number) {
    if (!profileId) return
    setCancellingId(slotId)
    setError(null)
    try {
      await bookingsApi.cancelSlot(profileId, slotId)
      setSlots(prev => prev.filter(x => x.id !== slotId))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.availability.cancelFailed'))
    } finally {
      setCancellingId(null)
    }
  }

  async function handleAddExternal(req: { clientName: string; clientPhone: string }) {
    if (!profileId || !externalSlot) return
    await bookingsApi.createExternal(profileId, externalSlot.id, req)
    setExternalSlot(null)
    showToast(t('external.added'))
    await loadAll()
  }

  async function handleAddSlot() {
    if (!profileId || !slotDate || !startTime || !endTime) return
    setError(null)

    // Past-time guard
    if (isToday && startTime <= currentTimeStr()) {
      setError(`Start time must be after the current time (${currentTimeStr()}).`)
      return
    }
    if (endTime <= startTime) {
      setError(t('coach.availability.endAfterStart'))
      return
    }

    setAddingSlot(true)
    try {
      await bookingsApi.createSlot(profileId, {
        slotDate, startTime, endTime,
        maxClients: Math.max(1, Number(slotMaxClients) || 1),
        // Gym-affiliated coaches can only publish online slots; the server
        // enforces the same rule, this just keeps the request honest.
        deliveryMode: gymAffiliated ? 'ONLINE' : deliveryMode,
      })
      setSlotDate(''); setStartTime(''); setEndTime('')
      showToast(t('coach.availability.slotAdded'))
      await loadAll()
    } catch (e: any) { setError(e?.message || t('coach.availability.addFailed')) }
    finally { setAddingSlot(false) }
  }

  /* The server replaces the coach's whole price list on every save, so one
     edited row still sends every row — the same request the old Save button
     made. */
  async function handleSavePricing(next: Record<number, string>) {
    if (!profileId) return false
    setSavingPrices(true)
    try {
      const entries = sessionTypes
        .filter(t => !(gymAffiliated && isIndividualSessionType(t.name)))
        .filter(t => next[t.id] && parseFloat(next[t.id]) > 0)
        .map(t => ({ sessionTypeId: t.id, priceEgp: parseFloat(next[t.id]) }))
      await sessionTypesApi.saveCoachPricing(profileId, entries)
      setPrices(next)
      showToast(t('coach.availability.pricingSaved'))
      return true
    } catch (e: any) { setError(e?.message || t('coach.availability.pricingSaveFailed')); return false }
    finally { setSavingPrices(false) }
  }

  const titles: Record<View, string> = {
    hub: t('coach.availability.title'),
    hours: t('coach.availability.weeklyHours'),
    oneoff: t('coach.availability.addOneOff'),
    upcoming: t('coach.availability.upcomingSlots'),
  }
  const subtitles: Record<View, string> = {
    hub: t('coach.availability.hubSub'),
    hours: t('coach.availability.hoursSub'),
    oneoff: t('coach.availability.oneOffSub'),
    upcoming: t('coach.availability.upcomingSub'),
  }

  const openSlots = slots.filter(s => s.bookedCount < s.maxClients && new Date(`${s.slotDate}T${s.startTime}`) > new Date())
  const nextSlot = [...slots].sort((a, b) =>
    `${a.slotDate}${a.startTime}`.localeCompare(`${b.slotDate}${b.startTime}`))[0]

  return (
    <div>
      <TopHeader title={titles[view]} subtitle={subtitles[view]}
        showBack={view !== 'hub'} backFallback={view === 'hub' ? undefined : location.pathname} />
      <div key={view} className="px-5 pb-8 fl-view-in">
        {error && <div className="mb-4"><ErrorBanner message={error} /></div>}
        <div className="empty:hidden mb-4"><InPersonPausedNotice /></div>

        {/* ── Hub: how clients can book me ─────────────────────────────── */}
        {view === 'hub' && (
          <>
            <HubLink to="/coach/packages" icon={<ClipboardList className="w-5 h-5" />}
              title={t('coach.availability.packages')} sub={t('coach.availability.packagesSub')} />

            {/* Prices — compact rows, each editable where it stands. */}
            {sessionTypes.length > 0 && (
              <section className="mt-7" aria-labelledby="pricing-h">
                <h2 id="pricing-h" className="text-[17px] font-bold text-ink-900">{t('coach.availability.sessionPricing')}</h2>
                <p className="text-xs text-ink-500 mt-0.5">{t('coach.availability.pricingHint')}</p>
                <ul className="mt-2 divide-y divide-ink-100 border-y border-ink-100">
                  {/* `st`, not `t` — the loop variable used to shadow the translator. */}
                  {sessionTypes.map(st => {
                    const gymSet = gymAffiliated && isIndividualSessionType(st.name)
                    const editing = editingPrice?.id === st.id
                    return (
                      <li key={st.id} className="flex items-center gap-3 min-h-[56px] py-2">
                        <span className="flex-1 min-w-0 text-sm text-ink-900">
                          {st.name}
                          {gymSet && <span className="block text-xs text-ink-500">{t('coach.availability.setByGym')}</span>}
                        </span>
                        {editing ? (
                          <form className="flex items-center gap-1.5" onSubmit={async e => {
                            e.preventDefault()
                            if (await handleSavePricing({ ...prices, [st.id]: editingPrice.value })) setEditingPrice(null)
                          }}>
                            <span className="text-xs text-ink-500">{t('coach.availability.currencyPrefix')}</span>
                            <input autoFocus type="number" inputMode="decimal" min="0" step="0.01"
                              value={editingPrice.value} aria-label={st.name}
                              onChange={e => setEditingPrice({ id: st.id, value: e.target.value })}
                              className="w-20 h-9 px-2 text-end rounded-lg border border-border-brand bg-surface text-sm font-semibold text-ink-900 outline-none tabular-nums" />
                            <button type="submit" disabled={savingPrices} aria-label={t('common.save')}
                              className="w-9 h-9 rounded-lg bg-brand-fill text-on-fill flex items-center justify-center disabled:opacity-60">
                              <Check className="w-4 h-4" />
                            </button>
                            <button type="button" onClick={() => setEditingPrice(null)} aria-label={t('common.cancel')}
                              className="w-9 h-9 rounded-lg text-ink-500 flex items-center justify-center">
                              <X className="w-4 h-4" />
                            </button>
                          </form>
                        ) : gymSet ? (
                          <span className="text-sm font-semibold text-ink-500 tabular-nums">
                            {prices[st.id] ? fmt.egpWhole(Number(prices[st.id])) : t('coach.availability.notSetYet')}
                          </span>
                        ) : (
                          <button type="button" onClick={() => setEditingPrice({ id: st.id, value: prices[st.id] ?? '' })}
                            className="flex items-center gap-2.5 h-10 -me-1 pe-1 active:opacity-70"
                            aria-label={t('coach.availability.editPrice', { name: st.name })}>
                            <span className={`text-sm tabular-nums ${prices[st.id] ? 'font-bold text-ink-900' : 'text-ink-500'}`}>
                              {prices[st.id] ? <bdi>{fmt.egpWhole(Number(prices[st.id]))}</bdi> : t('coach.availability.notSetYet')}
                            </span>
                            <Pencil className="w-4 h-4 text-brand" aria-hidden />
                          </button>
                        )}
                      </li>
                    )
                  })}
                </ul>
              </section>
            )}

            {/* The schedule — three ways in, each saying what is behind it. */}
            <section className="mt-7" aria-labelledby="schedule-h">
              <h2 id="schedule-h" className="text-[17px] font-bold text-ink-900">{t('coach.availability.scheduleTitle')}</h2>
              <div className="mt-2 divide-y divide-ink-100 border-y border-ink-100">
                <HubButton icon={<CalendarRange className="w-5 h-5" />} onClick={() => openView('hours')}
                  title={t('coach.availability.weeklyHours')}
                  sub={hoursSummary ?? t('coach.availability.hoursSub')} />
                <HubButton icon={<CalendarPlus className="w-5 h-5" />} onClick={() => openView('oneoff')}
                  title={t('coach.availability.addOneOff')} sub={t('coach.availability.oneOffSub')} />
                <HubButton icon={<Clock className="w-5 h-5" />} onClick={() => openView('upcoming')}
                  title={t('coach.availability.upcomingSlots')}
                  sub={loading ? '…' : slots.length === 0 ? t('coach.availability.noSlots')
                    : t('coach.availability.upcomingSummary', {
                        count: openSlots.length,
                        date: nextSlot ? fmt.date(`${nextSlot.slotDate}T12:00:00`, { weekday: 'short', day: 'numeric', month: 'short' }) : '',
                      })} />
              </div>
            </section>
          </>
        )}

        {/* ── Weekly working hours ─────────────────────────────────────── */}
        {view === 'hours' && profileId && (
          <WorkingHoursEditor coachProfileId={profileId} onlineOnly={gymAffiliated}
            onSaved={() => { void loadAll(); loadHoursSummary() }} />
        )}

        {/* ── One-off slot: date, times, delivery, capacity, add ───────── */}
        {view === 'oneoff' && (
          <div className="space-y-5">
            <label className="block">
              <span className="block text-xs text-ink-500 mb-1">{t('client.classPay.date')}</span>
              <span className="relative block">
                <input type="date" value={slotDate} min={todayStr()}
                  onChange={e => { setSlotDate(e.target.value); setStartTime(''); setEndTime('') }}
                  className="w-full h-12 px-3.5 rounded-2xl border border-ink-100 bg-surface text-sm font-semibold text-ink-900 outline-none focus:border-border-brand" />
              </span>
            </label>
            <div className="grid grid-cols-2 gap-3">
              <label>
                <span className="block text-xs text-ink-500 mb-1">
                  {t('coach.availability.start')}{isToday && <span> {t('coach.availability.afterTime', { time: currentTimeStr() })}</span>}
                </span>
                <input type="time" value={startTime} min={minTime} disabled={!slotDate}
                  onChange={e => setStartTime(e.target.value)}
                  className="w-full h-12 px-3 rounded-2xl border border-ink-100 bg-surface text-sm font-semibold text-ink-900 outline-none focus:border-border-brand disabled:opacity-50" />
              </label>
              <label>
                <span className="block text-xs text-ink-500 mb-1">{t('coach.availability.end')}</span>
                <input type="time" value={endTime} min={startTime || minTime} disabled={!slotDate}
                  onChange={e => setEndTime(e.target.value)}
                  className="w-full h-12 px-3 rounded-2xl border border-ink-100 bg-surface text-sm font-semibold text-ink-900 outline-none focus:border-border-brand disabled:opacity-50" />
              </label>
            </div>
            {/* An independent coach runs their own diary, so they choose the
                mode per slot. A gym-affiliated coach only adds online here —
                their in-person hours are generated by the gym. */}
            {gymAffiliated ? (
              <p className="text-xs text-ink-500 border-s-2 border-border-brand ps-3 py-1">{t('coach.availability.onlineOnlyNote')}</p>
            ) : (
              <div>
                <span className="block text-xs text-ink-500 mb-1">{t('coach.availability.delivered')}</span>
                <Segmented value={deliveryMode} onChange={v => setDeliveryMode(v as 'IN_PERSON' | 'ONLINE')}
                  options={[
                    { value: 'IN_PERSON', label: t('deliveryMode.inPerson') },
                    { value: 'ONLINE', label: t('deliveryMode.online') },
                  ]} />
              </div>
            )}
            <div>
              <span className="block text-xs text-ink-500 mb-1">{t('workingHours.clientsPerSlot')}</span>
              <Stepper value={Math.max(1, Number(slotMaxClients) || 1)} onChange={n => setSlotMaxClients(String(n))}
                label={t('workingHours.clientsPerSlot')} />
            </div>
            {/* Says what is still missing instead of sitting there greyed out. */}
            <Button fullWidth disabled={addingSlot || !slotDate || !startTime || !endTime} onClick={handleAddSlot}>
              {addingSlot ? t('coach.availability.adding')
                : !slotDate ? t('coach.availability.pickDate')
                : !startTime || !endTime ? t('coach.availability.pickTimes')
                : t('coach.availability.addSlotSummary', {
                    date: fmt.date(`${slotDate}T12:00:00`, { day: 'numeric', month: 'short' }), start: startTime, end: endTime,
                  })}
            </Button>
          </div>
        )}

        {/* ── Upcoming slots: a schedule grouped by day ────────────────── */}
        {view === 'upcoming' && (
          loading ? <SkeletonList rows={4} /> : slots.length === 0 ? (
            <div className="py-6">
              <p className="font-bold text-ink-900">{t('coach.availability.noSlots')}</p>
              <p className="text-sm text-ink-500 mt-1">{t('coach.availability.noSlotsHint')}</p>
              <button type="button" onClick={() => openView('hours', true)}
                className="mt-3 inline-flex items-center gap-1 text-sm font-semibold text-brand">
                {t('coach.availability.weeklyHours')} <ChevronRight className="w-4 h-4 rtl-mirror" aria-hidden />
              </button>
            </div>
          ) : (
            <>
              <div className="flex gap-2">
                <select value={upcomingDate} onChange={e => setUpcomingDate(e.target.value)}
                  aria-label={t('filters.allDays')}
                  className="flex-1 min-w-0 h-10 px-3 rounded-xl border border-ink-100 text-sm font-semibold text-ink-900 bg-surface outline-none focus:border-border-brand">
                  <option value="">{t('filters.allDays')}</option>
                  {upcomingDates.map(d => (
                    <option key={d} value={d}>{fmt.date(`${d}T12:00:00`, { weekday: 'long', month: 'short', day: 'numeric' })}</option>
                  ))}
                </select>
                {/* Check a day's slots by kind. A coach working both ways on one
                    day otherwise has to read the label on every row. */}
                <select value={modeFilter} aria-label={t('coach.availability.delivered')}
                  onChange={e => setModeFilter(e.target.value as '' | 'IN_PERSON' | 'ONLINE')}
                  className="h-10 px-2 rounded-xl border border-ink-100 text-sm font-semibold text-ink-900 bg-surface outline-none focus:border-border-brand shrink-0">
                  <option value="">{t('common.all')}</option>
                  <option value="IN_PERSON">{t('deliveryMode.inPerson')}</option>
                  <option value="ONLINE">{t('deliveryMode.online')}</option>
                </select>
              </div>

              {groupedSlots.length === 0 && (
                <p className="text-sm text-ink-500 mt-5">
                  {t(modeFilter === 'ONLINE' ? 'coach.availability.noOnlineToday' : 'coach.availability.noInPersonToday')}
                </p>
              )}

              {groupedSlots.map(([date, daySlots]) => (
                <section key={date} className="mt-6">
                  <h2 className="text-[15px] font-bold text-ink-900">
                    {fmt.date(`${date}T12:00:00`, { weekday: 'long', day: 'numeric', month: 'short' })}
                  </h2>
                  <ul className="mt-1 divide-y divide-ink-100">
                    {daySlots.map(s => {
                      const full = s.bookedCount >= s.maxClients
                      const online = s.deliveryMode === 'ONLINE'
                      return (
                        <li key={s.id}>
                          <button type="button" onClick={() => setSlotMenu(s)}
                            className="w-full flex items-center gap-3 py-3 text-start active:opacity-70"
                            aria-label={t('coach.availability.slotActions', { time: `${s.startTime.slice(0, 5)} – ${s.endTime.slice(0, 5)}` })}>
                            <span className="w-[120px] shrink-0 whitespace-nowrap text-[15px] font-bold text-ink-900 tabular-nums" dir="ltr">
                              {s.startTime.slice(0, 5)} – {s.endTime.slice(0, 5)}
                            </span>
                            <span className="flex-1 min-w-0">
                              <StatusDot tone={online ? 'brand' : 'muted'}>
                                {t(online ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
                              </StatusDot>
                            </span>
                            {/* Seats taken out of seats offered. */}
                            <span className={`text-sm font-bold tabular-nums ${full ? 'text-amber-700' : s.bookedCount > 0 ? 'text-brand' : 'text-ink-500'}`}>
                              {s.bookedCount}/{s.maxClients}
                            </span>
                            <MoreHorizontal className="w-5 h-5 text-ink-500" aria-hidden />
                          </button>
                        </li>
                      )
                    })}
                  </ul>
                </section>
              ))}
            </>
          )
        )}
      </div>

      {/* A slot's actions: book someone in from outside FitLink, see who is
          in it, or cancel it — the last only outside the notice window. */}
      {slotMenu && (() => {
        const s = slotMenu
        const free = Math.max(0, s.maxClients - s.bookedCount)
        const ended = new Date(`${s.slotDate}T${s.endTime}`) <= new Date()
        const cancellable = isSlotCancellable(s)
        return (
          <Sheet label={t('coach.availability.slotActions', { time: s.startTime.slice(0, 5) })} onClose={() => setSlotMenu(null)}>
            <p className="text-lg font-bold text-ink-900 tabular-nums" dir="ltr">{s.startTime.slice(0, 5)} – {s.endTime.slice(0, 5)}</p>
            <p className="text-sm text-ink-500">
              {fmt.date(`${s.slotDate}T12:00:00`, { weekday: 'long', day: 'numeric', month: 'short' })}
              {' · '}{t(s.deliveryMode === 'ONLINE' ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
            </p>
            {/* FitLink and external bookings take seats from the one count. */}
            <p className="text-xs text-ink-500 mt-1">{t('external.capacity', { total: s.maxClients, taken: s.bookedCount, free })}</p>
            <div className="mt-3">
              {free > 0 && !ended && (
                <SheetAction icon={<UserPlus className="w-5 h-5" />} label={t('external.add')}
                  onClick={() => { setSlotMenu(null); setExternalSlot(s) }} />
              )}
              {s.bookedCount > 0 && (
                <SheetAction icon={<Users className="w-5 h-5" />} label={t('coach.availability.viewBookings', { count: s.bookedCount })}
                  onClick={() => navigate(`/coach/bookings?slotId=${s.id}`)} />
              )}
              <SheetAction icon={<Trash2 className="w-5 h-5" />} danger label={
                  cancellingId === s.id ? t('coach.availability.cancelling') : t('coach.availability.cancelSlot')}
                hint={cancellable ? undefined : t('coach.availability.cancelClosed', { hours: SLOT_CANCEL_NOTICE_HOURS })}
                disabled={!cancellable || cancellingId === s.id}
                onClick={async () => { await handleCancelSlot(s.id); setSlotMenu(null) }} />
            </div>
          </Sheet>
        )
      })()}

      {externalSlot && (
        <ExternalClientDialog
          title={`${t('external.add')} · ${externalSlot.startTime.slice(0, 5)} – ${externalSlot.endTime.slice(0, 5)}`}
          submitLabel={t('external.confirm')}
          onSubmit={handleAddExternal}
          onClose={() => setExternalSlot(null)} />
      )}
    </div>
  )
}

function HubLink({ to, icon, title, sub }: { to: string; icon: React.ReactNode; title: string; sub: string }) {
  return (
    <Link to={to} className="flex items-center gap-3.5 py-3 active:opacity-70">
      <span className="w-11 h-11 rounded-2xl bg-surface-tint-1 text-brand flex items-center justify-center shrink-0" aria-hidden>{icon}</span>
      <span className="flex-1 min-w-0">
        <span className="block text-[15px] font-semibold text-ink-900">{title}</span>
        <span className="block text-xs text-ink-500 mt-0.5">{sub}</span>
      </span>
      <ChevronRight className="w-4 h-4 text-ink-500 rtl-mirror" aria-hidden />
    </Link>
  )
}

function HubButton({ icon, title, sub, onClick }: { icon: React.ReactNode; title: string; sub: string; onClick: () => void }) {
  return (
    <button type="button" onClick={onClick} className="w-full flex items-center gap-3.5 py-3.5 text-start active:opacity-70">
      <span className="w-10 h-10 rounded-xl text-brand flex items-center justify-center shrink-0 bg-surface-tint-1" aria-hidden>{icon}</span>
      <span className="flex-1 min-w-0">
        <span className="block text-[15px] font-semibold text-ink-900">{title}</span>
        <span className="block text-xs text-ink-500 mt-0.5 truncate">{sub}</span>
      </span>
      <ChevronRight className="w-4 h-4 text-ink-500 rtl-mirror" aria-hidden />
    </button>
  )
}
