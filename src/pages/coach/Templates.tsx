import { useEffect, useState } from 'react'
import { ClipboardList } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { workoutsApi } from '../../api/workouts'
import { ApiError } from '../../api/client'
import type { ExerciseItem, TemplateResponse } from '../../types'

export function CoachTemplates() {
  const { profileId } = useAuth()
  const [templates, setTemplates] = useState<TemplateResponse[]>([])
  const { showToast } = useToast()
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
      showToast('Template created')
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
            <TextField id="template-name" label="Template name" required value={name} onChange={(e) => setName(e.target.value)} placeholder="Beginner Full Body" />
            {/* sets/reps/rest were always stored, but the form only asked for a
                name and silently saved 3x10 — the coach sets them here now. */}
            {exercises.map((ex, i) => (
              <div key={i} className="space-y-2 border-t border-ink-100 pt-3 first:border-0 first:pt-0">
                <input
                  value={ex.name}
                  onChange={(e) => updateExercise(i, { name: e.target.value })}
                  placeholder={`Exercise ${i + 1}`}
                  className="w-full h-10 px-3 rounded-lg border border-ink-300 text-sm outline-none
                             focus:border-border-brand"
                />
                <div className="grid grid-cols-3 gap-2">
                  {([
                    { key: 'sets' as const, label: 'Sets', min: 1 },
                    { key: 'reps' as const, label: 'Reps', min: 1 },
                    { key: 'restSeconds' as const, label: 'Rest (s)', min: 0 },
                  ]).map(f => (
                    <label key={f.key} className="block">
                      <span className="text-[11px] font-medium text-ink-500 mb-1 block">{f.label}</span>
                      <input
                        type="number" min={f.min}
                        value={ex[f.key] ?? ''}
                        onChange={(e) => updateExercise(i, {
                          [f.key]: e.target.value === '' ? null : Number(e.target.value),
                        })}
                        className="w-full h-10 px-3 rounded-lg border border-ink-300 text-sm outline-none
                                   focus:border-border-brand"
                      />
                    </label>
                  ))}
                </div>
                {exercises.length > 1 && (
                  <button type="button"
                    onClick={() => setExercises(prev => prev
                      .filter((_, j) => j !== i)
                      .map((x, j) => ({ ...x, orderIndex: j + 1 })))}
                    className="text-xs text-ink-500">
                    Remove exercise
                  </button>
                )}
              </div>
            ))}
            <button
              type="button"
              onClick={() => setExercises((prev) => [...prev, { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: prev.length + 1 }])}
              className="text-sm text-brand font-semibold"
            >
              + Add exercise
            </button>
            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? 'Saving…' : 'Save Template'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Your templates</p>
          {templates.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title="No templates yet"
              description="Build one once and reuse it across every client."
              action={{ label: 'Build a template', onClick: () => {
                const field = document.getElementById('template-name')
                field?.scrollIntoView({ behavior: 'smooth', block: 'center' })
                field?.focus({ preventScroll: true })
              } }} />
          ) : (
            <div className="space-y-2">
              {templates.map((t) => (
                <Card key={t.id}>
                  <p className="font-semibold text-ink-900">{t.name}</p>
                  <p className="text-xs text-ink-500">{t.exercises.length} exercises</p>
                  <div className="mt-2 space-y-1">
                    {t.exercises.map((ex, i) => (
                      <div key={i} className="flex justify-between text-xs">
                        <span className="text-ink-700">{ex.name}</span>
                        <span className="text-ink-500">
                          {ex.sets ?? '-'}×{ex.reps ?? '-'} · {ex.restSeconds ?? 0}s rest
                        </span>
                      </div>
                    ))}
                  </div>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
