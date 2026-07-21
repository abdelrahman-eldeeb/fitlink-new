import { useEffect, useState } from 'react'
import { ClipboardList } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { workoutsApi } from '../../api/workouts'
import { ApiError } from '../../api/client'
import type { ExerciseItem, TemplateResponse } from '../../types'

export function CoachTemplates() {
  const { profileId } = useAuth()
  const [templates, setTemplates] = useState<TemplateResponse[]>([])
  const [name, setName] = useState('')
  const [exercises, setExercises] = useState<ExerciseItem[]>([
    { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: 1 },
  ])
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  function load() {
    if (profileId) workoutsApi.listTemplates(profileId).then(setTemplates)
  }
  useEffect(load, [profileId])

  function updateExercise(index: number, patch: Partial<ExerciseItem>) {
    setExercises((prev) => prev.map((ex, i) => (i === index ? { ...ex, ...patch } : ex)))
  }

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSubmitting(true)
    setError(null)
    try {
      await workoutsApi.createTemplate(profileId, { name, exercises })
      setName('')
      setExercises([{ name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: 1 }])
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create template.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div>
      <TopHeader title="Workout Templates" subtitle="Reuse across clients without rebuilding" />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">New template</p>
          <form onSubmit={handleCreate} className="space-y-3">
            <TextField label="Template name" required value={name} onChange={(e) => setName(e.target.value)} placeholder="Beginner Full Body" />
            {exercises.map((ex, i) => (
              <input
                key={i}
                value={ex.name}
                onChange={(e) => updateExercise(i, { name: e.target.value })}
                placeholder={`Exercise ${i + 1}`}
                className="w-full h-10 px-3 rounded-lg border border-ink-300 text-sm outline-none"
              />
            ))}
            <button
              type="button"
              onClick={() => setExercises((prev) => [...prev, { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: prev.length + 1 }])}
              className="text-sm text-teal-700 font-semibold"
            >
              + Add exercise
            </button>
            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Saving…' : 'Save Template'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Your templates</p>
          {templates.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-teal-600" />} title="No templates yet" />
          ) : (
            <div className="space-y-2">
              {templates.map((t) => (
                <Card key={t.id}>
                  <p className="font-semibold text-ink-900">{t.name}</p>
                  <p className="text-xs text-ink-500">{t.exercises.length} exercises</p>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
