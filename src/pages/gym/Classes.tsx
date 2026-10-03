import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Calendar, CalendarDays, CalendarPlus, CalendarX, ChevronDown, MoreHorizontal, Phone, UserPlus, Users } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { ConfirmModal } from '../../components/ConfirmModal'
import { Sheet, SheetAction, StatTile, Stepper } from '../../components/CoachUI'
import { Button } from '../../components/Button'
import { SelectField } from '../../components/Fields'
import { BookingStatusBadge } from '../../components/BookingStatusBadge'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import { gymsApi } from '../../api/gyms'
import type { ClassRegistrantResponse } from '../../api/schedules'
import { ClientSearchField, DayFilter, ALL_DAYS } from '../../components/ListFilters'
import { matchesName } from '../../lib/lifecycle'
import { ApiError } from '../../api/client'
import type { ClassScheduleResponse, CoachProfileResponse } from '../../types'
import { ExternalBadge, ExternalClientDialog } from '../../components/ExternalBooking'

// ── helpers ───────────────────────────────────────────────────────────────────

function todayStr()       { return new Date().toISOString().slice(0, 10) }
function currentTimeStr() {
  const n = new Date()
  return `${String(n.getHours()).padStart(2,'0')}:${String(n.getMinutes()).padStart(2,'0')}`
}

// ── Component ─────────────────────────────────────────────────────────────────

export function GymClasses() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [scheduleOpen, setScheduleOpen] = useState(false)
  const [tab, setTab] = useState<'upcoming' | 'completed'>('upcoming')
  // The class whose ⋯ menu is open.
  const [menuFor, setMenuFor] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [error,   setError]   = useState<string | null>(null)
  const { showToast } = useToast()
  const [creating, setCreating] = useState(false)

  const [className,  setClassName]  = useState('')
  const [classDate,  setClassDate]  = useState('')
  const [startTime,  setStartTime]  = useState('')
  const [endTime,    setEndTime]    = useState('')
  const [totalSlots, setTotalSlots] = useState('10')
  const [priceEgp,   setPriceEgp]   = useState('')
  const [coachProfileId, setCoachProfileId] = useState('')

  const [expandedId, setExpandedId] = useState<number | null>(null)
  const [registrantsByClass, setRegistrantsByClass] = useState<Record<number, ClassRegistrantResponse[]>>({})
  const [deactivateId, setDeactivateId] = useState<number | null>(null)
  /* External attendees (phase_bq): the class a place is being added to, and
     the place being corrected or cancelled. */
  const [externalClass, setExternalClass] = useState<ClassScheduleResponse | null>(null)
  const [editingExternal, setEditingExternal] = useState<{ classId: number; r: ClassRegistrantResponse } | null>(null)
  const [cancelExternal, setCancelExternal] = useState<{ classId: number; r: ClassRegistrantResponse } | null>(null)
  const [cancellingExternal, setCancellingExternal] = useState(false)
  const [deactivating, setDeactivating] = useState(false)

  const [editingCapacityId, setEditingCapacityId] = useState<number | null>(null)
  const [capacityInput, setCapacityInput] = useState('')
  const [savingCapacity, setSavingCapacity] = useState(false)

  const [classQuery, setClassQuery] = useState('')
  const [classDay, setClassDay] = useState<string>(ALL_DAYS)
  const [completedQuery, setCompletedQuery] = useState('')
  const [completedDay, setCompletedDay] = useState<string>(ALL_DAYS)

  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [autoAssignCoaches, setAutoAssignCoaches] = useState(true)
  const [assigningId, setAssigningId] = useState<number | null>(null)
  const [completed, setCompleted] = useState<ClassScheduleResponse[]>([])

  async function handleAssignCoach(classScheduleId: number, coachId: number | null) {
    if (!profileId) return
    setAssigningId(classScheduleId)
    try {
      const updated = await schedulesApi.assignCoach(profileId, classScheduleId, coachId)
      setClasses(prev => prev.map(c => (c.id === classScheduleId ? updated : c)))
      showToast(t(coachId ? 'gym.classes.coachAssigned' : 'gym.classes.coachUnassigned'))
    } catch (e: any) {
      showToast(e?.message || t('gym.classes.assignFailed'), 'error')
    } finally {
      setAssigningId(null)
    }
  }


  async function toggleRegistrants(classScheduleId: number) {
    if (expandedId === classScheduleId) {
      setExpandedId(null)
      return
    }
    setExpandedId(classScheduleId)
    const regs = await schedulesApi.listRegistrants(classScheduleId)
    setRegistrantsByClass((prev) => ({ ...prev, [classScheduleId]: regs }))
  }

  async function load() {
    if (!profileId) return
    setLoading(true)
    setLoadError(null)
    schedulesApi.listCompleted(profileId).then(setCompleted).catch(() => {})
    schedulesApi.listUpcoming(profileId).then(setClasses)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('coach.myClasses.loadFailed')))
      .finally(() => setLoading(false))
  }

  useEffect(() => { load() }, [profileId, reloadKey])

  /** Mirrors AvailabilityServiceImpl.CANCELLATION_NOTICE_HOURS — the same
   *  window a coach withdrawing a slot is held to. Deactivating inside it is
   *  refused by the server, so the control isn't offered. */
  const CLASS_CANCEL_NOTICE_HOURS = 6

  function isWithinNoticeWindow(c: ClassScheduleResponse) {
    return new Date(`${c.classDate}T${c.startTime}`)
      < new Date(Date.now() + CLASS_CANCEL_NOTICE_HOURS * 60 * 60 * 1000)
  }

  async function handleSaveCapacity(classScheduleId: number) {
    if (!capacityInput) return
    setSavingCapacity(true)
    try {
      const updated = await schedulesApi.updateTotalSlots(classScheduleId, parseInt(capacityInput))
      setClasses(prev => prev.map(c => (c.id === classScheduleId ? updated : c)))
      setEditingCapacityId(null)
      showToast(t('gym.classes.capacityUpdated'))
    } catch (e: any) {
      showToast(e?.message || t('gym.classes.capacityFailed'), 'error')
    } finally {
      setSavingCapacity(false)
    }
  }

  /** Re-reads the class list (its free places) and this class's roster. */
  async function refreshClass(classScheduleId: number) {
    await load()
    const regs = await schedulesApi.listRegistrants(classScheduleId)
    setRegistrantsByClass(prev => ({ ...prev, [classScheduleId]: regs }))
  }

  async function handleAddExternal(req: { clientName: string; clientPhone: string }) {
    if (!profileId || !externalClass) return
    const classId = externalClass.id
    await schedulesApi.addExternalAttendee(profileId, classId, req)
    setExternalClass(null)
    setExpandedId(classId)
    showToast(t('external.added'))
    await refreshClass(classId)
  }

  async function handleEditExternal(req: { clientName: string; clientPhone: string }) {
    if (!profileId || !editingExternal) return
    const { classId, r } = editingExternal
    await schedulesApi.updateExternalAttendee(profileId, classId, r.registrationId, req)
    setEditingExternal(null)
    showToast(t('external.updated'))
    await refreshClass(classId)
  }

  async function handleCancelExternal() {
    if (!profileId || !cancelExternal) return
    const { classId, r } = cancelExternal
    setCancellingExternal(true)
    try {
      await schedulesApi.cancelExternalAttendee(profileId, classId, r.registrationId)
      setCancelExternal(null)
      showToast(t('external.cancelled'))
      await refreshClass(classId)
    } catch (e: any) {
      showToast(e?.message || t('external.cancelFailed'), 'error')
    } finally {
      setCancellingExternal(false)
    }
  }

  async function handleDeactivate() {
    if (!profileId || deactivateId === null) return
    setDeactivating(true)
    try {
      await schedulesApi.deactivate(profileId, deactivateId)
      setDeactivateId(null)
      showToast(t('gym.classes.deactivated'))
      await load()
    } catch (e: any) {
      showToast(e?.message || t('gym.classes.deactivateFailed'), 'error')
    } finally {
      setDeactivating(false)
    }
  }

  useEffect(() => {
    if (!profileId) return
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches).catch(() => {})
    gymsApi.getById(profileId).then(g => setAutoAssignCoaches(g.autoAssignCoaches)).catch(() => {})
  }, [profileId])

  // Minimum time is current time when class is today, otherwise unrestricted
  const isToday    = classDate === todayStr()
  const minTime    = isToday ? currentTimeStr() : '00:00'

  async function handleCreate() {
    if (!profileId || !className || !classDate || !startTime || !endTime) return
    setError(null)

    // Past-time guard: block if class is today and start time has already passed
    if (isToday && startTime <= currentTimeStr()) {
      setError(`Start time must be after the current time (${currentTimeStr()}).`)
      return
    }
    if (endTime <= startTime) {
      setError(t('coach.availability.endAfterStart'))
      return
    }
    if (!autoAssignCoaches && !coachProfileId) {
      setError(t('gym.classes.chooseCoach'))
      return
    }

    setCreating(true)
    try {
      await schedulesApi.createClass(profileId, {
        className,
        classDate,
        startTime,
        endTime,
        totalSlots: parseInt(totalSlots),
        coachProfileId: coachProfileId ? Number(coachProfileId) : null,
        priceEgp: priceEgp ? parseFloat(priceEgp) : 0,
      })
      setClassName(''); setClassDate(''); setStartTime('')
      setEndTime(''); setTotalSlots('10'); setPriceEgp(''); setCoachProfileId('')
      showToast(t('gym.classes.scheduled'))
      setScheduleOpen(false)
      setTab('upcoming')
      await load()
    } catch (e: any) {
      setError(e?.message || t('gym.classes.createFailed'))
    } finally {
      setCreating(false)
    }
  }

  const activeClasses = classes.filter(c => c.isActive !== false)

  /* Rosters back the name search. The page already fetches one on expand;
     this fetches them all up front — upcoming and completed alike — so a
     search can see into every class rather than only the one that happens to
     be open. Searching who attended a class that already ran is the more
     common question of the two. */
  const rosterIds = [...activeClasses, ...completed].map(c => c.id)
  useEffect(() => {
    if (rosterIds.length === 0) return
    let cancelled = false
    Promise.allSettled(rosterIds.map(id =>
      schedulesApi.listRegistrants(id).then(rs => ({ id, rs }))))
      .then(results => {
        if (cancelled) return
        setRegistrantsByClass(prev => {
          const next = { ...prev }
          results.forEach(r => { if (r.status === 'fulfilled') next[r.value.id] = r.value.rs })
          return next
        })
      })
    return () => { cancelled = true }
    // Keyed on the ids rather than the array, which is a fresh object each render.
  }, [rosterIds.join(',')])

  /** A class matches a name search when someone registered on it does. Shared
   *  by the upcoming and completed lists, which each get their own controls —
   *  they're separate collapsibles holding different days and different
   *  people, so one pair of filters across both would narrow the wrong one. */
  function narrow(list: ClassScheduleResponse[], day: string, query: string) {
    return list.filter(c =>
      (day === ALL_DAYS || c.classDate === day)
      && (!query.trim() || (registrantsByClass[c.id] ?? [])
          .filter(r => r.status !== 'CANCELLED')
          .some(r => matchesName(r.clientFullName, query))))
  }

  const classDays = [...new Set(activeClasses.map(c => c.classDate))].sort()
  const shownClasses = narrow(activeClasses, classDay, classQuery)

  const completedDays = [...new Set(completed.map(c => c.classDate))].sort()
  const shownCompleted = narrow(completed, completedDay, completedQuery)

  const fieldCls = 'w-full h-12 px-4 rounded-xl border border-ink-200 bg-surface text-base text-ink-900 placeholder:text-ink-500 outline-none focus:border-border-brand'
  const labelCls = 'text-sm font-medium text-ink-700 mb-1.5 block'
  const menuClass = menuFor ? activeClasses.find(c => c.id === menuFor) ?? null : null

  return (
    <div>
      <TopHeader title={t('nav.classes')} subtitle={t('gym.classes.subtitle')} showBack={false} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">

        {error && <ErrorBanner message={error} />}

        {/* The owner's draft tiles: what is on the timetable, and how full. */}
        <div className="flex gap-3 pt-1 pb-4">
          <StatTile icon={<CalendarDays className="w-5 h-5" />} value={activeClasses.length}
            label={t('bookings.tab.upcoming')} loading={loading} />
          <StatTile tone="amber" icon={<Users className="w-5 h-5" />}
            value={activeClasses.reduce((n, c) => n + c.totalSlots - c.availableSlots, 0)}
            label={t('gym.coachSetup.placesBooked')} loading={loading} />
        </div>

        {/* Scheduling folds into one row until it is wanted; the timetable
            below is what the gym checks every day. */}
        <section className="border-y border-ink-100">
          <button type="button" onClick={() => setScheduleOpen(o => !o)} aria-expanded={scheduleOpen}
            className="w-full flex items-center gap-3 py-3.5 text-start">
            <CalendarPlus className="w-5 h-5 text-brand shrink-0" aria-hidden />
            <span className="flex-1 text-[15px] font-semibold text-ink-900">{t('gym.classes.scheduleTitle')}</span>
            <ChevronDown className={`w-4 h-4 text-ink-500 transition-transform ${scheduleOpen ? 'rotate-180' : ''}`} aria-hidden />
          </button>
          {scheduleOpen && (
            <div className="space-y-4 pb-5 fl-fade-in">
              <div>
                <label htmlFor="class-name" className={labelCls}>{t('gym.classes.className')}</label>
                <input id="class-name" value={className} onChange={e => setClassName(e.target.value)}
                  placeholder={t('gym.classes.classNamePlaceholder')} className={fieldCls} />
              </div>
              <div>
                <label htmlFor="class-date" className={labelCls}>{t('client.classPay.date')}</label>
                <input id="class-date" type="date" value={classDate} onChange={e => {
                    setClassDate(e.target.value)
                    // Clear times when date changes so stale past-times aren't silently kept
                    setStartTime(''); setEndTime('')
                  }}
                  min={todayStr()} className={fieldCls} />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label htmlFor="class-start" className={labelCls}>
                    {t('coach.availability.start')}{isToday && <span className="text-ink-500 font-normal"> {t('coach.availability.afterTime', { time: currentTimeStr() })}</span>}
                  </label>
                  <input id="class-start" type="time" value={startTime} min={minTime}
                    onChange={e => setStartTime(e.target.value)} className={fieldCls} />
                </div>
                <div>
                  <label htmlFor="class-end" className={labelCls}>{t('coach.availability.end')}</label>
                  <input id="class-end" type="time" value={endTime}
                    min={startTime || minTime}
                    onChange={e => setEndTime(e.target.value)} className={fieldCls} />
                </div>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <span className={labelCls}>{t('gym.classes.totalSlots')}</span>
                  <Stepper label={t('gym.classes.totalSlots')} value={parseInt(totalSlots) || 1} min={1} max={500}
                    onChange={n => setTotalSlots(String(n))} />
                </div>
                <div>
                  <label htmlFor="class-price" className={labelCls}>{t('coach.packages.priceEgp')}</label>
                  <div className="flex items-center h-12 px-4 rounded-xl border border-ink-200 bg-surface focus-within:border-border-brand">
                    <span className="text-sm text-ink-500 me-2">EGP</span>
                    <input id="class-price" type="number" min="0" step="0.01" inputMode="decimal" value={priceEgp}
                      onChange={e => setPriceEgp(e.target.value)} placeholder="0.00"
                      className="flex-1 min-w-0 bg-transparent text-base font-semibold text-ink-900 outline-none tabular-nums" />
                  </div>
                </div>
              </div>
              {/* Shown either way. Auto-assign is a fallback for when the gym
                  doesn't care who runs it — not a reason to take the choice
                  away, which left gyms on auto-assign with no way to name a
                  coach at scheduling time at all. Whoever is picked is notified
                  and has to accept, exactly as a later reassignment does. */}
              <SelectField label={t('gym.assignments.coach')} required={!autoAssignCoaches} value={coachProfileId}
                onChange={e => setCoachProfileId(e.target.value)}>
                <option value="">
                  {t(autoAssignCoaches ? 'gym.classes.autoAssign' : 'gym.classes.chooseCoachOption')}
                </option>
                {coaches.map(c => <option key={c.id} value={c.id}>{c.fullName}</option>)}
              </SelectField>
              <Button fullWidth
                disabled={creating || !className || !classDate || !startTime || !endTime
                  || (!autoAssignCoaches && !coachProfileId)}
                onClick={handleCreate}>
                {creating ? t('gym.classes.scheduling') : t('gym.classes.scheduleClass')}
              </Button>
            </div>
          )}
        </section>

        {/* Upcoming | Completed as the client's and coach's booking screens
            draw it (owner, 2026-10-03): two pills, the chosen one filled. */}
        <div className="mt-5 flex gap-2" role="tablist">
          {(['upcoming', 'completed'] as const).map(v => {
            const count = v === 'upcoming' ? activeClasses.length : completed.length
            return (
              <button key={v} type="button" role="tab" aria-selected={tab === v} onClick={() => setTab(v)}
                className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                  tab === v ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
                }`}>
                {t(`bookings.tab.${v}`)}{count ? ` (${count})` : ''}
              </button>
            )
          })}
        </div>

        {/* Upcoming classes — deactivated classes are dropped entirely,
            not just greyed out; their history still lives on the class
            itself for registrants, just not surfaced in this list. */}
        {tab === 'upcoming' && (
          <section className="pt-3">
            {activeClasses.length > 0 && (
              <div className="space-y-2 mb-1">
                <ClientSearchField value={classQuery} onChange={setClassQuery} />
                {classDays.length > 0 && (
                  <DayFilter value={classDay} onChange={setClassDay} days={classDays} />
                )}
              </div>
            )}

            {loading ? <SkeletonList rows={3} /> : activeClasses.length === 0 ? (
              <EmptyState icon={<Calendar className="w-6 h-6 text-brand" />} title={t('gym.classes.noneScheduled')}
                description={t('gym.home.noClassesHint')}
                action={{ label: t('gym.attendance.scheduleClass'), onClick: () => setScheduleOpen(true) }} />
            ) : shownClasses.length === 0 ? (
              <EmptyState icon={<Calendar className="w-6 h-6 text-brand" />} title={t('filters.noMatches')} />
            ) : (
              <ul>
                {shownClasses.map(c => {
                  const taken = c.totalSlots - c.availableSlots
                  const price = c.priceEgp != null ? parseFloat(String(c.priceEgp)) : 0
                  return (
                    <li key={c.id} className="py-4 border-b border-ink-100 last:border-0">
                      <div className="flex items-start gap-4">
                        <span className="w-[60px] shrink-0">
                          <span className="block text-sm font-bold text-ink-900 tabular-nums">{String(c.startTime).slice(0, 5)}</span>
                          <span className="block text-[11px] text-ink-500">
                            {fmt.date(`${c.classDate}T00:00`, { weekday: 'short', day: 'numeric', month: 'short' })}
                          </span>
                        </span>
                        <div className="flex-1 min-w-0">
                          <p className="font-semibold text-ink-900 leading-snug">{c.className}</p>
                          <p className="text-xs text-ink-500 mt-0.5 tabular-nums">
                            {String(c.startTime).slice(0, 5)} – {String(c.endTime).slice(0, 5)}
                            {price > 0 && <> · <bdi>{fmt.egp(price)}</bdi></>}
                          </p>
                          {/* FitLink and external places share the one count;
                              the free figure is what clients see. */}
                          <p className="text-xs mt-0.5">
                            <span className={`font-semibold tabular-nums ${c.availableSlots > 0 ? 'text-brand' : 'text-amber-700'}`}>
                              {t('gym.home.classFull', { taken, total: c.totalSlots })}
                            </span>
                            <span className="text-ink-500"> · {t('gym.classes.freeCount', { count: c.availableSlots })}</span>
                          </p>
                        </div>
                        <button type="button" onClick={() => setMenuFor(c.id)} aria-label={t('coachUi.more')}
                          className="w-10 h-10 -mt-2 -me-2 shrink-0 flex items-center justify-center text-ink-500 rounded-full active:bg-ink-100">
                          <MoreHorizontal className="w-5 h-5" aria-hidden />
                        </button>
                      </div>

                      {editingCapacityId === c.id && (
                        <div className="flex items-center gap-2 mt-3 ps-[76px] flex-wrap">
                          {/* Never below 1: the server refuses 0, which used to be a 500. */}
                          <input type="number" min={Math.max(1, taken)} value={capacityInput}
                            aria-label={t('gym.classes.totalSlots')} aria-describedby={`capacity-hint-${c.id}`}
                            onChange={e => setCapacityInput(e.target.value)}
                            className="w-20 h-10 px-3 rounded-xl border border-ink-200 bg-surface text-base outline-none focus:border-border-brand" />
                          <span id={`capacity-hint-${c.id}`} className="text-xs text-ink-500">
                            {t('gym.classes.capacityHint', { registered: taken })}
                          </span>
                          <span className="ms-auto flex gap-3">
                            <button disabled={savingCapacity} onClick={() => handleSaveCapacity(c.id)}
                              className="h-9 text-sm text-brand font-semibold">
                              {savingCapacity ? t('common.saving') : t('common.save')}
                            </button>
                            <button onClick={() => setEditingCapacityId(null)}
                              className="h-9 text-sm text-ink-500 font-medium">
                              {t('common.cancel')}
                            </button>
                          </span>
                        </div>
                      )}

                      {/* Coach — reassigning returns the class to PENDING, so
                          the new coach accepts for themselves. */}
                      <div className="ps-[76px] mt-2">
                        <label className="relative flex items-center gap-1.5 h-9 text-sm">
                          <span className="text-ink-500">{t('gym.assignments.coach')}:</span>
                          <span className={`font-semibold truncate ${c.coachProfileId ? 'text-ink-900' : 'text-ink-500'}`}>
                            {c.coachFullName ?? t('gym.classes.unassigned')}
                          </span>
                          <ChevronDown className="w-3.5 h-3.5 text-ink-500 shrink-0" aria-hidden />
                          <select
                            value={c.coachProfileId ?? ''}
                            disabled={assigningId === c.id}
                            aria-label={t('gym.classes.assignCoach')}
                            onChange={e => handleAssignCoach(c.id, e.target.value ? Number(e.target.value) : null)}
                            className="absolute inset-0 w-full h-full opacity-0 cursor-pointer disabled:cursor-wait">
                            <option value="">{t('gym.classes.unassigned')}</option>
                            {coaches.map(gc => (
                              <option key={gc.id} value={gc.id}>{gc.fullName}</option>
                            ))}
                          </select>
                        </label>
                        {/* Its coach was suspended (owner decision 2026-09-19):
                            hidden from clients until a coach is assigned. */}
                        {c.needsNewCoach && (
                          <p className="text-xs font-medium text-amber-700 border-s-[3px] border-amber-500 ps-2 mt-1">
                            {t('gym.classes.needsNewCoach')}
                          </p>
                        )}
                        {/* The server cancels a class still without a coach two
                            hours before it starts (owner, 2026-09-24); say so
                            while there is time to assign one. */}
                        {c.coachProfileId == null && c.isActive !== false && (
                          <p className="text-xs text-amber-700 border-s-[3px] border-amber-500 ps-2 mt-1">{t('gym.classes.noCoachWarning')}</p>
                        )}
                        <button onClick={() => toggleRegistrants(c.id)}
                          className="h-9 mt-1 text-sm text-brand font-semibold">
                          {t(expandedId === c.id ? 'gym.classes.hideRegistrants' : 'gym.classes.viewRegistrants')}
                        </button>
                      </div>

                      {expandedId === c.id && (
                        <div className="ms-[76px] mt-1 ps-3 border-s-2 border-border-brand-subtle fl-fade-in">
                          {(registrantsByClass[c.id] ?? []).length === 0 ? (
                            <p className="text-xs text-ink-500 py-1">{t('gym.classes.noRegistrants')}</p>
                          ) : (
                            registrantsByClass[c.id].map((r) => (
                              <div key={r.registrationId} className="py-2 border-b border-ink-100 last:border-0">
                                <div className="flex justify-between items-center gap-2">
                                  <div className="min-w-0">
                                    <p className="text-sm font-semibold text-ink-900">
                                      {r.clientFullName}
                                      {r.bookingSource === 'EXTERNAL' && <span className="ms-2"><ExternalBadge /></span>}
                                    </p>
                                    {r.clientPhoneNumber && (
                                      <a href={`tel:${r.clientPhoneNumber}`}
                                        className="text-xs text-brand font-medium inline-flex items-center gap-1">
                                        <Phone className="w-3.5 h-3.5" aria-hidden /> {r.clientPhoneNumber}
                                      </a>
                                    )}
                                  </div>
                                  <BookingStatusBadge status={r.lifecycleStatus} />
                                </div>
                                {/* A place still to come shows the phone above, not
                                    the profile: that opens once the client attended
                                    (owner, 2026-09-18), so follow the server's answer. */}
                                {r.status !== 'CANCELLED' && r.clientProfileReachable && (
                                  <Link to={`/gym/clients/${r.clientProfileId}/profile`}
                                    className="text-xs text-brand font-semibold mt-1 inline-block">
                                    {t('coach.clients.viewProfile')}
                                  </Link>
                                )}
                                {/* The gym's own entry: correct it, or free the place
                                    at any time — no refund or fee, nothing was paid
                                    through FitLink. */}
                                {r.bookingSource === 'EXTERNAL' && r.status === 'REGISTERED' && (
                                  <div className="mt-1">
                                    <p className="text-[11px] text-ink-500">
                                      {t('external.payment')}: {t('external.paymentNotApplicable')}
                                    </p>
                                    <div className="flex items-center gap-4 mt-1">
                                      <button onClick={() => setEditingExternal({ classId: c.id, r })}
                                        className="h-8 text-xs text-brand font-semibold">
                                        {t('external.edit')}
                                      </button>
                                      <button onClick={() => setCancelExternal({ classId: c.id, r })}
                                        className="h-8 text-xs text-red-600 font-semibold">
                                        {t('external.cancel')}
                                      </button>
                                    </div>
                                  </div>
                                )}
                              </div>
                            ))
                          )}
                        </div>
                      )}
                    </li>
                  )
                })}
              </ul>
            )}
          </section>
        )}

        {/* Classes already run. Kept out of the upcoming list so "Classes"
            means what is still to come, and history stays a tab away. */}
        {tab === 'completed' && (
          <section className="pt-3">
            {completed.length === 0 ? (
              <EmptyState icon={<Calendar className="w-6 h-6 text-brand" />} title={t('gym.classes.noneCompleted')} />
            ) : (
              <>
                <div className="space-y-2 mb-1">
                  <ClientSearchField value={completedQuery} onChange={setCompletedQuery} />
                  {completedDays.length > 0 && (
                    <DayFilter value={completedDay} onChange={setCompletedDay} days={completedDays} />
                  )}
                </div>
                {shownCompleted.length === 0 ? (
                  <p className="text-sm text-ink-500 py-4">{t('filters.noMatches')}</p>
                ) : (
                  <ul>
                    {shownCompleted.map(c => {
                      const price = c.priceEgp != null ? parseFloat(String(c.priceEgp)) : 0
                      return (
                        <li key={c.id} className="py-3.5 border-b border-ink-100 last:border-0">
                          <div className="flex items-start gap-4">
                            <span className="w-[60px] shrink-0">
                              <span className="block text-sm font-bold text-ink-900 tabular-nums">{String(c.startTime).slice(0, 5)}</span>
                              <span className="block text-[11px] text-ink-500">
                                {fmt.date(`${c.classDate}T00:00`, { weekday: 'short', day: 'numeric', month: 'short' })}
                              </span>
                            </span>
                            <div className="flex-1 min-w-0">
                              <p className="font-semibold text-ink-900 leading-snug">{c.className}</p>
                              <p className="text-xs text-ink-500 mt-0.5">
                                {c.coachFullName ? t('gym.classes.coachNamed', { name: c.coachFullName }) : t('gym.classes.unassigned')}
                                {price > 0 && <> · <bdi>{fmt.egp(price)}</bdi></>}
                              </p>
                              <button onClick={() => toggleRegistrants(c.id)}
                                className="h-8 mt-0.5 text-sm text-brand font-semibold">
                                {t(expandedId === c.id ? 'gym.classes.hideAttendees' : 'gym.classes.viewAttendees')}
                              </button>
                              {expandedId === c.id && (
                                <div className="ps-3 border-s-2 border-border-brand-subtle space-y-1 py-1 fl-fade-in">
                                  {(registrantsByClass[c.id] ?? []).length === 0 ? (
                                    <p className="text-xs text-ink-500">{t('gym.classes.nobodyRegistered')}</p>
                                  ) : (
                                    (registrantsByClass[c.id] ?? []).map(r => (
                                      <p key={r.registrationId} className="text-sm text-ink-700">
                                        {r.clientFullName}
                                        {r.bookingSource === 'EXTERNAL' && <span className="ms-2"><ExternalBadge /></span>}
                                      </p>
                                    ))
                                  )}
                                </div>
                              )}
                            </div>
                          </div>
                        </li>
                      )
                    })}
                  </ul>
                )}
              </>
            )}
          </section>
        )}
      </div>

      {/* The class's less frequent actions. Deactivate is last and only offered
          outside the notice window the server enforces. */}
      {menuClass && (
        <Sheet label={menuClass.className} onClose={() => setMenuFor(null)}>
          <p className="text-base font-bold text-ink-900 mb-1 truncate">{menuClass.className}</p>
          {new Date(`${menuClass.classDate}T${menuClass.startTime}`) > new Date() && (
            <SheetAction icon={<Users className="w-5 h-5" />} label={t('gym.classes.editCapacity')}
              onClick={() => { setEditingCapacityId(menuClass.id); setCapacityInput(String(menuClass.totalSlots)); setMenuFor(null) }} />
          )}
          {menuClass.availableSlots > 0 && new Date(`${menuClass.classDate}T${menuClass.endTime}`) > new Date() && (
            <SheetAction icon={<UserPlus className="w-5 h-5" />} label={t('external.add')}
              onClick={() => { setExternalClass(menuClass); setMenuFor(null) }} />
          )}
          {!isWithinNoticeWindow(menuClass) ? (
            <SheetAction danger icon={<CalendarX className="w-5 h-5" />} label={t('coach.packages.deactivate')}
              onClick={() => { setDeactivateId(menuClass.id); setMenuFor(null) }} />
          ) : (
            <p className="text-xs text-ink-500 py-3">{t('gym.classes.deactivateLocked', { hours: CLASS_CANCEL_NOTICE_HOURS })}</p>
          )}
        </Sheet>
      )}

      <ConfirmModal
        open={deactivateId !== null}
        title={t('gym.classes.deactivateTitle')}
        message={t('gym.classes.deactivateBody')}
        confirmLabel={deactivating ? t('gym.classes.deactivating') : t('coach.packages.deactivate')}
        cancelLabel={t('gym.classes.keepClass')}
        destructive
        busy={deactivating}
        onCancel={() => setDeactivateId(null)}
        onConfirm={handleDeactivate}
      />

      {externalClass && (
        <ExternalClientDialog
          title={`${t('external.add')} · ${externalClass.className}`}
          submitLabel={t('external.confirm')}
          onSubmit={handleAddExternal}
          onClose={() => setExternalClass(null)} />
      )}
      {editingExternal && (
        <ExternalClientDialog
          title={t('external.edit')}
          submitLabel={t('common.save')}
          initial={{ clientName: editingExternal.r.clientFullName,
                     clientPhone: editingExternal.r.clientPhoneNumber ?? '' }}
          onSubmit={handleEditExternal}
          onClose={() => setEditingExternal(null)} />
      )}
      {cancelExternal && (
        <Dialog alert label={t('external.cancelTitle')}
          onClose={cancellingExternal ? undefined : () => setCancelExternal(null)}
          className="fixed inset-0 bg-black/50 flex items-center justify-center z-[60] px-4">
          <div className="bg-surface rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">{t('external.cancelTitle')}</p>
            <p className="text-sm text-ink-700 mb-1">{cancelExternal.r.clientFullName}</p>
            <p className="text-sm text-ink-500 mb-4">{t('external.cancelBody')}</p>
            <div className="flex gap-3">
              <button
                className="flex-1 h-11 rounded-pill border border-ink-200 text-ink-700 text-sm font-semibold"
                onClick={() => setCancelExternal(null)}>
                {t('external.keep')}
              </button>
              <button
                className="flex-1 h-11 rounded-pill bg-danger-fill text-white text-sm font-semibold disabled:opacity-60"
                disabled={cancellingExternal} onClick={handleCancelExternal}>
                {cancellingExternal ? t('coach.availability.cancelling') : t('external.cancel')}
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}
