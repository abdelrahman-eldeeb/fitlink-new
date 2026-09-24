import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { ChevronRight } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { CollapsibleSection } from '../../components/CollapsibleSection'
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

/** Kept in step with AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS. */
const SLOT_CANCEL_NOTICE_HOURS = 6

export function CoachAvailability() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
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
  const upcomingDates = [...new Set(slots.map(s => String(s.slotDate)))].sort()
  useEffect(() => {
    if (upcomingDates.length === 0) { setUpcomingDate(''); return }
    if (!upcomingDates.includes(upcomingDate)) setUpcomingDate(upcomingDates[0])
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [slots])
  const slotsForUpcomingDate = slots
    .filter(s => String(s.slotDate) === upcomingDate)
    .filter(s => modeFilter === '' || s.deliveryMode === modeFilter)
    .sort((a, b) => a.startTime.localeCompare(b.startTime))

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

  async function handleSavePricing() {
    if (!profileId) return
    setSavingPrices(true)
    try {
      const entries = sessionTypes
        .filter(t => !(gymAffiliated && isIndividualSessionType(t.name)))
        .filter(t => prices[t.id] && parseFloat(prices[t.id]) > 0)
        .map(t => ({ sessionTypeId: t.id, priceEgp: parseFloat(prices[t.id]) }))
      await sessionTypesApi.saveCoachPricing(profileId, entries)
      showToast(t('coach.availability.pricingSaved'))
    } catch (e: any) { setError(e?.message || t('coach.availability.pricingSaveFailed')) }
    finally { setSavingPrices(false) }
  }

  return (
    <div>
      <TopHeader title={t('coach.availability.title')} showBack={false} />
      <div className="px-5 space-y-4 pb-8">

        {error && <ErrorBanner message={error} />}
        <InPersonPausedNotice />

        {/* Packages had a route but no link anywhere, so a coach could set
            per-session prices and never find the page where they sell blocks
            of sessions. Shaped like the CollapsibleSection headers around it —
            a chevron pointing right rather than down, since it navigates
            instead of expanding. */}
        <Link to="/coach/packages" className="block">
          <Card padded={false} className="overflow-hidden">
            <div className="w-full flex items-center justify-between px-4 py-3.5">
              <span className="font-semibold text-ink-900">{t('coach.availability.packages')}</span>
              <ChevronRight className="w-4 h-4 text-ink-400 rtl-mirror" />
            </div>
          </Card>
        </Link>

        {/* Session Pricing */}
        {sessionTypes.length > 0 && (
          <CollapsibleSection title={t('coach.availability.sessionPricing')}>
            <p className="text-xs text-ink-500 mb-3 pt-3">
              {t('coach.availability.pricingHint')}
            </p>
            <div className="space-y-3">
                {/* `st`, not `t` — the loop variable used to shadow the
                    translator that this block now needs. */}
                {sessionTypes.map(st => {
                  const gymSet = gymAffiliated && isIndividualSessionType(st.name)
                  return (
                    <div key={st.id} className="flex items-center gap-3">
                      <span className="text-sm text-ink-700 flex-1">
                        {st.name}
                        {gymSet && <span className="block text-xs text-ink-400">{t('coach.availability.setByGym')}</span>}
                      </span>
                      {gymSet ? (
                        <span className="text-sm font-medium text-ink-500">
                          {prices[st.id] ? fmt.egpWhole(Number(prices[st.id])) : t('coach.availability.notSetYet')}
                        </span>
                      ) : (
                        <>
                          <span className="text-xs text-ink-400">{t('coach.availability.currencyPrefix')}</span>
                          <input type="number" min="0" step="0.01"
                            value={prices[st.id] ?? ''}
                            onChange={e => setPrices(p => ({ ...p, [st.id]: e.target.value }))}
                            placeholder="0.00"
                            className="w-24 h-9 px-2 text-end rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                        </>
                      )}
                    </div>
                  )
                })}
              </div>
            <Button fullWidth className="mt-4" loading={savingPrices} onClick={handleSavePricing}>
              {savingPrices ? t('common.saving') : t('coach.availability.savePricing')}
            </Button>
          </CollapsibleSection>
        )}

        {/* Weekly working hours — the normal way to publish availability. The
            single-slot form below is for one-off additions. */}
        {profileId && (
          <CollapsibleSection title={t('coach.availability.weeklyHours')}>
            <WorkingHoursEditor
              coachProfileId={profileId}
              onlineOnly={gymAffiliated}
              onSaved={loadAll}
            />
          </CollapsibleSection>
        )}

        {/* Add Slot */}
        <CollapsibleSection title={t('coach.availability.addOneOff')}>
          <div className="space-y-3 pt-3">
              <div>
                <label className="text-xs font-medium text-ink-700 mb-1 block">{t('client.classPay.date')}</label>
                <input type="date" value={slotDate}
                  onChange={e => { setSlotDate(e.target.value); setStartTime(''); setEndTime('') }}
                  min={todayStr()}
                  className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">
                    {t('coach.availability.start')}{isToday && <span className="text-ink-400"> {t('coach.availability.afterTime', { time: currentTimeStr() })}</span>}
                  </label>
                  <input type="time" value={startTime} min={minTime}
                    onChange={e => setStartTime(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                </div>
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">{t('coach.availability.end')}</label>
                  <input type="time" value={endTime}
                    min={startTime || minTime}
                    onChange={e => setEndTime(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                </div>
              </div>
              {/* An independent coach runs their own diary, so they choose the
                  mode per slot. A gym-affiliated coach only adds online here —
                  their in-person hours are generated by the gym. */}
              {gymAffiliated ? (
                <p className="text-xs text-ink-500 bg-ink-50 rounded-xl px-3 py-2">
                  {t('coach.availability.onlineOnlyNote')}
                </p>
              ) : (
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">{t('coach.availability.delivered')}</label>
                  <div className="flex gap-2">
                    {([
                      { v: 'IN_PERSON', label: t('deliveryMode.inPerson') },
                      { v: 'ONLINE', label: t('deliveryMode.online') },
                    ] as const).map(o => (
                      <button key={o.v} type="button"
                        onClick={() => setDeliveryMode(o.v)}
                        className={`flex-1 h-10 rounded-pill text-xs font-semibold border transition-colors ${
                          deliveryMode === o.v
                            ? 'bg-brand-fill text-on-fill border-border-brand'
                            : 'border-ink-300 text-ink-700'
                        }`}>
                        {o.label}
                      </button>
                    ))}
                  </div>
                </div>
              )}

              <div>
                <label className="text-xs font-medium text-ink-700 mb-1 block">
                  {t('workingHours.clientsPerSlot')}
                </label>
                <input type="number" min={1} value={slotMaxClients}
                  onChange={e => setSlotMaxClients(e.target.value)}
                  className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
              </div>

            <Button fullWidth disabled={addingSlot || !slotDate || !startTime || !endTime}
              onClick={handleAddSlot}>
              {addingSlot ? t('coach.availability.adding') : t('coach.availability.addSlot')}
            </Button>
          </div>
        </CollapsibleSection>

        {/* Upcoming Slots — pick a date, then see the times generated for it */}
        <CollapsibleSection title={t('coach.availability.upcomingSlots')}>
          <div className="pt-3">
          {loading ? <SkeletonList rows={3} /> : slots.length === 0 ? (
            <p className="text-sm text-ink-500">{t('coach.availability.noSlots')}</p>
          ) : (
            <>
              <div className="flex gap-2 mb-3">
                <select
                  value={upcomingDate}
                  onChange={e => setUpcomingDate(e.target.value)}
                  className="flex-1 min-w-0 h-10 px-3 rounded-xl border border-ink-200 text-sm bg-surface outline-none focus:border-border-brand"
                >
                  {upcomingDates.map(d => (
                    <option key={d} value={d}>
                      {fmt.date(d, {
                        weekday: 'long', month: 'short', day: 'numeric',
                      })}
                    </option>
                  ))}
                </select>

                {/* Check a day's slots by kind. A coach working both ways on one
                    day otherwise has to read the badge on every row. */}
                <select
                  value={modeFilter}
                  onChange={e => setModeFilter(e.target.value as '' | 'IN_PERSON' | 'ONLINE')}
                  className="h-10 px-2 rounded-xl border border-ink-200 text-sm bg-surface outline-none focus:border-border-brand flex-shrink-0"
                >
                  <option value="">{t('common.all')}</option>
                  <option value="IN_PERSON">{t('deliveryMode.inPerson')}</option>
                  <option value="ONLINE">{t('deliveryMode.online')}</option>
                </select>
              </div>

              {slotsForUpcomingDate.length === 0 && (
                <p className="text-sm text-ink-500 mb-2">
                  {t(modeFilter === 'ONLINE' ? 'coach.availability.noOnlineToday' : 'coach.availability.noInPersonToday')}
                </p>
              )}

              <div className="space-y-2">
                {slotsForUpcomingDate.map(s => {
                  const cancellable = isSlotCancellable(s)
                  const free = Math.max(0, s.maxClients - s.bookedCount)
                  const ended = new Date(`${s.slotDate}T${s.endTime}`) <= new Date()
                  return (
                    <Card key={s.id} className="py-3">
                      <div className="flex justify-between items-center gap-2">
                        <p className="text-sm font-medium text-ink-900">
                          {s.startTime.slice(0,5)} – {s.endTime.slice(0,5)}
                        </p>
                        <div className="flex items-center gap-1.5 flex-shrink-0">
                          {/* Which kind of session this slot is — a coach with
                              both schedules can't tell them apart otherwise. */}
                          <span className={`text-[11px] font-medium px-2 py-1 rounded-full ${
                            s.deliveryMode === 'ONLINE'
                              ? 'text-brand bg-surface-tint-1'
                              : 'text-ink-600 bg-ink-100'
                          }`}>
                            {t(s.deliveryMode === 'ONLINE' ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
                          </span>
                          {/* Seats taken out of seats offered, rather than a bare
                              "Open" that says nothing about how full it is. */}
                          <span className={`text-xs font-semibold px-2 py-1 rounded-full ${
                            s.bookedCount >= s.maxClients
                              ? 'text-amber-700 bg-amber-50'
                              : 'text-brand bg-surface-tint-1'
                          }`}>
                            {s.bookedCount}/{s.maxClients}
                          </span>
                        </div>
                      </div>

                      {/* FitLink and external bookings take seats from the one
                          count, so this is what a client sees too. */}
                      <p className="text-xs text-ink-500 mt-1">
                        {t('external.capacity', { total: s.maxClients, taken: s.bookedCount, free })}
                      </p>
                      {free > 0 && !ended && (
                        <button onClick={() => setExternalSlot(s)}
                          className="text-xs font-semibold text-brand mt-2 me-4 inline-block">
                          + {t('external.add')}
                        </button>
                      )}

                      {/* Only worth offering when somebody is actually in it. */}
                      {s.bookedCount > 0 && (
                        <Link
                          to={`/coach/bookings?slotId=${s.id}`}
                          className="text-xs font-semibold text-brand mt-2 me-4 inline-block">
                          {t('coach.availability.viewBookings', { count: s.bookedCount })}
                        </Link>
                      )}
                      {cancellable ? (
                        <button
                          disabled={cancellingId === s.id}
                          onClick={() => handleCancelSlot(s.id)}
                          className="text-xs font-semibold text-red-600 mt-2 disabled:opacity-60">
                          {cancellingId === s.id ? t('coach.availability.cancelling') : t('coach.availability.cancelSlot')}
                        </button>
                      ) : (
                        <p className="text-[11px] text-ink-400 mt-2">
                          Cancellation closed — within {SLOT_CANCEL_NOTICE_HOURS}h of the start time.
                        </p>
                      )}
                    </Card>
                  )
                })}
              </div>
            </>
          )}
          </div>
        </CollapsibleSection>
      </div>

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
