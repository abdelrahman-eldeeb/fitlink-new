import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { workoutsApi } from '../../api/workouts'
import { ApiError } from '../../api/client'
import type { ExerciseItem, TemplateResponse, WorkoutPlanResponse } from '../../types'

export function CoachClientWorkoutPlan() {
  const { clientProfileId } = useParams()
  const { profileId } = useAuth()
  const [currentPlan, setCurrentPlan] = useState<WorkoutPlanResponse | null>(null)
  const [templates, setTemplates] = useState<TemplateResponse[]>([])
  const [planName, setPlanName] = useState('')
  const [notes, setNotes] = useState('')
  const [exercises, setExercises] = useState<ExerciseItem[]>([
    { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: 1 },
  ])
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    if (!clientProfileId) return
    workoutsApi.getActivePlan(Number(clientProfileId)).then(setCurrentPlan).catch(() => setCurrentPlan(null))
    if (profileId) workoutsApi.listTemplates(profileId).then(setTemplates)
  }, [clientProfileId, profileId])

  function updateExercise(index: number, patch: Partial<ExerciseItem>) {
    setExercises((prev) => prev.map((ex, i) => (i === index ? { ...ex, ...patch } : ex)))
  }

  function addExerciseRow() {
    setExercises((prev) => [...prev, { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: prev.length + 1 }])
  }

  async function handleCreatePlan(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId || !clientProfileId) return
    setSubmitting(true)
    setError(null)
    try {
      // Creating a new plan automatically deactivates whatever was active
      // before - a client only ever has one active plan at a time.
      const plan = await workoutsApi.createPlan(profileId, {
        clientProfileId: Number(clientProfileId),
        name: planName,
        notes: notes || null,
        exercises,
      })
      setCurrentPlan(plan)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create plan.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleApplyTemplate(templateId: number) {
    if (!profileId || !clientProfileId) return
    setSubmitting(true)
    setError(null)
    try {
      const plan = await workoutsApi.applyTemplate(profileId, { templateId, clientProfileId: Number(clientProfileId) })
      setCurrentPlan(plan)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not apply template.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div>
      <TopHeader title="Workout Plan" subtitle="For this client" />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        {currentPlan && (
          <Card className="border-teal-200 bg-teal-50">
            <p className="text-xs font-semibold text-teal-700 uppercase">Currently Active</p>
            <p className="font-semibold text-ink-900 mt-1">{currentPlan.name}</p>
            <p className="text-xs text-ink-500">{currentPlan.exercises.length} exercises</p>
          </Card>
        )}

        {templates.length > 0 && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">Apply a template instead</p>
            <div className="space-y-2">
              {templates.map((t) => (
                <button
                  key={t.id}
                  onClick={() => handleApplyTemplate(t.id)}
                  disabled={submitting}
                  className="w-full text-left p-3 rounded-xl border border-ink-100 hover:border-teal-300"
                >
                  <p className="text-sm font-medium text-ink-900">{t.name}</p>
                  <p className="text-xs text-ink-500">{t.exercises.length} exercises</p>
                </button>
              ))}
            </div>
          </Card>
        )}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Or build a new plan</p>
          <form onSubmit={handleCreatePlan} className="space-y-3">
            <TextField label="Plan name" required value={planName} onChange={(e) => setPlanName(e.target.value)} placeholder="Week 1 - Foundations" />
            <TextArea label="Notes" value={notes} onChange={(e) => setNotes(e.target.value)} placeholder="Focus on form" />

            <p className="text-sm font-medium text-ink-700">Exercises</p>
            {exercises.map((ex, i) => (
              <div key={i} className="grid grid-cols-4 gap-2 items-end border-b border-ink-100 pb-3">
                <input
                  value={ex.name}
                  onChange={(e) => updateExercise(i, { name: e.target.value })}
                  placeholder="Squat"
                  className="col-span-4 h-10 px-3 rounded-lg border border-ink-300 text-sm outline-none"
                />
                <input
                  type="number"
                  value={ex.sets ?? ''}
                  onChange={(e) => updateExercise(i, { sets: Number(e.target.value) })}
                  placeholder="Sets"
                  className="h-10 px-2 rounded-lg border border-ink-300 text-sm outline-none"
                />
                <input
                  type="number"
                  value={ex.reps ?? ''}
                  onChange={(e) => updateExercise(i, { reps: Number(e.target.value) })}
                  placeholder="Reps"
                  className="h-10 px-2 rounded-lg border border-ink-300 text-sm outline-none"
                />
                <input
                  type="number"
                  value={ex.restSeconds ?? ''}
                  onChange={(e) => updateExercise(i, { restSeconds: Number(e.target.value) })}
                  placeholder="Rest(s)"
                  className="h-10 px-2 rounded-lg border border-ink-300 text-sm outline-none"
                />
              </div>
            ))}
            <button type="button" onClick={addExerciseRow} className="text-sm text-teal-700 font-semibold">
              + Add exercise
            </button>

            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Saving…' : 'Assign Plan'}
            </Button>
          </form>
        </Card>
      </div>
    </div>
  )
}
