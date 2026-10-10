import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import {
  Activity, Apple, Bandage, Check, ChevronDown, ChevronRight, CircleCheck, Footprints, HeartPulse, NotebookPen,
  Paperclip, Plus, Route, Ruler, Scale, Stethoscope, TrendingDown, TrendingUp, X,
} from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { SetTable } from '../../components/SetTable'
import { HeroNumber } from '../../components/CoachUI'
import { Dialog } from '../../components/Dialog'
import { Button } from '../../components/Button'
import { TextField, TextArea } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { BmrSummary } from '../../components/BmrSummary'
import { MyRuns, RunDetailView } from '../../components/MyRuns'
import { MyHealth } from '../../components/MyHealth'
import { km } from '../../lib/runFormat'
import { fitnessApi } from '../../api/fitness'
import { HealthSteps } from '../../components/HealthSteps'
import { SectionBody } from '../../components/SectionBody'
import { Segmented } from '../../components/Segmented'
import { SkeletonChart, SkeletonRows } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { ACTIVITY_FACTORS } from '../../lib/bmr'
import { useSection } from '../../lib/useSection'
import { workoutIcon } from '../../lib/fitnessIcons'
import { useAuth } from '../../context/AuthContext'
import { healthApi } from '../../api/health'
import { workoutsApi } from '../../api/workouts'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import { fileSrc } from '../../lib/storedFile'
import type {
  ActivityLevel, HealthMetricResponse, HealthMetricAnnotationResponse, HealthNoteResponse, NoteType,
  BookingResponse, WorkoutPlanResponse, WorkoutLogResponse, LoggedExerciseItem,
} from '../../types'

interface SessionPlan {
  booking: BookingResponse
  plan: WorkoutPlanResponse
}

interface SessionLog {
  booking: BookingResponse
  plan: WorkoutPlanResponse | null
  log: WorkoutLogResponse | null
}

/** My Progress is a hub with its drill-ins. Each is a history entry
 *  (location.state.view) so the header Back, the phone's Back and a refresh
 *  agree — the same pattern as My Profile. A run's detail is one more level
 *  (view 'run' + state.runId), so Back from it returns to My Runs. */
type View = 'hub' | 'log' | 'weight' | 'notes' | 'workouts' | 'steps' | 'runs' | 'run' | 'health'

type Range = '1M' | '3M' | '6M' | '1Y'
const RANGE_DAYS: Record<Range, number> = { '1M': 31, '3M': 92, '6M': 183, '1Y': 366 }

export function ClientHealth() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const navState = location.state as { view?: View; runId?: number; at?: number } | null
  const view: View = navState?.view === 'run' && !navState.runId ? 'runs' : navState?.view ?? 'hub'
  const open = (v: View) => navigate(location.pathname, { state: { view: v } })
  const openRun = (runId: number) => navigate(location.pathname, { state: { view: 'run', runId } })
  const [params, setParams] = useSearchParams()
  // Each view opens at its top, like a screen of its own.
  useEffect(() => { document.querySelector('.app-scroll')?.scrollTo(0, 0) }, [view])

  /* One Workouts section, two tabs — the plans a coach has set and the
     sessions already logged. */
  const [workoutTab, setWorkoutTab] = useState<'upcoming' | 'completed'>('upcoming')
  const [selectedPlanBookingId, setSelectedPlanBookingId] = useState<number | null>(null)
  const { showToast } = useToast()
  const [selectedLogBookingId, setSelectedLogBookingId] = useState<number | null>(null)
  const [loggingBookingId, setLoggingBookingId] = useState<number | null>(null)
  const [logExercises, setLogExercises] = useState<LoggedExerciseItem[]>([])
  const [prefilledFromPlan, setPrefilledFromPlan] = useState(false)
  const [submittingLog, setSubmittingLog] = useState(false)
  const [error, setError]         = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [range, setRange] = useState<Range>('3M')
  const [noteFilter, setNoteFilter] = useState<'ALL' | NoteType>('ALL')

  /* Three independent regions. Each loads, fails and retries on its own, and
     the two forms render immediately because they need no data at all. */

  const metricsSection = useSection(
    () => {
      if (!profileId) return null
      return healthApi.getProgressSeries(profileId).then(async metrics => {
        const annotations: Record<number, HealthMetricAnnotationResponse[]> = {}
        await Promise.all(metrics.map(metric =>
          healthApi.listMetricAnnotations(metric.id)
            .then(list => { annotations[metric.id] = list })
            .catch(() => {})   // one metric's annotations missing ≠ no chart
        ))
        return { metrics, annotations }
      })
    },
    [profileId],
    { metrics: [] as HealthMetricResponse[], annotations: {} as Record<number, HealthMetricAnnotationResponse[]> },
    t('client.health.weightFailed'),
  )

  const notesSection = useSection(
    () => (profileId ? healthApi.listNotes(profileId) : null),
    [profileId],
    [] as HealthNoteResponse[],
    t('client.health.notesFailed'),
  )

  const sessionsSection = useSection(
    () => {
      if (!profileId) return null
      return bookingsApi.listForClient(profileId).then(async bookings => {
        const relevant = bookings.filter(b => b.status === 'CONFIRMED' || b.status === 'COMPLETED')

        // My Progress only shows a session's plan once it's actually
        // COMPLETED - while it's still upcoming/confirmed, the plan is
        // visible from the booking itself (client/MyBookings.tsx) instead.
        const completed = bookings.filter(b => b.status === 'COMPLETED')
        const plans: SessionPlan[] = []
        await Promise.all(completed.map(booking =>
          workoutsApi.getPlanForBooking(booking.id)
            .then(plan => { plans.push({ booking, plan }) })
            .catch(() => {})
        ))
        plans.sort((a, b) => new Date(b.booking.scheduledStart).getTime() - new Date(a.booking.scheduledStart).getTime())

        // US-56 — sessions the client can log exercises for, once started
        // (matches WorkoutLogServiceImpl's own gate). Logging itself is
        // optional - there's no separate coach opt-in.
        const loggable = relevant.filter(b =>
          b.status === 'COMPLETED' || new Date(b.scheduledStart) <= new Date())
        const logs: SessionLog[] = []
        await Promise.all(loggable.map(async booking => {
          const plan = await workoutsApi.getPlanForBooking(booking.id).catch(() => null)
          const log = await workoutsApi.getLogForBooking(booking.id).catch(() => null)
          logs.push({ booking, plan, log })
        }))
        logs.sort((a, b) => new Date(b.booking.scheduledStart).getTime() - new Date(a.booking.scheduledStart).getTime())

        return { plans, logs }
      })
    },
    [profileId],
    { plans: [] as SessionPlan[], logs: [] as SessionLog[] },
    t('client.workouts.loadFailed'),
  )

  /* My Runs' line on the hub: this week's distance, from FitLink's stored runs. */
  const runsWeek = useSection(
    () => fitnessApi.runStats('week'),
    [],
    null as Awaited<ReturnType<typeof fitnessApi.runStats>> | null,
    t('client.runs.runsFailed'),
  )

  /*
   * Back from Strava's consent screen. The callback is a browser redirect, so
   * the app is re-entered with query flags rather than a promise resolving.
   * On "authorized" it carries the one-time code and state, which this
   * signed-in app hands to the server to finish the connection — the server
   * accepts them only if this same account started the connect, so a consent
   * link someone else sent cannot link their Strava here (or this account's
   * Strava to them). The flags are dropped from the URL first: a refresh, a
   * back navigation or a shared link must not replay them. Then My Runs opens.
   */
  useEffect(() => {
    const status = params.get('status')
    const provider = params.get('provider')
    if (!status || (provider !== 'STRAVA' && provider !== 'WHOOP')) return
    // WHOOP comes back the same way and lands on My Health (phase_cg).
    const whoop = provider === 'WHOOP'
    const target: View = whoop ? 'health' : 'runs'
    const key = whoop ? 'client.myHealth' : 'client.runs'
    const code = params.get('code')
    const state = params.get('state')
    for (const k of ['status', 'provider', 'code', 'state']) params.delete(k)
    setParams(params, { replace: true })
    navigate(location.pathname, { replace: true, state: { view: target } })

    const say = (s: string) => showToast(t(s === 'connected' ? `${key}.connected`
      : s === 'declined' ? `${key}.declined`
      : s === 'taken' ? `${key}.accountTaken` : `${key}.connectFailed`))
    if (status !== 'authorized' || !code || !state) { say(status); return }
    fitnessApi.completeConnect(whoop ? 'whoop' : 'strava', code, state)
      .then(res => {
        say(res.status)
        // The view mounted before the import finished; a fresh entry re-reads.
        navigate(location.pathname, { replace: true, state: { view: target, at: Date.now() } })
      })
      .catch(() => say('failed'))
    // Runs on the one render that carries the callback's query string.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  const metrics = metricsSection.data.metrics
  const annotationsByMetric = metricsSection.data.annotations
  const notes = notesSection.data
  const sessionPlans = sessionsSection.data.plans
  const sessionLogs = sessionsSection.data.logs

  const [addNoteOpen, setAddNoteOpen]     = useState(false)
  const [activityOpen, setActivityOpen]   = useState(false)
  const [weightKg, setWeightKg]           = useState('')
  const [heightCm, setHeightCm]           = useState('')
  const [fitnessGoal, setFitnessGoal]     = useState('')
  const [activityLevel, setActivityLevel] = useState<ActivityLevel | ''>('')

  const [noteType, setNoteType]               = useState<NoteType>('INJURY')
  const [noteDescription, setNoteDescription] = useState('')
  const [notePdf, setNotePdf]                 = useState<File | null>(null)
  const [submittingNote, setSubmittingNote]   = useState(false)

  async function handleLogMetric(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSubmitting(true); setError(null)
    try {
      await healthApi.logMetric(profileId, {
        weightKg: Number(weightKg),
        heightCm: Number(heightCm),
        fitnessGoal: fitnessGoal || null,
        activityLevel: activityLevel || null,
        medicalInfo: null,
      })
      showToast(t('client.health.metricLogged'))
      setWeightKg(''); setHeightCm(''); setFitnessGoal(''); setActivityLevel('')
      metricsSection.reload()
      // Land on the history the entry just joined; Back from there is the hub.
      navigate(location.pathname, { replace: true, state: { view: 'weight' } })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('client.health.metricFailed'))
    } finally { setSubmitting(false) }
  }

  async function readPdfAsBase64(file: File): Promise<string> {
    return new Promise((res, rej) => {
      const r = new FileReader()
      r.onload  = () => res((r.result as string).split(',')[1])
      r.onerror = rej
      r.readAsDataURL(file)
    })
  }

  async function handleAddNote(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId || !noteDescription.trim()) return
    setSubmittingNote(true); setError(null)
    try {
      const pdfAttachment = notePdf ? await readPdfAsBase64(notePdf) : undefined
      await healthApi.addNote(profileId, {
        noteType,
        description: noteDescription.trim(),
        pdfAttachment,
      })
      showToast(t('coach.clientDetail.annotationAdded'))
      setNoteDescription(''); setNotePdf(null)
      setAddNoteOpen(false)
      notesSection.reload()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('client.health.noteFailed'))
    } finally { setSubmittingNote(false) }
  }

  function openLogForm(entry: SessionLog) {
    setLoggingBookingId(entry.booking.id)
    // Whether the rows below were prescribed or typed changes what the client
    // is being asked to do — confirm and adjust, or write from nothing.
    setPrefilledFromPlan(!entry.log && entry.plan != null)
    if (entry.log) {
      setLogExercises(entry.log.exercises)
    } else if (entry.plan) {
      setLogExercises(entry.plan.exercises.map(ex => ({
        name: ex.name, sets: ex.sets, reps: ex.reps, weight: null, notes: ex.notes, orderIndex: ex.orderIndex,
      })))
    } else {
      setLogExercises([{ name: '', sets: null, reps: null, weight: null, notes: null, orderIndex: 0 }])
    }
  }

  function updateLogExercise(index: number, patch: Partial<LoggedExerciseItem>) {
    setLogExercises(prev => prev.map((ex, i) => (i === index ? { ...ex, ...patch } : ex)))
  }

  function addLogExerciseRow() {
    setLogExercises(prev => [...prev, {
      name: '', sets: null, reps: null, weight: null, notes: null, orderIndex: prev.length,
    }])
  }

  function removeLogExerciseRow(index: number) {
    setLogExercises(prev => prev.filter((_, i) => i !== index))
  }

  async function handleSubmitLog() {
    if (!profileId || loggingBookingId === null) return
    setSubmittingLog(true); setError(null)
    try {
      const cleaned = logExercises
        .filter(ex => ex.name.trim())
        .map((ex, i) => ({ ...ex, name: ex.name.trim(), orderIndex: i }))
      const saved = await workoutsApi.submitLog(profileId, loggingBookingId, { exercises: cleaned })
      sessionsSection.setData(prev => ({
        ...prev,
        logs: prev.logs.map(entry =>
          entry.booking.id === loggingBookingId ? { ...entry, log: saved } : entry),
      }))
      setLoggingBookingId(null)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('client.workouts.saveFailed'))
    } finally {
      setSubmittingLog(false)
    }
  }

  // A coach's plan sits in Upcoming until the client logs that workout, then it
  // moves to Completed. The log is what marks it done — not the booking status,
  // which flips to COMPLETED the moment the session ends.
  const loggedBookingIds = new Set(
    sessionLogs.filter(e => e.log != null).map(e => e.booking.id))
  const upcomingPlans = sessionPlans.filter(sp => !loggedBookingIds.has(sp.booking.id))
  const completedLogs = sessionLogs.filter(e => e.log != null)

  /** Upcoming cards need the log-form entry shape, which may not exist yet. */
  function logEntryFor(booking: SessionPlan['booking'], plan: SessionPlan['plan']): SessionLog {
    return sessionLogs.find(e => e.booking.id === booking.id) ?? { booking, plan, log: null }
  }

  // Oldest first so time reads left-to-right.
  const chronological = [...metrics].sort(
    (a, b) => new Date(a.recordedAt).getTime() - new Date(b.recordedAt).getTime())
  const sorted = [...chronological].reverse()
  const latestMetric = sorted[0] ?? null
  const firstMetric = chronological[0] ?? null
  const overallChange = latestMetric && firstMetric && latestMetric.id !== firstMetric.id
    ? round1(latestMetric.weightKg - firstMetric.weightKg) : null

  const cutoff = Date.now() - RANGE_DAYS[range] * 86_400_000
  const inRange = chronological.filter(m => new Date(m.recordedAt).getTime() >= cutoff)
  const rangeChange = inRange.length >= 2 ? round1(inRange[inRange.length - 1].weightKg - inRange[0].weightKg) : null

  const activityLabel = (level: ActivityLevel | null | undefined) => {
    const a = ACTIVITY_FACTORS.find(f => f.level === level)
    return a ? t(a.labelKey) : null
  }

  const titles: Record<View, string> = {
    hub: t('client.profile.myProgress.title'),
    log: t('trainee.log.title'),
    weight: t('client.health.weightLogs'),
    notes: t('trainee.notes.title'),
    workouts: t('client.health.workoutsSection'),
    steps: t('client.healthSteps.title'),
    runs: t('client.runs.title'),
    run: t('client.runs.detailTitle'),
    health: t('client.myHealth.title'),
  }
  const headerAction =
    view === 'weight' ? <HeaderAdd label={t('trainee.progress.log')} onClick={() => open('log')} />
    : undefined

  const filteredNotes = noteFilter === 'ALL' ? notes : notes.filter(n => n.noteType === noteFilter)
  const nextPlan = upcomingPlans[0] ?? null

  return (
    <div>
      <TopHeader title={titles[view]} action={headerAction}
        backFallback={view === 'hub' ? undefined : location.pathname} />
      {error && !addNoteOpen && loggingBookingId === null && <div className="px-5 mb-3"><ErrorBanner message={error} /></div>}

      <div key={view} className="fl-view-in">

        {/* ── Hub ─────────────────────────────────────────────────────────── */}
        {view === 'hub' && (
          <div className="pb-8">
            <div className="px-5">
              <h2 className="text-h1 text-ink-900">{t('trainee.progress.heading')}</h2>
              <p className="text-body text-ink-500 mt-1">{t('trainee.progress.sub')}</p>
            </div>

            <SectionBody section={metricsSection} skeleton={<div className="px-5 pt-5"><SkeletonRows rows={1} /></div>}>
              {/* One door for weight: the empty card opens the log form, which
                  lands on the history once saved; the filled card opens that
                  history (chart + every entry, with Log in its header). The
                  separate "Log today's progress" and "Weight Logs" rows went
                  2026-10-02 as duplicates of this. */}
              {latestMetric ? (
                <button type="button" onClick={() => open('weight')}
                  className="mx-5 mt-5 w-[calc(100%-40px)] block text-start active:opacity-70">
                {/* One number first (current weight and the change since the
                    first entry), then the supporting facts. */}
                <div className="rounded-panel bg-surface shadow-card p-5">
                  <HeroNumber label={t('trainee.progress.weight')} value={kg1(latestMetric.weightKg)} unit="kg"
                    note={overallChange != null && overallChange !== 0 ? <Delta kg={overallChange} /> : null} />
                  <dl className="mt-4 pt-4 border-t border-ink-100 grid grid-cols-2 gap-3">
                    <div>
                      <dt className="text-caption text-ink-500">{t('trainee.progress.height')}</dt>
                      <dd className="text-num-m text-ink-900 tabular-nums mt-0.5"><bdi>{latestMetric.heightCm} cm</bdi></dd>
                    </div>
                    <div className="min-w-0">
                      <dt className="text-caption text-ink-500">{t('trainee.progress.activity')}</dt>
                      <dd className="text-sm font-semibold text-ink-900 mt-1 truncate">{activityLabel(latestMetric.activityLevel) ?? '–'}</dd>
                    </div>
                  </dl>
                </div>
                <span className="mt-1.5 flex items-center justify-end gap-0.5 text-xs font-semibold text-brand">
                  {t('client.health.weightLogs')}
                  <ChevronRight className="w-3.5 h-3.5 rtl-mirror" aria-hidden />
                </span>
                </button>
              ) : (
                <button type="button" onClick={() => open('log')}
                  className="mx-5 mt-5 w-[calc(100%-40px)] text-start rounded-2xl bg-surface-tint-1 p-5 flex items-center gap-4">
                  <span className="w-12 h-12 rounded-2xl bg-brand-fill text-on-fill flex items-center justify-center shrink-0">
                    <Scale className="w-6 h-6" />
                  </span>
                  <span className="flex-1">
                    <span className="block font-semibold text-ink-900">{t('trainee.progress.startTitle')}</span>
                    <span className="block text-xs text-ink-700 mt-0.5">{t('trainee.progress.startHint')}</span>
                  </span>
                  <ChevronRight className="w-5 h-5 text-brand rtl-mirror" />
                </button>
              )}
            </SectionBody>

            <div className="mx-5 mt-2 grid grid-cols-2 gap-2.5">
              <MiniStat icon={CircleCheck} value={sessionsSection.loading ? '…' : String(completedLogs.length)}
                label={t('trainee.progress.workoutsDone')} onClick={() => open('workouts')} />
              <MiniStat icon={NotebookPen} value={notesSection.loading ? '…' : String(notes.length)}
                label={t('trainee.progress.notesCount')} onClick={() => open('notes')} />
            </div>

            <ul className="mx-5 mt-6">
              <HubRow icon={NotebookPen} title={t('trainee.notes.title')} onClick={() => open('notes')}
                sub={notes[0]
                  ? <span dir="auto" className="line-clamp-1 text-start">{notes[0].description}</span>
                  : t('trainee.notes.emptyTitle')} />
              <HubRow icon={Activity} title={t('client.health.workoutsSection')} onClick={() => open('workouts')}
                sub={nextPlan
                  ? t('trainee.workouts.next', { name: nextPlan.plan.name, date: fmt.date(nextPlan.booking.scheduledStart, { month: 'short', day: 'numeric' }) })
                  : t('trainee.workouts.counts', { upcoming: upcomingPlans.length, completed: completedLogs.length })} />
              <HubRow icon={Route} title={t('client.runs.title')} onClick={() => open('runs')}
                sub={runsWeek.data && runsWeek.data.runs > 0
                  ? t('client.runs.hubWeek', { count: runsWeek.data.runs, km: km(runsWeek.data.distanceMeters) })
                  : t('client.runs.hubSub')} />
              <HubRow icon={HeartPulse} title={t('client.myHealth.title')} sub={t('client.myHealth.hubSub')}
                onClick={() => open('health')} />
              <HubRow icon={Footprints} title={t('client.healthSteps.title')} sub={t('trainee.steps.hubSub')}
                onClick={() => open('steps')} />
              {/* My diet moved here from the Profile menu. A screen of its own
                  (its plans / groceries views), so this row navigates to it. */}
              <HubRow icon={Apple} title={t('client.profile.diet.title')} sub={t('client.profile.diet.subtitle')}
                onClick={() => navigate('/client/diet')} />
            </ul>

          </div>
        )}

        {/* ── Log today's progress ────────────────────────────────────────── */}
        {view === 'log' && (
          <form onSubmit={handleLogMetric} className="px-5 pb-8">
            <h2 className="text-h1 text-ink-900">{t('trainee.log.heading')}</h2>
            <p className="text-sm text-ink-500 mt-1 mb-6">{t('trainee.log.sub')}</p>

            <div className="grid grid-cols-2 gap-3">
              <UnitField icon={Scale} label={t('trainee.log.weight')} unit="kg" required value={weightKg}
                onChange={setWeightKg} step="0.1" />
              <UnitField icon={Ruler} label={t('trainee.log.height')} unit="cm" required value={heightCm}
                onChange={setHeightCm} step="1" />
            </div>

            <div className="mt-4">
              <TextField label={t('client.health.fitnessGoal')} value={fitnessGoal}
                onChange={e => setFitnessGoal(e.target.value)} placeholder={t('client.health.fitnessGoalPlaceholder')} />
            </div>

            <div className="mt-4">
              <span className="text-sm font-medium text-ink-700 mb-1.5 block">{t('client.health.activityLevel')}</span>
              <button type="button" onClick={() => setActivityOpen(true)}
                className="w-full h-12 px-4 rounded-xl border border-ink-300 bg-surface flex items-center gap-3 text-start">
                <Activity className="w-[18px] h-[18px] text-brand" aria-hidden />
                <span className={`flex-1 text-sm ${activityLevel ? 'text-ink-900 font-medium' : 'text-ink-500'}`}>
                  {activityLevel ? activityLabel(activityLevel) : t('client.health.selectPlaceholder')}
                </span>
                <ChevronDown className="w-4 h-4 text-ink-500" aria-hidden />
              </button>
            </div>

            <Button type="submit" fullWidth className="mt-8" loading={submitting}>
              {submitting ? t('common.saving') : t('trainee.log.save')}
            </Button>
          </form>
        )}

        {/* ── Weight ──────────────────────────────────────────────────────── */}
        {view === 'weight' && (
          <div className="px-5 pb-8">
            <SectionBody section={metricsSection} skeleton={<SkeletonChart rows={3} />}>
              {sorted.length === 0 ? (
                <div className="pt-6 pb-4">
                  <svg viewBox="0 0 300 90" className="w-full h-24" aria-hidden>
                    <path d="M8 70 C60 64 80 30 130 40 C180 50 200 18 292 14" fill="none"
                      stroke="var(--color-border-brand)" strokeWidth="3" strokeDasharray="2 9" strokeLinecap="round" />
                    <circle cx="292" cy="14" r="6" fill="var(--color-brand)" />
                  </svg>
                  <h2 className="text-xl font-bold text-ink-900 mt-4">{t('trainee.progress.startTitle')}</h2>
                  <p className="text-sm text-ink-500 mt-1">{t('trainee.weight.emptyHint')}</p>
                  <Button className="mt-5" onClick={() => open('log')}>{t('client.health.logAMetric')}</Button>
                </div>
              ) : (
                <>
                  <Segmented value={range} onChange={v => setRange(v as Range)}
                    options={(['1M', '3M', '6M', '1Y'] as Range[]).map(r => ({ value: r, label: t(`trainee.weight.range.${r}`) }))} />

                  <div className="flex items-end justify-between mt-5">
                    <div>
                      <p className="text-xs text-ink-500">{t('trainee.weight.current')}</p>
                      <p dir="ltr" className="text-[34px] leading-none font-bold tracking-tight rtl:tracking-normal text-ink-900 mt-1 tabular-nums rtl:text-end">
                        {kg1(latestMetric!.weightKg)}<span className="text-lg font-semibold text-ink-500 ms-1">kg</span>
                      </p>
                    </div>
                    {rangeChange != null && rangeChange !== 0 && (
                      <div className="text-end">
                        <p className="text-base font-bold"><Delta kg={rangeChange} /></p>
                        <p className="text-xs text-ink-500">{t('trainee.progress.since', {
                          date: fmt.date(inRange[0].recordedAt, { month: 'short', day: 'numeric' }) })}</p>
                      </div>
                    )}
                  </div>

                  <div className="mt-4">
                    {inRange.length >= 2
                      ? <WeightChart key={range} points={inRange.map(m => ({
                          value: m.weightKg, label: fmt.date(m.recordedAt, { month: 'short', day: 'numeric' }) }))} />
                      : <p className="text-sm text-ink-500 py-8 text-center">{t('trainee.weight.notEnough')}</p>}
                  </div>


                  <h3 className="text-base font-bold text-ink-900 mt-7 mb-1">{t('trainee.weight.recent')}</h3>
                  <ul>
                    {sorted.map((m, i) => {
                      const prev = sorted[i + 1]
                      const diff = prev ? round1(m.weightKg - prev.weightKg) : null
                      return (
                        <li key={m.id} className="py-3 border-b border-ink-100 last:border-0">
                          <div className="flex items-center gap-3">
                            <span className={`w-2 h-2 rounded-full shrink-0 ${i === 0 ? 'bg-brand-fill' : 'bg-ink-300'}`} aria-hidden />
                            <div className="flex-1 min-w-0">
                              <p className="text-sm font-semibold text-ink-900 tabular-nums"><bdi dir="ltr">{kg1(m.weightKg)} kg</bdi></p>
                              <p className="text-xs text-ink-500">{fmt.date(m.recordedAt, { day: 'numeric', month: 'short', year: 'numeric' })}</p>
                            </div>
                            {diff != null && diff !== 0 && <span className="text-xs font-semibold"><Delta kg={diff} /></span>}
                          </div>
                          {/* Coach annotations follow the metric they are about. */}
                          {(annotationsByMetric[m.id] ?? []).length > 0 && (
                            <div className="mt-2 ms-5 space-y-1.5">
                              {annotationsByMetric[m.id].map(a => (
                                <div key={a.id} className="bg-surface-tint-1 rounded-xl px-3 py-2">
                                  <p className="text-xs text-ink-700">{a.text}</p>
                                  <p className="text-[10px] text-ink-500 mt-0.5">
                                    {a.coachFullName} · {fmt.date(a.createdAt)}
                                  </p>
                                </div>
                              ))}
                            </div>
                          )}
                        </li>
                      )
                    })}
                  </ul>

                  {latestMetric && (
                    <div className="mt-6"><BmrSummary bmr={latestMetric.bmr} activityLevel={latestMetric.activityLevel} /></div>
                  )}
                </>
              )}
            </SectionBody>
          </div>
        )}

        {/* ── Notes for your coach ───────────────────────────────────────── */}
        {view === 'notes' && (
          <div className="px-5 pb-8">
            <p className="text-sm text-ink-500 mb-4">{t('trainee.notes.sub')}</p>
            <SectionBody section={notesSection} skeleton={<SkeletonRows rows={3} />}>
              {notes.length === 0 ? (
                <div className="rounded-2xl border border-dashed border-ink-300 p-5">
                  <div className="flex -space-x-2 rtl:space-x-reverse mb-4" aria-hidden>
                    <span className="w-10 h-10 rounded-full bg-surface-tint-1 border-2 border-[var(--color-surface)] flex items-center justify-center"><Bandage className="w-4 h-4 text-brand" /></span>
                    <span className="w-10 h-10 rounded-full bg-surface-tint-2 border-2 border-[var(--color-surface)] flex items-center justify-center"><Stethoscope className="w-4 h-4 text-brand" /></span>
                  </div>
                  <p className="font-semibold text-ink-900">{t('trainee.notes.emptyTitle')}</p>
                  <p className="text-sm text-ink-500 mt-1">{t('client.health.noNotesHint')}</p>
                  <Button variant="outline" className="mt-4 h-11" onClick={() => setAddNoteOpen(true)}>
                    {t('client.health.addANote')}
                  </Button>
                </div>
              ) : (
                <>
                  <div className="flex gap-2 mb-4">
                    {(['ALL', 'INJURY', 'MEDICAL'] as const).map(f => (
                      <button key={f} type="button" aria-pressed={noteFilter === f} onClick={() => setNoteFilter(f)}
                        className={`h-9 px-4 rounded-full text-[13px] font-semibold transition-colors ${
                          noteFilter === f ? 'bg-brand-fill text-on-fill' : 'bg-ink-100 text-ink-700'
                        }`}>
                        {t(f === 'ALL' ? 'trainee.notes.all' : f === 'INJURY' ? 'client.health.injury' : 'client.health.medical')}
                      </button>
                    ))}
                  </div>
                  <ol className="relative">
                    {filteredNotes.map((n, idx) => {
                      const injury = n.noteType === 'INJURY'
                      const Icon = injury ? Bandage : Stethoscope
                      return (
                        <li key={n.id} className="relative flex gap-3 pb-5 last:pb-0 fl-fade-in">
                          {/* The timeline's spine. */}
                          {idx < filteredNotes.length - 1 && (
                            <span aria-hidden className="absolute top-10 bottom-1 start-[17px] w-px bg-ink-100" />
                          )}
                          <span className={`w-9 h-9 shrink-0 rounded-full flex items-center justify-center ${
                            injury ? 'bg-red-50 text-red-600' : 'bg-amber-50 text-amber-700'
                          }`}>
                            <Icon className="w-4 h-4" aria-hidden />
                          </span>
                          <div className="flex-1 min-w-0 pt-0.5">
                            <div className="flex items-baseline justify-between gap-2">
                              <span className={`text-xs font-semibold ${injury ? 'text-red-600' : 'text-amber-700'}`}>
                                {t(injury ? 'client.health.injury' : 'client.health.medical')}
                              </span>
                              <span className="text-xs text-ink-500 shrink-0">{fmt.date(n.recordedAt, { day: 'numeric', month: 'short', year: 'numeric' })}</span>
                            </div>
                            <p dir="auto" className="text-sm text-ink-900 mt-1 leading-relaxed whitespace-pre-line text-start">{n.description}</p>
                            {n.pdfAttachment && (
                              <a href={fileSrc(n.pdfAttachment)}
                                download={`health-note-${n.id}.pdf`}
                                target="_blank" rel="noopener noreferrer"
                                className="text-xs text-brand font-semibold mt-1.5 inline-flex items-center gap-1">
                                <Paperclip className="w-3.5 h-3.5" /> {t('client.health.downloadAttachment')}
                              </a>
                            )}
                          </div>
                        </li>
                      )
                    })}
                  </ol>
                  {filteredNotes.length === 0 && <p className="text-sm text-ink-500 py-6 text-center">{t('trainee.notes.noneOfType')}</p>}
                  {/* In the page, as in the empty state — the header "+ Add"
                      that used to sit top right went 2026-10-02. */}
                  <Button variant="outline" fullWidth className="mt-5 h-11" onClick={() => setAddNoteOpen(true)}>
                    {t('client.health.addANote')}
                  </Button>
                </>
              )}
            </SectionBody>
          </div>
        )}

        {/* ── Workouts ────────────────────────────────────────────────────── */}
        {view === 'workouts' && (
          <div className="px-5 pb-8">
            <Segmented value={workoutTab} onChange={v => setWorkoutTab(v as 'upcoming' | 'completed')}
              options={[
                { value: 'upcoming', label: t('bookings.tab.upcoming') },
                { value: 'completed', label: t('bookings.tab.completed') },
              ]} />

            <div key={workoutTab} className="mt-4 fl-fade-in">
              <SectionBody section={sessionsSection} rows={2}>
                {workoutTab === 'upcoming' && (upcomingPlans.length === 0 ? (
                  <WorkoutsEmpty title={t('trainee.workouts.emptyTitle')} hint={t('client.health.noPlansHint')} />
                ) : (
                  <ul>
                    {upcomingPlans.map(({ booking, plan }) => {
                      const selected = selectedPlanBookingId === booking.id
                      return (
                        <li key={booking.id} className="border-b border-ink-100 last:border-0">
                          <WorkoutRow name={plan.name} booking={booking} expanded={selected}
                            onToggle={() => setSelectedPlanBookingId(selected ? null : booking.id)} />
                          {selected && (
                            <div className="pb-4 fl-fade-in">
                              {/* The coach's note for this plan, as their words. */}
                              {plan.notes && (
                                <div className="mb-3 rounded-input bg-surface-tint-1 px-3.5 py-3">
                                  {booking.coachFullName && (
                                    <p className="text-caption text-brand font-semibold">{booking.coachFullName}</p>
                                  )}
                                  <p className="text-body text-ink-700 mt-0.5 whitespace-pre-line" dir="auto">{plan.notes}</p>
                                </div>
                              )}
                              <SetTable rows={plan.exercises} show={['sets', 'reps', 'rest']} />
                              <Button className="h-10 px-5 mt-3" onClick={() => openLogForm(logEntryFor(booking, plan))}>
                                {t('client.workouts.logWorkout')}
                              </Button>
                            </div>
                          )}
                        </li>
                      )
                    })}
                  </ul>
                ))}

                {/* US-56 — the client's own exercise log per session. */}
                {workoutTab === 'completed' && (completedLogs.length === 0 ? (
                  <WorkoutsEmpty title={t('client.health.noCompletedWorkouts')} hint={t('client.health.noCompletedWorkoutsHint')} />
                ) : (
                  <ul>
                    {completedLogs.map(entry => {
                      const { booking, log, plan } = entry
                      const selected = selectedLogBookingId === booking.id
                      return (
                        <li key={booking.id} className="border-b border-ink-100 last:border-0">
                          <WorkoutRow name={plan?.name ?? t('trainee.workouts.session')} booking={booking} done
                            expanded={selected} onToggle={() => setSelectedLogBookingId(selected ? null : booking.id)} />
                          {selected && (
                            <div className="pb-4 fl-fade-in">
                              <p className="text-caption text-ink-500 mb-2">
                                {t(booking.status === 'COMPLETED' ? 'bookings.tab.completed' : 'client.health.inProgress')}
                                {log && ` · ${t('client.health.loggedOn', { date: fmt.date(log.updatedAt ?? log.createdAt) })}`}
                              </p>
                              {log && log.exercises.length > 0 && (
                                <SetTable rows={log.exercises} show={['sets', 'reps', 'weight']} />
                              )}
                              <button type="button" className="text-sm text-brand font-semibold mt-3"
                                onClick={() => openLogForm(entry)}>
                                {t(log ? 'client.workouts.editLog' : 'client.workouts.logWorkout')}
                              </button>
                            </div>
                          )}
                        </li>
                      )
                    })}
                  </ul>
                ))}
              </SectionBody>
            </div>
          </div>
        )}

        {/* ── My steps ──────────────────────────────────────────────── */}
        {view === 'steps' && <div className="px-5 pb-8"><HealthSteps embedded /></div>}

        {/* ── My Runs (FitLink's stored runs; Strava only feeds them) ───── */}
        {view === 'runs' && <div className="px-5"><MyRuns key={navState?.at ?? 0} onOpenRun={openRun} /></div>}
        {view === 'run' && navState?.runId != null && <RunDetailView runId={navState.runId} />}

        {/* ── My Health (FitLink's stored copy; WHOOP only feeds it) ───── */}
        {view === 'health' && <div className="px-5"><MyHealth key={navState?.at ?? 0} /></div>}
      </div>

      {/* Activity level sheet */}
      {activityOpen && (
        <Sheet title={t('trainee.log.activityTitle')} onClose={() => setActivityOpen(false)}>
          <div role="radiogroup" aria-label={t('client.health.activityLevel')} className="space-y-2">
            {ACTIVITY_FACTORS.map(a => {
              const on = activityLevel === a.level
              return (
                <button key={a.level} type="button" role="radio" aria-checked={on}
                  onClick={() => { setActivityLevel(a.level); setActivityOpen(false) }}
                  className={`w-full flex items-center gap-3 p-3.5 rounded-2xl border text-start transition-colors ${
                    on ? 'border-border-brand bg-surface-tint-1' : 'border-ink-100'
                  }`}>
                  <span className="flex-1">
                    <span className="block text-sm font-semibold text-ink-900">{t(a.labelKey)}</span>
                    <span className="block text-xs text-ink-500 mt-0.5">{t(a.blurbKey)}</span>
                  </span>
                  {on && <Check className="w-5 h-5 text-brand fl-pop" />}
                </button>
              )
            })}
            {activityLevel && (
              <button type="button" onClick={() => { setActivityLevel(''); setActivityOpen(false) }}
                className="w-full h-11 text-sm font-semibold text-ink-500">{t('trainee.log.clearActivity')}</button>
            )}
          </div>
        </Sheet>
      )}

      {/* Add-a-note sheet */}
      {addNoteOpen && (
        <Sheet title={t('client.health.addNote')} onClose={() => { setAddNoteOpen(false); setError(null) }}>
          <form onSubmit={handleAddNote} className="space-y-4">
            <div className="grid grid-cols-2 gap-2">
              {/* `nt`, not `t` — the loop variable used to shadow the translator. */}
              {(['INJURY', 'MEDICAL'] as NoteType[]).map(nt => (
                <button key={nt} type="button" aria-pressed={noteType === nt} onClick={() => setNoteType(nt)}
                  className={`h-11 rounded-full text-sm font-semibold inline-flex items-center justify-center gap-2 transition-colors ${
                    noteType === nt ? 'bg-brand-fill text-on-fill' : 'bg-ink-100 text-ink-700'
                  }`}>
                  {nt === 'INJURY' ? <Bandage className="w-4 h-4" /> : <Stethoscope className="w-4 h-4" />}
                  {t(nt === 'INJURY' ? 'client.health.injury' : 'client.health.medical')}
                </button>
              ))}
            </div>
            <TextArea label={t('gym.memberships.description').replace(' (optional)', '')} required value={noteDescription}
              onChange={e => setNoteDescription(e.target.value)}
              placeholder={t(noteType === 'INJURY'
                ? 'client.health.injuryPlaceholder'
                : 'client.health.medicalPlaceholder')} />
            <label className="flex items-center gap-3 rounded-xl border border-dashed border-ink-300 px-4 py-3 cursor-pointer">
              <Paperclip className="w-4 h-4 text-brand shrink-0" />
              <span className="flex-1 min-w-0 text-sm text-ink-700 truncate">
                {notePdf ? notePdf.name : t('client.health.attachPdf')}
              </span>
              {notePdf && <Check className="w-4 h-4 text-brand" />}
              <input type="file" accept=".pdf" className="sr-only"
                onChange={e => setNotePdf(e.target.files?.[0] ?? null)} />
            </label>
            {error && <ErrorBanner inline message={error} />}
            <Button type="submit" fullWidth loading={submittingNote}>
              {submittingNote ? t('common.saving') : t('client.health.addNoteButton')}
            </Button>
          </form>
        </Sheet>
      )}

      {/* Log-workout form modal */}
      {loggingBookingId !== null && (
        <Dialog label={t('client.workouts.logTitle')}
          onClose={() => { setLoggingBookingId(null); setError(null) }}
          className="fixed inset-0 bg-black/40 flex items-end justify-center z-50 fl-fade-in">
          <div className="bg-surface rounded-t-sheet w-full max-w-[430px] p-5 max-h-[88vh] overflow-y-auto fl-sheet-up"
            style={{ paddingBottom: 'max(20px, env(safe-area-inset-bottom))' }}>
            <p className="text-lg font-bold text-ink-900 mb-1">{t('client.workouts.logTitle')}</p>
            <p className="text-xs text-ink-500 mb-4">
              {t(prefilledFromPlan ? 'client.workouts.logPrefilledHint' : 'client.workouts.logHint')}
            </p>
            <div className="space-y-3">
              {logExercises.map((ex, i) => (
                <div key={i} className="rounded-card bg-ink-100 p-3.5 space-y-2">
                  <div className="flex items-center gap-2">
                    <div className="flex-1">
                      <TextField label={t('client.workouts.exercise')} value={ex.name}
                        onChange={e => updateLogExercise(i, { name: e.target.value })}
                        placeholder="e.g. Squats" />
                    </div>
                    <button type="button" onClick={() => removeLogExerciseRow(i)}
                      aria-label={t('trainee.workouts.removeExercise')}
                      className="mt-6 p-2 text-ink-500 hover:text-red-600">
                      <X className="w-4 h-4" />
                    </button>
                  </div>
                  <div className="grid grid-cols-3 gap-2">
                    <TextField label={t('client.workouts.sets')} type="number" min={0}
                      value={ex.sets ?? ''}
                      onChange={e => updateLogExercise(i, { sets: e.target.value ? Number(e.target.value) : null })} />
                    <TextField label={t('client.workouts.reps')} type="number" min={0}
                      value={ex.reps ?? ''}
                      onChange={e => updateLogExercise(i, { reps: e.target.value ? Number(e.target.value) : null })} />
                    <TextField label={t('client.workouts.weightKg')} type="number" min={0} step="0.5"
                      value={ex.weight ?? ''}
                      onChange={e => updateLogExercise(i, { weight: e.target.value ? Number(e.target.value) : null })} />
                  </div>
                  <TextField label={t('client.workouts.notesOptional')} value={ex.notes ?? ''}
                    onChange={e => updateLogExercise(i, { notes: e.target.value || null })}
                    placeholder={t('client.workouts.howDidItFeel')} />
                </div>
              ))}
            </div>
            <button type="button" onClick={addLogExerciseRow}
              className="w-full h-10 mt-3 rounded-2xl border-2 border-dashed border-ink-300 text-sm
                         font-semibold text-brand flex items-center justify-center gap-1.5">
              <Plus className="w-4 h-4" /> {t('client.workouts.addExercise')}
            </button>
            {error && (
              <div className="bg-red-50 text-red-700 text-xs rounded-xl px-4 py-3 mt-3">
                {error}
              </div>
            )}
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => { setLoggingBookingId(null); setError(null) }}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={submittingLog} onClick={handleSubmitLog}>
                {submittingLog ? t('common.saving') : t('client.workouts.saveLog')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}

/* ── Pieces ─────────────────────────────────────────────────────────────── */

function round1(n: number) { return Math.round(n * 10) / 10 }

/** Weights always read to one decimal — 80.0, not 80. */
function kg1(n: number) { return n.toFixed(1) }

/** A weight change. Direction only — neither way is "good" without a goal. */
function Delta({ kg }: { kg: number }) {
  const Icon = kg < 0 ? TrendingDown : TrendingUp
  return (
    <span dir="ltr" className="inline-flex items-center gap-0.5 text-brand font-semibold tabular-nums bidi-isolate">
      <Icon className="w-3.5 h-3.5" aria-hidden />{kg1(Math.abs(kg))} kg
    </span>
  )
}

function HeaderAdd({ label, onClick }: { label: string; onClick: () => void }) {
  return (
    <button type="button" onClick={onClick}
      className="h-10 px-3 -me-2 rounded-full text-sm font-semibold text-brand inline-flex items-center gap-1 hover:bg-surface-tint-1">
      <Plus className="w-4 h-4" /> {label}
    </button>
  )
}

function Stat({ label, value, note, small = false }: { label: string; value: string; note?: React.ReactNode; small?: boolean }) {
  return (
    <div className="px-3 py-4 min-w-0">
      <dd className={`${small ? 'text-sm' : 'text-lg'} font-bold text-ink-900 truncate tabular-nums`}><bdi dir={small ? undefined : 'ltr'}>{value}</bdi></dd>
      <dt className="text-[11px] text-ink-700 mt-0.5">{label}</dt>
      {note && <p className="text-[11px] mt-1">{note}</p>}
    </div>
  )
}

function MiniStat({ icon: Icon, value, label, onClick }: {
  icon: React.ComponentType<{ className?: string }>
  value: string
  label: string
  onClick: () => void
}) {
  return (
    <button type="button" onClick={onClick}
      className="flex items-center gap-3 rounded-2xl border border-ink-100 px-3.5 py-3 text-start active:scale-[0.98] transition-transform">
      <Icon className="w-5 h-5 text-brand shrink-0" aria-hidden />
      <span className="min-w-0">
        <span className="block text-num-m text-ink-900 tabular-nums">{value}</span>
        <span className="block text-caption text-ink-500 truncate">{label}</span>
      </span>
    </button>
  )
}

function HubRow({ icon: Icon, title, sub, trailing, onClick }: {
  icon: React.ComponentType<{ className?: string }>
  title: string
  sub: React.ReactNode
  trailing?: React.ReactNode
  onClick: () => void
}) {
  return (
    <li className="border-b border-ink-100 last:border-0">
      <button type="button" onClick={onClick} className="w-full flex items-center gap-3.5 py-4 text-start active:opacity-70">
        <span className="w-11 h-11 shrink-0 rounded-2xl bg-surface-tint-1 flex items-center justify-center">
          <Icon className="w-5 h-5 text-brand" aria-hidden />
        </span>
        <span className="flex-1 min-w-0">
          <span className="block text-[15px] font-semibold text-ink-900">{title}</span>
          <span className="block text-xs text-ink-500 mt-0.5">{sub}</span>
        </span>
        {trailing}
        <ChevronRight className="w-4 h-4 text-ink-500 shrink-0 rtl-mirror" aria-hidden />
      </button>
    </li>
  )
}

/** The weight history: an area under a line, the latest point ringed, three
 *  date labels. Oldest on the left in both languages — a time axis. */
function WeightChart({ points }: { points: { value: number; label: string }[] }) {
  const W = 320, H = 150, padX = 8, padTop = 14, padBottom = 22
  const values = points.map(p => p.value)
  const min = Math.min(...values), max = Math.max(...values)
  const lo = min - (max - min || 1) * 0.25, hi = max + (max - min || 1) * 0.25
  const x = (i: number) => padX + (i / (points.length - 1)) * (W - padX * 2)
  const y = (v: number) => padTop + (1 - (v - lo) / (hi - lo)) * (H - padTop - padBottom)
  const line = points.map((p, i) => `${i ? 'L' : 'M'}${x(i)},${y(p.value)}`).join(' ')
  const area = `${line} L${x(points.length - 1)},${H - padBottom} L${x(0)},${H - padBottom} Z`
  const gid = 'wgrad'
  const labelIdx = Array.from(new Set([0, Math.floor((points.length - 1) / 2), points.length - 1]))
  const last = points[points.length - 1]
  return (
    <svg viewBox={`0 0 ${W} ${H}`} className="w-full h-auto fl-fade-in" role="img"
      aria-label={points.map(p => `${p.label}: ${p.value} kg`).join(', ')}>
      <defs>
        <linearGradient id={gid} x1="0" y1="0" x2="0" y2="1">
          <stop offset="0%" stopColor="var(--color-brand)" stopOpacity="0.22" />
          <stop offset="100%" stopColor="var(--color-brand)" stopOpacity="0" />
        </linearGradient>
      </defs>
      {[0.25, 0.5, 0.75].map(f => (
        <line key={f} x1={padX} x2={W - padX} y1={padTop + f * (H - padTop - padBottom)} y2={padTop + f * (H - padTop - padBottom)}
          stroke="var(--ink-100)" strokeWidth="1" />
      ))}
      <path d={area} fill={`url(#${gid})`} />
      <path d={line} fill="none" stroke="var(--color-brand)" strokeWidth="2.5" strokeLinejoin="round" strokeLinecap="round" />
      {points.map((p, i) => i < points.length - 1 && (
        <circle key={i} cx={x(i)} cy={y(p.value)} r="2.5" fill="var(--color-surface)" stroke="var(--color-brand)" strokeWidth="1.5" />
      ))}
      <circle cx={x(points.length - 1)} cy={y(last.value)} r="9" fill="var(--color-brand)" opacity="0.18" />
      <circle cx={x(points.length - 1)} cy={y(last.value)} r="4.5" fill="var(--color-brand)" stroke="var(--color-surface)" strokeWidth="2" />
      {labelIdx.map(i => (
        <text key={i} x={x(i)} y={H - 4} fontSize="10" fill="var(--ink-500)"
          textAnchor={i === 0 ? 'start' : i === points.length - 1 ? 'end' : 'middle'}>{points[i].label}</text>
      ))}
    </svg>
  )
}

/** One workout: an icon from the plan's name, never a photo. */
function WorkoutRow({ name, booking, expanded, onToggle, done = false }: {
  name: string
  booking: BookingResponse
  expanded: boolean
  onToggle: () => void
  done?: boolean
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const Icon = workoutIcon(name)
  const minutes = Math.round((new Date(booking.scheduledEnd).getTime() - new Date(booking.scheduledStart).getTime()) / 60_000)
  return (
    <button type="button" aria-expanded={expanded} onClick={onToggle}
      className="w-full flex items-center gap-3.5 py-3.5 text-start active:opacity-70">
      <span className={`relative w-12 h-12 shrink-0 rounded-2xl flex items-center justify-center ${
        done ? 'bg-success-tint text-success' : 'bg-surface-tint-1 text-brand'
      }`}>
        <Icon className="w-[22px] h-[22px]" aria-hidden />
        {done && (
          <span className="absolute -bottom-1 -end-1 w-5 h-5 rounded-full bg-success-fill text-white flex items-center justify-center border-2 border-[var(--color-surface)]">
            <Check className="w-3 h-3" strokeWidth={3} />
          </span>
        )}
      </span>
      <span className="flex-1 min-w-0">
        <span dir="auto" className="block text-[15px] font-semibold text-ink-900 truncate text-start">{name}</span>
        <span className="block text-xs text-ink-700 mt-0.5">
          {fmt.date(booking.scheduledStart, { weekday: 'short', month: 'short', day: 'numeric' })}
          {' · '}{fmt.time(booking.scheduledStart, { hour: 'numeric', minute: '2-digit' })}
          {minutes > 0 && <> · {t('trainee.workouts.minutes', { count: minutes })}</>}
        </span>
        {booking.coachFullName && (
          <span className="block text-xs text-ink-500 mt-0.5 truncate">{t('trainee.workouts.withCoach', { name: booking.coachFullName })}</span>
        )}
      </span>
      <ChevronDown className={`w-4 h-4 text-ink-500 shrink-0 transition-transform duration-200 ${expanded ? 'rotate-180' : ''}`} aria-hidden />
    </button>
  )
}

function ExerciseList({ items }: { items: { name: string; detail: string }[] }) {
  return (
    <ul className="rounded-2xl border border-ink-100 divide-y divide-ink-100 overflow-hidden">
      {items.map((ex, i) => (
        <li key={i} className="flex justify-between gap-3 px-3.5 py-2.5 text-sm">
          <span className="text-ink-900 font-medium">{ex.name}</span>
          <span className="text-ink-500 tabular-nums whitespace-nowrap">{ex.detail}</span>
        </li>
      ))}
    </ul>
  )
}

function WorkoutsEmpty({ title, hint }: { title: string; hint: string }) {
  return (
    <div className="flex flex-col items-center text-center pt-10 pb-6">
      <span className="w-16 h-16 rounded-full bg-surface-tint-1 flex items-center justify-center" aria-hidden>
        <Activity className="w-7 h-7 text-brand" />
      </span>
      <p className="font-semibold text-ink-900 mt-4">{title}</p>
      <p className="text-sm text-ink-500 mt-1 max-w-[260px]">{hint}</p>
    </div>
  )
}

/** A number with its unit inside the field, and an icon in front. */
function UnitField({ icon: Icon, label, unit, value, onChange, required, step }: {
  icon: React.ComponentType<{ className?: string }>
  label: string
  unit: string
  value: string
  onChange: (v: string) => void
  required?: boolean
  step?: string
}) {
  const id = `uf-${label.replace(/\W+/g, '-')}`
  return (
    <div>
      <label htmlFor={id} className="text-sm font-medium text-ink-700 mb-1.5 block">
        {label}{required && <span className="text-red-600"> *</span>}
      </label>
      <div className="h-14 px-3.5 rounded-xl border border-ink-300 bg-surface flex items-center gap-2.5
                      focus-within:border-[var(--color-border-brand)] focus-within:ring-2 focus-within:ring-[var(--color-border-brand-subtle)]">
        <Icon className="w-[18px] h-[18px] text-brand shrink-0" aria-hidden />
        <input id={id} type="number" inputMode="decimal" min={0} step={step} required={required}
          value={value} onChange={e => onChange(e.target.value)}
          className="flex-1 min-w-0 bg-transparent text-lg font-semibold text-ink-900 outline-none tabular-nums" />
        <span className="text-sm text-ink-500">{unit}</span>
      </div>
    </div>
  )
}

function Sheet({ title, onClose, children }: { title: string; onClose: () => void; children: React.ReactNode }) {
  const { t } = useTranslation()
  return (
    <Dialog label={title} onClose={onClose}
      className="fixed inset-0 z-[60] bg-black/50 flex items-end justify-center fl-fade-in"
      onClick={e => { if (e.target === e.currentTarget) onClose() }}>
      <div className="w-full max-w-[430px] max-h-[90dvh] overflow-y-auto rounded-t-sheet bg-surface shadow-card-md px-5 fl-sheet-up"
        style={{ paddingBottom: 'max(20px, env(safe-area-inset-bottom))' }}>
        <div className="pt-2.5 flex justify-center" aria-hidden>
          <span className="w-10 h-1 rounded-full bg-ink-300" />
        </div>
        <div className="flex items-center justify-between pt-3 pb-4">
          <h2 className="text-lg font-bold text-ink-900">{title}</h2>
          <button type="button" onClick={onClose} aria-label={t('common.close')}
            className="w-10 h-10 -me-2 rounded-full flex items-center justify-center text-ink-900">
            <X className="w-5 h-5" />
          </button>
        </div>
        {children}
      </div>
    </Dialog>
  )
}
