import { useState } from 'react'
import { Scale, ClipboardList, Dumbbell, Check, Paperclip, Plus, X } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField, TextArea } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { LineChart } from '../../components/LineChart'
import { DropdownSelect } from '../../components/DropdownSelect'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { BmrSummary } from '../../components/BmrSummary'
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
  const { profileId } = useAuth()
  const [selectedPlanBookingId, setSelectedPlanBookingId] = useState<number | null>(null)
  const { showToast } = useToast()
  const [selectedLogBookingId, setSelectedLogBookingId] = useState<number | null>(null)
  const [loggingBookingId, setLoggingBookingId] = useState<number | null>(null)
  const [logExercises, setLogExercises] = useState<LoggedExerciseItem[]>([])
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
    'Could not load your weight logs.',
  )

  const notesSection = useSection(
    () => (profileId ? healthApi.listNotes(profileId) : null),
    [profileId],
    [] as HealthNoteResponse[],
    'Could not load your health notes.',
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
    'Could not load your workouts.',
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
      showToast('Metric logged')
      setWeightKg(''); setHeightCm(''); setFitnessGoal(''); setActivityLevel('')
      metricsSection.reload()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not log metric.')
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
      showToast('Note added')
      setNoteDescription(''); setNotePdf(null)
      notesSection.reload()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not add note.')
    } finally { setSubmittingNote(false) }
  }

  function openLogForm(entry: SessionLog) {
    setLoggingBookingId(entry.booking.id)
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
      setError(err instanceof ApiError ? err.message : 'Could not save your workout log.')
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
      label: new Date(m.recordedAt).toLocaleDateString(undefined, {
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
      <TopHeader title="My Progress" />
      <div className="px-5 space-y-5 pb-8">
        {error && <ErrorBanner message={error} />}

        {/* Log metric form */}
        <CollapsibleSection title="Log a Health Metric"
          open={logMetricOpen} onOpenChange={setLogMetricOpen}>
          <form onSubmit={handleLogMetric} className="space-y-3 pt-3">
            <div className="grid grid-cols-2 gap-3">
              <TextField label="Weight (kg)" type="number" required
                value={weightKg} onChange={e => setWeightKg(e.target.value)} />
              <TextField label="Height (cm)" type="number" required
                value={heightCm} onChange={e => setHeightCm(e.target.value)} />
            </div>
            <TextField label="Fitness goal (optional)" value={fitnessGoal}
              onChange={e => setFitnessGoal(e.target.value)} placeholder="Lose 5 kg" />
            <SelectField label="Activity level (optional)" value={activityLevel}
              onChange={e => setActivityLevel(e.target.value as ActivityLevel)}>
              <option value="">Select…</option>
              {ACTIVITY_FACTORS.map(a => (
                <option key={a.level} value={a.level}>{a.label} — {a.blurb}</option>
              ))}
            </SelectField>
            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? 'Saving…' : 'Save Metric'}
            </Button>
          </form>
        </CollapsibleSection>

        {/* Weight chart + logs */}
        <CollapsibleSection title="Weight Logs">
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
                title="No weight logs yet"
                description="Log your weight and height to start tracking progress."
                action={{ label: 'Log a metric', onClick: () => setLogMetricOpen(true) }} />
            ) : (
              <div className="space-y-2">
                {sorted.map(m => (
                  <div key={m.id} className="border-t border-ink-100 pt-2 first:border-0 first:pt-0">
                    <div className="flex justify-between items-center">
                      <p className="text-xs text-ink-500">
                        {new Date(m.recordedAt).toLocaleDateString()}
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
                              {a.coachFullName} · {new Date(a.createdAt).toLocaleDateString()}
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

        {/* Add note */}
        <CollapsibleSection title="Add a Health Note"
          open={addNoteOpen} onOpenChange={setAddNoteOpen}>
          <form onSubmit={handleAddNote} className="space-y-3 pt-3">
            <div className="flex gap-2">
              {(['INJURY', 'MEDICAL'] as NoteType[]).map(t => (
                <button key={t} type="button" onClick={() => setNoteType(t)}
                  className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                    noteType === t ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                  }`}>
                  {t === 'INJURY' ? 'Injury' : 'Medical'}
                </button>
              ))}
            </div>
            <TextArea label="Description" required value={noteDescription}
              onChange={e => setNoteDescription(e.target.value)}
              placeholder={noteType === 'INJURY'
                ? 'Mild lower back strain, avoid heavy deadlifts'
                : 'Allergic to penicillin'} />
            <label className="block">
              <span className="text-sm font-medium text-ink-700 mb-1.5 block">
                Attach PDF (optional)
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
              {submittingNote ? 'Saving…' : 'Add Note'}
            </Button>
          </form>
        </CollapsibleSection>

        {/* Notes list */}
        <CollapsibleSection title="Health Notes">
          <div className="pt-3">
            <SectionBody section={notesSection} skeleton={<SkeletonRows rows={3} />}>
            {notes.length === 0 ? (
              <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />}
                title="No notes yet"
                description="Jot down how you're feeling, injuries, or anything your coach should know."
                action={{ label: 'Add a note', onClick: () => setAddNoteOpen(true) }} />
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
                        {new Date(n.recordedAt).toLocaleDateString()}
                      </span>
                    </div>
                    <p className="text-sm text-ink-700 mt-2">{n.description}</p>
                    {(n as any).pdfAttachment && (
                      <a href={`data:application/pdf;base64,${(n as any).pdfAttachment}`}
                        download={`health-note-${n.id}.pdf`}
                        className="text-xs text-brand font-semibold mt-1 inline-flex items-center gap-1">
                        <Paperclip className="w-3.5 h-3.5" /> Download attachment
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
        <CollapsibleSection title="Upcoming Workouts">
          <div className="pt-3">
            <SectionBody section={sessionsSection} rows={2}>
            {upcomingPlans.length === 0 ? (
              <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />} title="No plans yet"
                description="Your coach hasn't assigned one for any of your sessions yet." />
            ) : (
              <div className="space-y-2">
                {upcomingPlans.map(({ booking, plan }) => {
                  const selected = selectedPlanBookingId === booking.id
                  return (
                    <Card key={booking.id}>
                      <button className="w-full flex justify-between items-center text-left"
                        onClick={() => setSelectedPlanBookingId(selected ? null : booking.id)}>
                        <div>
                          <p className="text-sm font-semibold text-ink-900">{plan.name}</p>
                          <p className="text-xs text-ink-500">
                            {new Date(booking.scheduledStart).toLocaleDateString(undefined, {
                              weekday: 'short', month: 'short', day: 'numeric',
                            })}
                            {' · '}{booking.status === 'COMPLETED' ? 'Completed' : 'Upcoming'}
                          </p>
                        </div>
                        <span className="text-xs text-brand font-semibold">{selected ? 'Hide ↑' : 'Open →'}</span>
                      </button>

                      <button className="text-xs text-brand font-semibold mt-2"
                        onClick={() => openLogForm(logEntryFor(booking, plan))}>
                        Log this workout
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
          </div>
        </CollapsibleSection>

        {/* US-56 — client's own exercise log per session, only for coaches
            who've opted in and once the session has started. A day picker
            since this is "look through a specific criteria" (which session),
            not a show-everything section. */}
        {completedLogs.length > 0 && (() => {
          const selected = completedLogs.find(e => e.booking.id === selectedLogBookingId) ?? completedLogs[0]
          const { booking, log } = selected
          return (
            <CollapsibleSection title="Completed Workouts">
              <div className="pt-3">
                <DropdownSelect
                  value={selected.booking.id}
                  onChange={id => setSelectedLogBookingId(id)}
                  options={completedLogs.map(e => ({
                    value: e.booking.id,
                    label: new Date(e.booking.scheduledStart).toLocaleDateString(undefined, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    }),
                  }))}
                />
                <div className="mt-3">
                  <div className="flex justify-between items-start">
                    <p className="text-xs text-ink-500">
                      {booking.status === 'COMPLETED' ? 'Completed' : 'In progress'}
                      {log && ` · Logged ${new Date(log.updatedAt ?? log.createdAt).toLocaleDateString()}`}
                    </p>
                    <button className="text-xs text-brand font-semibold whitespace-nowrap"
                      onClick={() => openLogForm(selected)}>
                      {log ? 'Edit log' : 'Log this workout'}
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
            </CollapsibleSection>
          )
        })()}
      </div>

      {/* Log-workout form modal */}
      {loggingBookingId !== null && (
        <div className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900 mb-3">Log your workout</p>
            <div className="space-y-3">
              {logExercises.map((ex, i) => (
                <div key={i} className="border border-ink-100 rounded-xl p-3 space-y-2">
                  <div className="flex items-center gap-2">
                    <div className="flex-1">
                      <TextField label="Exercise" value={ex.name}
                        onChange={e => updateLogExercise(i, { name: e.target.value })}
                        placeholder="e.g. Squats" />
                    </div>
                    <button type="button" onClick={() => removeLogExerciseRow(i)}
                      className="mt-6 p-2 text-ink-400 hover:text-red-600">
                      <X className="w-4 h-4" />
                    </button>
                  </div>
                  <div className="grid grid-cols-3 gap-2">
                    <TextField label="Sets" type="number" min={0}
                      value={ex.sets ?? ''}
                      onChange={e => updateLogExercise(i, { sets: e.target.value ? Number(e.target.value) : null })} />
                    <TextField label="Reps" type="number" min={0}
                      value={ex.reps ?? ''}
                      onChange={e => updateLogExercise(i, { reps: e.target.value ? Number(e.target.value) : null })} />
                    <TextField label="Weight (kg)" type="number" min={0} step="0.5"
                      value={ex.weight ?? ''}
                      onChange={e => updateLogExercise(i, { weight: e.target.value ? Number(e.target.value) : null })} />
                  </div>
                  <TextField label="Notes (optional)" value={ex.notes ?? ''}
                    onChange={e => updateLogExercise(i, { notes: e.target.value || null })}
                    placeholder="How did it feel?" />
                </div>
              ))}
            </div>
            <button type="button" onClick={addLogExerciseRow}
              className="w-full h-10 mt-3 rounded-card border-2 border-dashed border-ink-200 text-sm
                         font-semibold text-brand flex items-center justify-center gap-1.5">
              <Plus className="w-4 h-4" /> Add exercise
            </button>
            {error && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mt-3">
                {error}
              </div>
            )}
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => { setLoggingBookingId(null); setError(null) }}>
                Cancel
              </Button>
              <Button className="flex-1 h-11" loading={submittingLog} onClick={handleSubmitLog}>
                {submittingLog ? 'Saving…' : 'Save Log'}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
