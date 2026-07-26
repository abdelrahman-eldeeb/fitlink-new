import { useEffect, useState } from 'react'
import { Scale, TrendingUp, ClipboardList, Dumbbell, Check, Paperclip } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField, TextArea } from '../../components/Fields'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { LineChart } from '../../components/LineChart'
import { useAuth } from '../../context/AuthContext'
import { healthApi } from '../../api/health'
import { workoutsApi } from '../../api/workouts'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type {
  ActivityLevel, HealthMetricResponse, HealthNoteResponse, NoteType,
  BookingResponse, WorkoutPlanResponse,
} from '../../types'

interface SessionPlan {
  booking: BookingResponse
  plan: WorkoutPlanResponse
}

const ACTIVITY_LEVELS: ActivityLevel[] = [
  'SEDENTARY', 'LIGHTLY_ACTIVE', 'MODERATELY_ACTIVE', 'VERY_ACTIVE', 'EXTRA_ACTIVE',
]

export function ClientHealth() {
  const { profileId } = useAuth()
  const [metrics, setMetrics]     = useState<HealthMetricResponse[]>([])
  const [notes, setNotes]         = useState<HealthNoteResponse[]>([])
  const [sessionPlans, setSessionPlans] = useState<SessionPlan[]>([])
  const [selectedPlanBookingId, setSelectedPlanBookingId] = useState<number | null>(null)
  const [loading, setLoading]     = useState(true)
  const [error, setError]         = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const [weightKg, setWeightKg]           = useState('')
  const [heightCm, setHeightCm]           = useState('')
  const [fitnessGoal, setFitnessGoal]     = useState('')
  const [activityLevel, setActivityLevel] = useState<ActivityLevel | ''>('')

  const [noteType, setNoteType]               = useState<NoteType>('INJURY')
  const [noteDescription, setNoteDescription] = useState('')
  const [notePdf, setNotePdf]                 = useState<File | null>(null)
  const [submittingNote, setSubmittingNote]   = useState(false)

  function loadAll() {
    if (!profileId) return
    setLoading(true)
    Promise.all([
      healthApi.getProgressSeries(profileId),
      healthApi.listNotes(profileId),
      bookingsApi.listForClient(profileId),
    ])
      .then(async ([m, n, bookings]) => {
        setMetrics(m); setNotes(n)
        const relevant = bookings.filter(b => b.status === 'CONFIRMED' || b.status === 'COMPLETED')
        const withPlans: SessionPlan[] = []
        await Promise.all(relevant.map(booking =>
          workoutsApi.getPlanForBooking(booking.id)
            .then(plan => { withPlans.push({ booking, plan }) })
            .catch(() => {})
        ))
        withPlans.sort((a, b) => new Date(b.booking.scheduledStart).getTime() - new Date(a.booking.scheduledStart).getTime())
        setSessionPlans(withPlans)
      })
      .finally(() => setLoading(false))
  }

  useEffect(loadAll, [profileId])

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
      setWeightKg(''); setHeightCm(''); setFitnessGoal(''); setActivityLevel('')
      loadAll()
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
      setNoteDescription(''); setNotePdf(null)
      loadAll()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not add note.')
    } finally { setSubmittingNote(false) }
  }

  if (loading) return <Spinner />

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

  return (
    <div>
      <TopHeader title="My Progress" showBack={false} />
      <div className="px-5 space-y-5 pb-8">
        {error && <ErrorBanner message={error} />}

        {/* Log metric form */}
        <Card>
          <p className="font-semibold text-ink-900 mb-3">Log a Health Metric</p>
          <form onSubmit={handleLogMetric} className="space-y-3">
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
              {ACTIVITY_LEVELS.map(lvl => (
                <option key={lvl} value={lvl}>{lvl.replace(/_/g, ' ')}</option>
              ))}
            </SelectField>
            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Saving…' : 'Save Metric'}
            </Button>
          </form>
        </Card>

        {/* Weight chart */}
        {weightPoints.length >= 2 && (
          <div>
            <p className="font-semibold text-ink-900 mb-2">Weight over time (kg)</p>
            <Card>
              <LineChart points={weightPoints} />
            </Card>
          </div>
        )}

        {/* Weight logs — same card format as BMR history */}
        <div>
          <p className="font-semibold text-ink-900 mb-2">Weight logs (kg)</p>
          {sorted.length === 0 ? (
            <EmptyState icon={<Scale className="w-6 h-6 text-teal-600" />} title="No weight logs yet" />
          ) : (
            <div className="space-y-2">
              {sorted.map(m => (
                <Card key={m.id} className="flex justify-between items-center">
                  <p className="text-xs text-ink-500">
                    {new Date(m.recordedAt).toLocaleDateString()}
                  </p>
                  <span className="text-lg font-bold text-teal-700">{m.weightKg} kg</span>
                </Card>
              ))}
            </div>
          )}
        </div>

        {/* BMR history */}
        <div>
          <p className="font-semibold text-ink-900 mb-2">BMR history (kcal/day)</p>
          {sorted.length === 0 ? (
            <EmptyState icon={<TrendingUp className="w-6 h-6 text-teal-600" />} title="No metrics logged yet" />
          ) : (
            <div className="space-y-2">
              {sorted.map(m => (
                <Card key={m.id} className="flex justify-between items-center">
                  <div>
                    <p className="text-sm font-medium text-ink-900">
                      {m.weightKg} kg · {m.heightCm} cm
                    </p>
                    <p className="text-xs text-ink-500">
                      {new Date(m.recordedAt).toLocaleDateString()}
                    </p>
                  </div>
                  <span className="text-lg font-bold text-teal-700">{m.bmr}</span>
                </Card>
              ))}
            </div>
          )}
          <p className="text-xs text-ink-500 mt-2">
            BMR (Basal Metabolic Rate) is the number of calories your body burns each day at
            complete rest, without any physical activity or exercise. These calories are used to
            support essential functions such as breathing, blood circulation, maintaining body
            temperature, and keeping your organs functioning. It serves as the foundation for
            estimating your daily calorie needs based on your activity level.
          </p>
        </div>

        {/* Add note */}
        <Card>
          <p className="font-semibold text-ink-900 mb-3">Add a Health Note</p>
          <form onSubmit={handleAddNote} className="space-y-3">
            <div className="flex gap-2">
              {(['INJURY', 'MEDICAL'] as NoteType[]).map(t => (
                <button key={t} type="button" onClick={() => setNoteType(t)}
                  className={`flex-1 h-10 rounded-pill text-sm font-medium border ${
                    noteType === t ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-300 text-ink-700'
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
                <p className="text-xs text-teal-700 mt-1 inline-flex items-center gap-1">
                  <Check className="w-3.5 h-3.5" /> {notePdf.name}
                </p>
              )}
            </label>
            <Button type="submit" fullWidth disabled={submittingNote}>
              {submittingNote ? 'Saving…' : 'Add Note'}
            </Button>
          </form>
        </Card>

        {/* Notes list */}
        <div>
          <p className="font-semibold text-ink-900 mb-2">Health Notes</p>
          {notes.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-teal-600" />} title="No notes yet" />
          ) : (
            <div className="space-y-2">
              {notes.map(n => (
                <Card key={n.id}>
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
                      className="text-xs text-teal-700 font-semibold mt-1 inline-flex items-center gap-1">
                      <Paperclip className="w-3.5 h-3.5" /> Download attachment
                    </a>
                  )}
                </Card>
              ))}
            </div>
          )}
        </div>

        {/* Workout plans — one per booked session your coach assigned one for */}
        <div>
          <p className="font-semibold text-ink-900 mb-2">Workout Plans</p>
          {sessionPlans.length === 0 ? (
            <EmptyState icon={<Dumbbell className="w-6 h-6 text-teal-600" />} title="No plans yet"
              description="Your coach hasn't assigned one for any of your sessions yet." />
          ) : (
            <div className="space-y-2">
              {sessionPlans.map(({ booking, plan }) => {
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
                      <span className="text-xs text-teal-600 font-semibold">{selected ? 'Hide ↑' : 'Open →'}</span>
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
        </div>
      </div>
    </div>
  )
}
