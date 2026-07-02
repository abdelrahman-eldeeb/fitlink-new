import { useEffect, useState } from 'react'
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
import { ApiError } from '../../api/client'
import type { ActivityLevel, HealthMetricResponse, HealthNoteResponse, NoteType, WorkoutPlanResponse } from '../../types'

const ACTIVITY_LEVELS: ActivityLevel[] = ['SEDENTARY', 'LIGHTLY_ACTIVE', 'MODERATELY_ACTIVE', 'VERY_ACTIVE', 'EXTRA_ACTIVE']

export function ClientHealth() {
  const { profileId } = useAuth()
  const [metrics, setMetrics] = useState<HealthMetricResponse[]>([])
  const [notes, setNotes] = useState<HealthNoteResponse[]>([])
  const [plan, setPlan] = useState<WorkoutPlanResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  const [weightKg, setWeightKg] = useState('')
  const [heightCm, setHeightCm] = useState('')
  const [fitnessGoal, setFitnessGoal] = useState('')
  const [activityLevel, setActivityLevel] = useState<ActivityLevel | ''>('')

  // US-09a — injury/medical notes with optional PDF attachment
  const [noteType, setNoteType] = useState<NoteType>('INJURY')
  const [noteDescription, setNoteDescription] = useState('')
  const [notePdf, setNotePdf] = useState<File | null>(null)
  const [submittingNote, setSubmittingNote] = useState(false)

  async function readFileAsBase64(file: File): Promise<string> {
    return new Promise((res, rej) => {
      const reader = new FileReader()
      reader.onload = () => res((reader.result as string).split(',')[1])
      reader.onerror = rej
      reader.readAsDataURL(file)
    })
  }

  function loadAll() {
    if (!profileId) return
    setLoading(true)
    Promise.all([
      healthApi.getProgressSeries(profileId),
      healthApi.listNotes(profileId),
      workoutsApi.getActivePlan(profileId).catch(() => null),
    ])
      .then(([m, n, p]) => {
        setMetrics(m)
        setNotes(n)
        setPlan(p)
      })
      .finally(() => setLoading(false))
  }

  useEffect(loadAll, [profileId])

  async function handleLogMetric(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSubmitting(true)
    setError(null)
    try {
      await healthApi.logMetric(profileId, {
        weightKg: Number(weightKg),
        heightCm: Number(heightCm),
        fitnessGoal: fitnessGoal || null,
        activityLevel: activityLevel || null,
        medicalInfo: null,
      })
      setWeightKg('')
      setHeightCm('')
      setFitnessGoal('')
      setActivityLevel('')
      loadAll()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not log metric.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleAddNote(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId || !noteDescription.trim()) return
    setSubmittingNote(true)
    setError(null)
    try {
      const pdfAttachment = notePdf ? await readFileAsBase64(notePdf) : null
      await healthApi.addNote(profileId, { noteType, description: noteDescription.trim(), pdfAttachment })
      setNoteDescription('')
      setNotePdf(null)
      loadAll()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not add note.')
    } finally {
      setSubmittingNote(false)
    }
  }

  if (loading) return <Spinner />

  // Oldest-first for the chart so time reads left-to-right naturally.
  const chartPoints = metrics.map((m) => ({
    label: new Date(m.recordedAt).toLocaleDateString(undefined, { month: 'short', day: 'numeric' }),
    value: m.bmr,
  }))

  return (
    <div>
      <TopHeader title="My Progress" showBack={false} />
      <div className="px-5 space-y-5">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Log a Health Metric</p>
          <form onSubmit={handleLogMetric} className="space-y-3">
            <div className="grid grid-cols-2 gap-3">
              <TextField label="Weight (kg)" type="number" required value={weightKg} onChange={(e) => setWeightKg(e.target.value)} />
              <TextField label="Height (cm)" type="number" required value={heightCm} onChange={(e) => setHeightCm(e.target.value)} />
            </div>
            <TextField label="Fitness goal (optional)" value={fitnessGoal} onChange={(e) => setFitnessGoal(e.target.value)} placeholder="Lose 5kg" />
            <SelectField label="Activity level (optional)" value={activityLevel} onChange={(e) => setActivityLevel(e.target.value as ActivityLevel)}>
              <option value="">Select…</option>
              {ACTIVITY_LEVELS.map((lvl) => (
                <option key={lvl} value={lvl}>
                  {lvl.replace('_', ' ')}
                </option>
              ))}
            </SelectField>
            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Saving…' : 'Save Metric'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">BMR over time (kcal/day)</p>
          <Card>
            <LineChart points={chartPoints} />
          </Card>
        </div>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Raw history</p>
          {metrics.length === 0 ? (
            <EmptyState icon="📈" title="No metrics logged yet" />
          ) : (
            <div className="space-y-2">
              {metrics
                .slice()
                .reverse()
                .map((m) => (
                  <Card key={m.id} className="flex justify-between items-center">
                    <div>
                      <p className="text-sm font-medium text-ink-900">
                        {m.weightKg}kg · {m.heightCm}cm
                      </p>
                      <p className="text-xs text-ink-500">{new Date(m.recordedAt).toLocaleDateString()}</p>
                    </div>
                    <span className="text-lg font-bold text-teal-700">{m.bmr}</span>
                  </Card>
                ))}
            </div>
          )}
        </div>

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Add a Health Note</p>
          <form onSubmit={handleAddNote} className="space-y-3">
            <div className="flex gap-2">
              {(['INJURY', 'MEDICAL'] as NoteType[]).map((t) => (
                <button
                  key={t}
                  type="button"
                  onClick={() => setNoteType(t)}
                  className={`flex-1 h-10 rounded-pill text-sm font-medium border ${
                    noteType === t ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-300 text-ink-700'
                  }`}
                >
                  {t === 'INJURY' ? 'Injury' : 'Medical'}
                </button>
              ))}
            </div>
            <TextArea
              label="Description"
              required
              value={noteDescription}
              onChange={(e) => setNoteDescription(e.target.value)}
              placeholder={noteType === 'INJURY' ? 'Mild lower back strain, avoid heavy deadlifts' : 'Allergic to penicillin'}
            />
            <label className="block">
              <span className="text-sm font-medium text-ink-700 mb-1.5 block">Attach PDF (optional)</span>
              <input
                type="file" accept=".pdf"
                onChange={(e) => setNotePdf(e.target.files?.[0] ?? null)}
                className="text-sm text-ink-700"
              />
              {notePdf && <p className="text-xs text-teal-700 mt-1">✓ {notePdf.name}</p>}
            </label>
            <Button type="submit" fullWidth disabled={submittingNote}>
              {submittingNote ? 'Saving…' : 'Add Note'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Health Notes</p>
          {notes.length === 0 ? (
            <EmptyState icon="📋" title="No notes yet" />
          ) : (
            <div className="space-y-2">
              {notes.map((n) => (
                <Card key={n.id}>
                  <div className="flex justify-between items-start">
                    <span
                      className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                        n.noteType === 'INJURY' ? 'bg-red-100 text-red-700' : 'bg-amber-100 text-amber-700'
                      }`}
                    >
                      {n.noteType}
                    </span>
                    <span className="text-xs text-ink-500">{new Date(n.recordedAt).toLocaleDateString()}</span>
                  </div>
                  <p className="text-sm text-ink-700 mt-2">{n.description}</p>
                  {n.pdfAttachment && n.pdfStatus !== 'REJECTED' && (
                    <a
                      href={`data:application/pdf;base64,${n.pdfAttachment}`}
                      download={`health-note-${n.id}.pdf`}
                      className="text-xs text-teal-700 font-semibold mt-1 inline-block"
                    >
                      📎 Download attachment
                      {n.pdfStatus === 'PENDING' && (
                        <span className="text-amber-600 ml-1">(pending admin review)</span>
                      )}
                    </a>
                  )}
                  {n.pdfAttachment && n.pdfStatus === 'REJECTED' && (
                    <div className="bg-red-50 rounded-xl p-2 mt-2">
                      <p className="text-xs font-semibold text-red-700">📎 Attachment rejected by admin</p>
                      {n.pdfRejection && <p className="text-xs text-red-600 mt-0.5">Reason: {n.pdfRejection}</p>}
                    </div>
                  )}
                </Card>
              ))}
            </div>
          )}
        </div>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Current Workout Plan</p>
          {!plan ? (
            <EmptyState icon="🏋️" title="No active plan" description="Your coach hasn't assigned one yet." />
          ) : (
            <Card>
              <p className="font-semibold text-ink-900">{plan.name}</p>
              {plan.notes && <p className="text-sm text-ink-500 mt-1">{plan.notes}</p>}
              <div className="mt-3 space-y-2">
                {plan.exercises.map((ex, i) => (
                  <div key={i} className="flex justify-between text-sm border-t border-ink-100 pt-2">
                    <span className="text-ink-900 font-medium">{ex.name}</span>
                    <span className="text-ink-500">
                      {ex.sets ?? '-'}×{ex.reps ?? '-'} · {ex.restSeconds ?? 0}s rest
                    </span>
                  </div>
                ))}
              </div>
            </Card>
          )}
        </div>
      </div>
    </div>
  )
}
