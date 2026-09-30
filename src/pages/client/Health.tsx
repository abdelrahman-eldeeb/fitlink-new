import { useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Scale, ClipboardList, Dumbbell, Check, Paperclip, Plus, X } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField, TextArea } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { LineChart } from '../../components/LineChart'
import { DropdownSelect } from '../../components/DropdownSelect'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { BmrSummary } from '../../components/BmrSummary'
import { MyRuns } from '../../components/MyRuns'
import { HealthSteps } from '../../components/HealthSteps'
import { SectionBody } from '../../components/SectionBody'
import { SkeletonChart, SkeletonRows } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { ACTIVITY_FACTORS } from '../../lib/bmr'
import { useSection } from '../../lib/useSection'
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

export function ClientHealth() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  /* One Workouts section, two tabs — the plans a coach has set and the
     sessions already logged. They used to be two separate collapsibles
     ("Upcoming workouts" and "Workouts") sitting one above the other, which
     read as two unrelated features rather than two views of the same thing. */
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

  /* Three independent regions. This page used to open with one Promise.all over
     every endpoint below — including a per-booking fan-out for plans and logs —
     so the weight chart waited on however many sessions the client had ever
     booked, and one dead endpoint blanked the lot. Each region now loads, fails
     and retries on its own, and the two forms render immediately because they
     need no data at all. */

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

  const metrics = metricsSection.data.metrics
  const annotationsByMetric = metricsSection.data.annotations
  const notes = notesSection.data
  const sessionPlans = sessionsSection.data.plans
  const sessionLogs = sessionsSection.data.logs

  // Controlled so the empty states below can open the form that fills them.
  const [logMetricOpen, setLogMetricOpen] = useState(false)
  const [addNoteOpen, setAddNoteOpen]     = useState(false)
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

  // Weight chart points — oldest first so time reads left-to-right
  const weightPoints = [...metrics]
    .sort((a, b) => new Date(a.recordedAt).getTime() - new Date(b.recordedAt).getTime())
    .map(m => ({
      label: fmt.date(m.recordedAt, {
        month: 'short', day: 'numeric',
      }),
      value: m.weightKg,
    }))

  const sorted = [...metrics].sort(
    (a, b) => new Date(b.recordedAt).getTime() - new Date(a.recordedAt).getTime()
  )

  // Only the most recent BMR is shown now — the per-entry history is gone.
  const latestMetric = sorted[0] ?? null

  return (
    <div>
      <TopHeader title={t('client.profile.myProgress.title')} />
      <div className="px-5 space-y-5 pb-8">
        {error && <ErrorBanner message={error} />}

        {/* Log metric form */}
        <CollapsibleSection title={t('client.health.logMetric')}
          open={logMetricOpen} onOpenChange={setLogMetricOpen}>
          <form onSubmit={handleLogMetric} className="space-y-3 pt-3">
            <div className="grid grid-cols-2 gap-3">
              <TextField label={t('client.workouts.weightKg')} type="number" required
                value={weightKg} onChange={e => setWeightKg(e.target.value)} />
              <TextField label={t('client.health.heightCm')} type="number" required
                value={heightCm} onChange={e => setHeightCm(e.target.value)} />
            </div>
            <TextField label={t('client.health.fitnessGoal')} value={fitnessGoal}
              onChange={e => setFitnessGoal(e.target.value)} placeholder={t('client.health.fitnessGoalPlaceholder')} />
            <SelectField label={t('client.health.activityLevel')} value={activityLevel}
              onChange={e => setActivityLevel(e.target.value as ActivityLevel)}>
              <option value="">{t('client.health.selectPlaceholder')}</option>
              {ACTIVITY_FACTORS.map(a => (
                <option key={a.level} value={a.level}>{t(a.labelKey)} — {t(a.blurbKey)}</option>
              ))}
            </SelectField>
            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? t('common.saving') : t('client.health.saveMetric')}
            </Button>
          </form>
        </CollapsibleSection>

        {/* Weight chart + logs */}
        <CollapsibleSection title={t('client.health.weightLogs')}>
          <div className="pt-3 space-y-3">
            {/* Loads into a chart over dated rows, not a card list. */}
            <SectionBody section={metricsSection} skeleton={<SkeletonChart rows={3} />}>
            {latestMetric && (
              <BmrSummary bmr={latestMetric.bmr} activityLevel={latestMetric.activityLevel} />
            )}

            {weightPoints.length >= 2 && (
              <div className="border border-ink-100 rounded-card p-3">
                <LineChart points={weightPoints} />
              </div>
            )}
            {sorted.length === 0 ? (
              <EmptyState icon={<Scale className="w-6 h-6 text-brand" />}
                title={t('client.health.noWeightLogs')}
                description={t('client.health.noWeightLogsHint')}
                action={{ label: t('client.health.logAMetric'), onClick: () => setLogMetricOpen(true) }} />
            ) : (
              <div className="space-y-2">
                {sorted.map(m => (
                  <div key={m.id} className="border-t border-ink-100 pt-2 first:border-0 first:pt-0">
                    <div className="flex justify-between items-center">
                      <p className="text-xs text-ink-500">
                        {fmt.date(m.recordedAt)}
                      </p>
                      <span className="text-lg font-bold text-brand">{m.weightKg} kg</span>
                    </div>
                    {/* Coach annotations lived under BMR History — they follow the
                        metric here so removing that section doesn't hide them. */}
                    {(annotationsByMetric[m.id] ?? []).length > 0 && (
                      <div className="mt-2 space-y-1.5">
                        {annotationsByMetric[m.id].map(a => (
                          <div key={a.id} className="bg-surface-tint-1 rounded-xl px-3 py-2">
                            <p className="text-xs text-ink-700">{a.text}</p>
                            <p className="text-[10px] text-ink-400 mt-0.5">
                              {a.coachFullName} · {fmt.date(a.createdAt)}
                            </p>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>
                ))}
              </div>
            )}
            </SectionBody>
          </div>
        </CollapsibleSection>

        {/* Notes: viewing and adding in one place. These used to be two
            collapsibles — "Add a Health Note" above "Health Notes" — so
            recording an injury meant opening one section and then scrolling to
            another to check it landed. */}
        <CollapsibleSection title={t('coach.clientDetail.healthNotes')}>
          <div className="pt-3">

            <button type="button" onClick={() => setAddNoteOpen(o => !o)}
              className="w-full h-11 rounded-pill text-sm font-semibold border border-border-brand text-brand mb-3">
              {t(addNoteOpen ? 'common.cancel' : 'client.health.addANote')}
            </button>

            {addNoteOpen && (
              <div className="mb-4 pb-4 border-b border-ink-100">
            <form onSubmit={handleAddNote} className="space-y-3 pt-3">
              <div className="flex gap-2">
                {/* `nt`, not `t` — the loop variable used to shadow the translator. */}
                {(['INJURY', 'MEDICAL'] as NoteType[]).map(nt => (
                  <button key={nt} type="button" onClick={() => setNoteType(nt)}
                    className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                      noteType === nt ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                    }`}>
                    {t(nt === 'INJURY' ? 'client.health.injury' : 'client.health.medical')}
                  </button>
                ))}
              </div>
              <TextArea label={t('gym.memberships.description').replace(' (optional)', '')} required value={noteDescription}
                onChange={e => setNoteDescription(e.target.value)}
                placeholder={t(noteType === 'INJURY'
                  ? 'client.health.injuryPlaceholder'
                  : 'client.health.medicalPlaceholder')} />
              <label className="block">
                <span className="text-sm font-medium text-ink-700 mb-1.5 block">
                  {t('client.health.attachPdf')}
                </span>
                <input type="file" accept=".pdf"
                  onChange={e => setNotePdf(e.target.files?.[0] ?? null)}
                  className="text-sm text-ink-700" />
                {notePdf && (
                  <p className="text-xs text-brand mt-1 inline-flex items-center gap-1">
                    <Check className="w-3.5 h-3.5" /> {notePdf.name}
                  </p>
                )}
              </label>
              <Button type="submit" fullWidth loading={submittingNote}>
                {submittingNote ? t('common.saving') : t('client.health.addNoteButton')}
              </Button>
            </form>
              </div>
            )}

            <SectionBody section={notesSection} skeleton={<SkeletonRows rows={3} />}>
            {notes.length === 0 ? (
              <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />}
                title={t('client.health.noNotes')}
                description={t('client.health.noNotesHint')}
                action={{ label: t('client.health.addANote'), onClick: () => setAddNoteOpen(true) }} />
            ) : (
              <div className="space-y-2">
                {notes.map(n => (
                  <div key={n.id} className="border-t border-ink-100 pt-2 first:border-0 first:pt-0">
                    <div className="flex justify-between items-start">
                      <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                        n.noteType === 'INJURY' ? 'bg-red-100 text-red-700' : 'bg-amber-100 text-amber-700'
                      }`}>
                        {n.noteType}
                      </span>
                      <span className="text-xs text-ink-500">
                        {fmt.date(n.recordedAt)}
                      </span>
                    </div>
                    <p className="text-sm text-ink-700 mt-2">{n.description}</p>
                    {(n as any).pdfAttachment && (
                      <a href={fileSrc((n as any).pdfAttachment)}
                        download={`health-note-${n.id}.pdf`}
                        target="_blank" rel="noopener noreferrer"
                        className="text-xs text-brand font-semibold mt-1 inline-flex items-center gap-1">
                        <Paperclip className="w-3.5 h-3.5" /> {t('client.health.downloadAttachment')}
                      </a>
                    )}
                  </div>
                ))}
              </div>
            )}
            </SectionBody>
          </div>
        </CollapsibleSection>

        {/* Workout plans — one per booked session your coach assigned one for */}
        <CollapsibleSection title={t('client.health.workoutsSection')}>
          <div className="pt-3">

            {/* Upcoming | Completed — same pill toggle as My Bookings, so the
                two places a client looks at their sessions behave alike. */}
            <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-3">
              {(['upcoming', 'completed'] as const).map(tab => (
                <button key={tab} onClick={() => setWorkoutTab(tab)}
                  className={`flex-1 py-1.5 text-sm font-semibold rounded-full transition-colors ${
                    workoutTab === tab ? 'bg-surface text-ink-900 shadow-sm' : 'text-ink-500'
                  }`}>
                  {t(tab === 'upcoming' ? 'bookings.tab.upcoming' : 'bookings.tab.completed')}
                </button>
              ))}
            </div>

            {workoutTab === 'upcoming' && (
            <SectionBody section={sessionsSection} rows={2}>
            {upcomingPlans.length === 0 ? (
              <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />} title={t('client.health.noPlans')}
                description={t('client.health.noPlansHint')} />
            ) : (
              <div className="space-y-2">
                {upcomingPlans.map(({ booking, plan }) => {
                  const selected = selectedPlanBookingId === booking.id
                  return (
                    <Card key={booking.id}>
                      <button className="w-full flex justify-between items-center text-start"
                        onClick={() => setSelectedPlanBookingId(selected ? null : booking.id)}>
                        <div>
                          <p className="text-sm font-semibold text-ink-900">{plan.name}</p>
                          <p className="text-xs text-ink-500">
                            {fmt.date(booking.scheduledStart, {
                              weekday: 'short', month: 'short', day: 'numeric',
                            })}
                            {' · '}{t(booking.status === 'COMPLETED' ? 'bookings.tab.completed' : 'bookings.tab.upcoming')}
                          </p>
                        </div>
                        <span className="text-xs text-brand font-semibold">{t(selected ? 'coach.clientDetail.hide' : 'coach.clientDetail.open')}</span>
                      </button>

                      <button className="text-xs text-brand font-semibold mt-2"
                        onClick={() => openLogForm(logEntryFor(booking, plan))}>
                        {t('client.workouts.logWorkout')}
                      </button>

                      {selected && (
                        <div className="mt-3 pt-3 border-t border-ink-100">
                          {plan.notes && <p className="text-sm text-ink-500 mb-2">{plan.notes}</p>}
                          <div className="space-y-2">
                            {plan.exercises.map((ex, i) => (
                              <div key={i} className="flex justify-between text-sm border-t border-ink-100 pt-2 first:border-0 first:pt-0">
                                <span className="text-ink-900 font-medium">{ex.name}</span>
                                <span className="text-ink-500">
                                  {ex.sets ?? '-'}×{ex.reps ?? '-'} · {ex.restSeconds ?? 0}s rest
                                </span>
                              </div>
                            ))}
                          </div>
                        </div>
                      )}
                    </Card>
                  )
                })}
              </div>
            )}
            </SectionBody>
            )}

            {/* US-56 — client's own exercise log per session, only for coaches
                who've opted in and once the session has started. A day picker
                since this is "look through a specific criteria" (which
                session), not a show-everything section. */}
            {workoutTab === 'completed' && (
              completedLogs.length === 0 ? (
                <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />}
                  title={t('client.health.noCompletedWorkouts')}
                  description={t('client.health.noCompletedWorkoutsHint')} />
              ) : (() => {
          const selected = completedLogs.find(e => e.booking.id === selectedLogBookingId) ?? completedLogs[0]
          const { booking, log } = selected
          return (
              <div>
                <DropdownSelect
                  value={selected.booking.id}
                  onChange={id => setSelectedLogBookingId(id)}
                  options={completedLogs.map(e => ({
                    value: e.booking.id,
                    label: fmt.date(e.booking.scheduledStart, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    }),
                  }))}
                />
                <div className="mt-3">
                  <div className="flex justify-between items-start">
                    <p className="text-xs text-ink-500">
                      {t(booking.status === 'COMPLETED' ? 'bookings.tab.completed' : 'client.health.inProgress')}
                      {log && ` · ${t('client.health.loggedOn', { date: fmt.date(log.updatedAt ?? log.createdAt) })}`}
                    </p>
                    <button className="text-xs text-brand font-semibold whitespace-nowrap"
                      onClick={() => openLogForm(selected)}>
                      {t(log ? 'client.workouts.editLog' : 'client.workouts.logWorkout')}
                    </button>
                  </div>
                  {log && log.exercises.length > 0 && (
                    <div className="mt-3 pt-3 border-t border-ink-100 space-y-2">
                      {log.exercises.map((ex, i) => (
                        <div key={i} className="flex justify-between text-sm">
                          <span className="text-ink-900 font-medium">{ex.name}</span>
                          <span className="text-ink-500">
                            {ex.sets ?? '-'}×{ex.reps ?? '-'}{ex.weight != null ? ` · ${ex.weight}kg` : ''}
                          </span>
                        </div>
                      ))}
                    </div>
                  )}
                </div>
              </div>
          )
        })())}
          </div>
        </CollapsibleSection>

        {/* Health & Steps — the phone's own step count (Apple Health / Health
            Connect). Always rendered: in a browser it says where it works. */}
        <HealthSteps />

        {/* My Runs. Last because it is the only section that depends on an
            outside service: it renders nothing at all on a deployment without
            Strava credentials, and a section that can vanish should not leave
            a hole in the middle of the page. */}
        <MyRuns />
      </div>

      {/* Log-workout form modal */}
      {loggingBookingId !== null && (
        <Dialog label={t('client.workouts.logTitle')}
          onClose={() => { setLoggingBookingId(null); setError(null) }}
          className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900 mb-1">{t('client.workouts.logTitle')}</p>
            <p className="text-xs text-ink-500 mb-3">
              {t(prefilledFromPlan ? 'client.workouts.logPrefilledHint' : 'client.workouts.logHint')}
            </p>
            <div className="space-y-3">
              {logExercises.map((ex, i) => (
                <div key={i} className="border border-ink-100 rounded-xl p-3 space-y-2">
                  <div className="flex items-center gap-2">
                    <div className="flex-1">
                      <TextField label={t('client.workouts.exercise')} value={ex.name}
                        onChange={e => updateLogExercise(i, { name: e.target.value })}
                        placeholder="e.g. Squats" />
                    </div>
                    <button type="button" onClick={() => removeLogExerciseRow(i)}
                      className="mt-6 p-2 text-ink-400 hover:text-red-600">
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
              className="w-full h-10 mt-3 rounded-card border-2 border-dashed border-ink-200 text-sm
                         font-semibold text-brand flex items-center justify-center gap-1.5">
              <Plus className="w-4 h-4" /> {t('client.workouts.addExercise')}
            </button>
            {error && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mt-3">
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
