import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Calendar, Phone, Pencil } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { SelectField } from '../../components/Fields'
import { Badge, StatusBadge } from '../../components/Badge'
import { BookingStatusBadge } from '../../components/BookingStatusBadge'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { CollapsibleSection } from '../../components/CollapsibleSection'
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

  return (
    <div>
      <TopHeader title={t('nav.classes')} showBack={false} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-6 pb-8">

        {error && <ErrorBanner message={error} />}

        {/* Create class form */}
        <CollapsibleSection title={t('gym.classes.scheduleTitle')} open={scheduleOpen} onOpenChange={setScheduleOpen}>
          <Card className="mt-3">
            <div className="space-y-3">
              <div>
                <label htmlFor="class-name" className="text-xs font-medium text-ink-700 mb-1 block">{t('gym.classes.className')}</label>
                <input id="class-name" value={className} onChange={e => setClassName(e.target.value)}
                  placeholder={t('gym.classes.classNamePlaceholder')}
                  className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
              </div>
              <div>
                <label htmlFor="class-date" className="text-xs font-medium text-ink-700 mb-1 block">{t('client.classPay.date')}</label>
                <input id="class-date" type="date" value={classDate} onChange={e => {
                    setClassDate(e.target.value)
                    // Clear times when date changes so stale past-times aren't silently kept
                    setStartTime(''); setEndTime('')
                  }}
                  min={todayStr()}
                  className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label htmlFor="class-start" className="text-xs font-medium text-ink-700 mb-1 block">
                    {t('coach.availability.start')}{isToday && <span className="text-ink-400"> {t('coach.availability.afterTime', { time: currentTimeStr() })}</span>}
                  </label>
                  <input id="class-start" type="time" value={startTime} min={minTime}
                    onChange={e => setStartTime(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                </div>
                <div>
                  <label htmlFor="class-end" className="text-xs font-medium text-ink-700 mb-1 block">{t('coach.availability.end')}</label>
                  <input id="class-end" type="time" value={endTime}
                    min={startTime || minTime}
                    onChange={e => setEndTime(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                </div>
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label htmlFor="class-slots" className="text-xs font-medium text-ink-700 mb-1 block">{t('gym.classes.totalSlots')}</label>
                  <input id="class-slots" type="number" min="1" value={totalSlots} onChange={e => setTotalSlots(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                </div>
                <div>
                  <label htmlFor="class-price" className="text-xs font-medium text-ink-700 mb-1 block">{t('coach.packages.priceEgp')}</label>
                  <input id="class-price" type="number" min="0" step="0.01" value={priceEgp}
                    onChange={e => setPriceEgp(e.target.value)} placeholder="0.00"
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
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
          </Card>
        </CollapsibleSection>

        {/* Upcoming classes — deactivated classes are dropped entirely,
            not just greyed out; their history still lives on the class
            itself for registrants, just not surfaced in this list. */}
        <CollapsibleSection title={t('gym.classes.upcoming')}>
          <div className="pt-3">
          {activeClasses.length > 0 && (
            <div className="space-y-2 mb-3">
              <ClientSearchField value={classQuery} onChange={setClassQuery} />
              {classDays.length > 0 && (
                <DayFilter value={classDay} onChange={setClassDay} days={classDays} />
              )}
            </div>
          )}

          {loading ? <SkeletonList rows={3} /> : activeClasses.length === 0 ? (
            <EmptyState icon={<Calendar className="w-6 h-6 text-brand" />} title={t('gym.classes.noneScheduled')}
              action={{ label: t('gym.attendance.scheduleClass'), onClick: () => setScheduleOpen(true) }} />
          ) : shownClasses.length === 0 ? (
            <EmptyState icon={<Calendar className="w-6 h-6 text-brand" />} title={t('filters.noMatches')} />
          ) : (
            <div className="space-y-2">
              {shownClasses.map(c => (
                <Card key={c.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{c.className}</p>
                    <div className="flex items-center gap-1.5">
                      <Badge tone={c.availableSlots > 0 ? 'teal' : 'amber'}>
                        {t('gym.classes.slotsOpen', { available: c.availableSlots, total: c.totalSlots })}
                      </Badge>
                      {new Date(`${c.classDate}T${c.startTime}`) > new Date() && (
                        <button
                          onClick={() => { setEditingCapacityId(c.id); setCapacityInput(String(c.totalSlots)) }}
                          className="p-1 text-ink-400 hover:text-brand" aria-label={t('gym.classes.editCapacity')}>
                          <Pencil className="w-3.5 h-3.5" />
                        </button>
                      )}
                    </div>
                  </div>

                  {editingCapacityId === c.id && (
                    <div className="flex items-center gap-2 mt-2 mb-1">
                      {/* Never below 1: the server refuses 0, which used to be a 500. */}
                      <input type="number" min={Math.max(1, c.totalSlots - c.availableSlots)} value={capacityInput}
                        aria-label={t('gym.classes.totalSlots')} aria-describedby={`capacity-hint-${c.id}`}
                        onChange={e => setCapacityInput(e.target.value)}
                        className="w-20 h-9 px-2 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                      <span id={`capacity-hint-${c.id}`} className="text-xs text-ink-400">
                        {t('gym.classes.capacityHint', { registered: c.totalSlots - c.availableSlots })}
                      </span>
                      <button disabled={savingCapacity} onClick={() => handleSaveCapacity(c.id)}
                        className="text-xs text-brand font-semibold ms-auto">
                        {savingCapacity ? t('common.saving') : t('common.save')}
                      </button>
                      <button onClick={() => setEditingCapacityId(null)}
                        className="text-xs text-ink-500 font-medium">
                        {t('common.cancel')}
                      </button>
                    </div>
                  )}
                  <p className="text-sm text-ink-500">
                    {fmt.date(c.classDate, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    })}
                    {' · '}{String(c.startTime).slice(0,5)} – {String(c.endTime).slice(0,5)}
                  </p>
                  {c.coachFullName && (
                    <p className="text-xs text-ink-500">{t('gym.classes.coachNamed', { name: c.coachFullName })}</p>
                  )}
                  {/* Its coach was suspended (owner decision 2026-09-19): hidden
                      from clients until a coach is assigned below. */}
                  {c.needsNewCoach && (
                    <p className="text-xs font-medium text-amber-700 bg-amber-50 rounded-lg px-2 py-1 mt-1">
                      {t('gym.classes.needsNewCoach')}
                    </p>
                  )}
                  {c.priceEgp != null && parseFloat(String(c.priceEgp)) > 0 && (
                    <p className="text-sm font-semibold text-brand mt-1">
                      {fmt.egp(parseFloat(String(c.priceEgp)))}
                    </p>
                  )}

                  {/* Reassigning always returns the class to PENDING, so the new
                      coach accepts for themselves. */}
                  <div className="mt-2">
                    <label className="text-[11px] text-ink-500 block mb-1">{t('gym.classes.assignCoach')}</label>
                    <select
                      value={c.coachProfileId ?? ''}
                      disabled={assigningId === c.id}
                      onChange={e => handleAssignCoach(c.id, e.target.value ? Number(e.target.value) : null)}
                      className="w-full h-9 px-2 rounded-xl border border-ink-200 text-sm bg-surface
                                 outline-none focus:border-border-brand disabled:opacity-50">
                      <option value="">{t('gym.classes.unassigned')}</option>
                      {coaches.map(gc => (
                        <option key={gc.id} value={gc.id}>{gc.fullName}</option>
                      ))}
                    </select>
                    {/* The server cancels a class still without a coach two
                        hours before it starts (owner, 2026-09-24); say so
                        while there is time to assign one. */}
                    {c.coachProfileId == null && c.isActive !== false && (
                      <p className="text-xs text-amber-700 mt-1">{t('gym.classes.noCoachWarning')}</p>
                    )}
                  </div>

                  {/* FitLink and external places share the one count; this is
                      what clients see as free. */}
                  <p className="text-xs text-ink-500 mt-2">
                    {t('external.capacity', {
                      total: c.totalSlots, taken: c.totalSlots - c.availableSlots, free: c.availableSlots,
                    })}
                  </p>
                  {c.availableSlots > 0 && new Date(`${c.classDate}T${c.endTime}`) > new Date() && (
                    <button onClick={() => setExternalClass(c)}
                      className="py-2 -my-1 text-xs text-brand font-semibold">
                      + {t('external.add')}
                    </button>
                  )}

                  <div className="flex items-center justify-between mt-2">
                    <button onClick={() => toggleRegistrants(c.id)}
                      className="py-2 -my-2 text-xs text-brand font-semibold">
                      {t(expandedId === c.id ? 'gym.classes.hideRegistrants' : 'gym.classes.viewRegistrants')}
                    </button>
                    {!isWithinNoticeWindow(c) && (
                      <button onClick={() => setDeactivateId(c.id)}
                        className="py-2 -my-2 text-xs text-red-600 font-semibold">
                        {t('coach.packages.deactivate')}
                      </button>
                    )}
                  </div>

                  {expandedId === c.id && (
                    <div className="mt-3 pt-3 border-t border-ink-100 space-y-2">
                      {(registrantsByClass[c.id] ?? []).length === 0 ? (
                        <p className="text-xs text-ink-500">{t('gym.classes.noRegistrants')}</p>
                      ) : (
                        registrantsByClass[c.id].map((r) => (
                          <div key={r.registrationId} className="py-2 border-b border-ink-100 last:border-0">
                            <div className="flex justify-between items-center">
                              <div>
                                <p className="text-sm font-medium text-ink-900">
                                  {r.clientFullName}
                                  {r.bookingSource === 'EXTERNAL' && <span className="ms-2"><ExternalBadge /></span>}
                                </p>
                                {r.clientPhoneNumber && (
                                  <a href={`tel:${r.clientPhoneNumber}`}
                                    className="text-xs text-brand font-medium inline-flex items-center gap-1">
                                    <Phone className="w-3.5 h-3.5" /> {r.clientPhoneNumber}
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
                                className="text-xs text-ink-500 font-medium mt-1 inline-block">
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
                                <div className="flex items-center justify-between gap-3 mt-1">
                                  <button onClick={() => setEditingExternal({ classId: c.id, r })}
                                    className="text-xs text-brand font-semibold">
                                    {t('external.edit')}
                                  </button>
                                  <button onClick={() => setCancelExternal({ classId: c.id, r })}
                                    className="text-xs text-red-600 font-semibold">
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
                </Card>
              ))}
            </div>
          )}
          </div>
        </CollapsibleSection>

        {/* Classes already run. Kept out of the main list so "Classes" means
            what is still to come, and history stays available. */}
        {completed.length > 0 && (
          <CollapsibleSection title={`${t('gym.classes.completed')} (${completed.length})`}>
            <div className="space-y-2 pt-3">
              <div className="space-y-2">
                <ClientSearchField value={completedQuery} onChange={setCompletedQuery} />
                {completedDays.length > 0 && (
                  <DayFilter value={completedDay} onChange={setCompletedDay} days={completedDays} />
                )}
              </div>

              {shownCompleted.length === 0 ? (
                <p className="text-sm text-ink-500 py-2">{t('filters.noMatches')}</p>
              ) : shownCompleted.map(c => (
                <Card key={c.id} className="!p-3">
                  <div className="flex justify-between items-baseline gap-3">
                    <p className="text-sm font-semibold text-ink-900">{c.className}</p>
                    {c.priceEgp != null && parseFloat(String(c.priceEgp)) > 0 && (
                      <span className="text-xs font-semibold text-brand whitespace-nowrap">
                        {fmt.egp(parseFloat(String(c.priceEgp)))}
                      </span>
                    )}
                  </div>
                  <p className="text-xs text-ink-500">
                    {fmt.date(c.classDate, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    })}
                    {' · '}{String(c.startTime).slice(0,5)} – {String(c.endTime).slice(0,5)}
                  </p>
                  {c.coachFullName && <p className="text-[11px] text-ink-400">{t('gym.classes.coachNamed', { name: c.coachFullName })}</p>}
                  <button onClick={() => toggleRegistrants(c.id)}
                    className="text-xs text-brand font-semibold mt-1.5">
                    {t(expandedId === c.id ? 'gym.classes.hideAttendees' : 'gym.classes.viewAttendees')}
                  </button>
                  {expandedId === c.id && (
                    <div className="mt-2 pt-2 border-t border-ink-100 space-y-1">
                      {(registrantsByClass[c.id] ?? []).length === 0 ? (
                        <p className="text-xs text-ink-400">{t('gym.classes.nobodyRegistered')}</p>
                      ) : (
                        (registrantsByClass[c.id] ?? []).map(r => (
                          <p key={r.registrationId} className="text-xs text-ink-700">
                            {r.clientFullName}
                            {r.bookingSource === 'EXTERNAL' && <span className="ms-2"><ExternalBadge /></span>}
                          </p>
                        ))
                      )}
                    </div>
                  )}
                </Card>
              ))}
            </div>
          </CollapsibleSection>
        )}
      </div>

      {deactivateId !== null && (
        <Dialog alert label={t('gym.classes.deactivateTitle')}
          onClose={deactivating ? undefined : () => setDeactivateId(null)}
          className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">{t('gym.classes.deactivateTitle')}</p>
            <p className="text-sm text-ink-500 mb-4">
              {t('gym.classes.deactivateBody')}
            </p>
            <div className="flex gap-3">
              <button
                className="flex-1 h-11 rounded-pill border border-ink-200 text-ink-700 text-sm font-semibold"
                onClick={() => setDeactivateId(null)}>
                {t('gym.classes.keepClass')}
              </button>
              <button
                className="flex-1 h-11 rounded-pill bg-danger-fill text-white text-sm font-semibold disabled:opacity-60"
                disabled={deactivating} onClick={handleDeactivate}>
                {deactivating ? t('gym.classes.deactivating') : t('coach.packages.deactivate')}
              </button>
            </div>
          </div>
        </Dialog>
      )}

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
