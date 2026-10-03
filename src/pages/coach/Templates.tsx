import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ClipboardList, Plus, Trash2 } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { SectionLabel } from '../../components/CoachUI'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { ConfirmModal } from '../../components/ConfirmModal'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { workoutsApi } from '../../api/workouts'
import { ApiError } from '../../api/client'
import type { ExerciseItem, TemplateResponse } from '../../types'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'


const BLANK_EXERCISES: ExerciseItem[] = [
  { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: 1 },
]

export function CoachTemplates() {
  const { t } = useTranslation()
  const { profileId } = useAuth()
  const [templates, setTemplates] = useState<TemplateResponse[]>([])
  const { showToast } = useToast()
  const [name, setName] = useState('')
  const [exercises, setExercises] = useState<ExerciseItem[]>(BLANK_EXERCISES)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [deleteTarget, setDeleteTarget] = useState<TemplateResponse | null>(null)
  const [deleting, setDeleting] = useState(false)
  // The create form, once it differs from blank. It is cleared on create.
  const dirty = name.trim() !== '' || JSON.stringify(exercises) !== JSON.stringify(BLANK_EXERCISES)
  const { prompt: unsavedPrompt } = useUnsavedChangesGuard(dirty)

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
      showToast(t('coach.templates.created'))
      setName('')
      setExercises(BLANK_EXERCISES)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.templates.createFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleDelete() {
    if (!profileId || deleteTarget === null) return
    setDeleting(true)
    setError(null)
    try {
      await workoutsApi.deleteTemplate(profileId, deleteTarget.id)
      showToast(t('coach.templates.deleted'))
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.templates.deleteFailed'))
    } finally {
      setDeleteTarget(null)
      setDeleting(false)
    }
  }

  return (
    <div>
      {unsavedPrompt}
      <TopHeader title={t('coach.templates.title')} subtitle={t('coach.templates.subtitle')} />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}

        <form onSubmit={handleCreate}>
          <h2 className="text-base font-bold text-ink-900 mb-3">{t('coach.templates.newTemplate')}</h2>
          <TextField id="template-name" label={t('coach.templates.name')} required value={name} onChange={(e) => setName(e.target.value)} placeholder={t('coach.templates.namePlaceholder')} />

          <SectionLabel className="mt-6 mb-2">{t('coach.templates.exercises')}</SectionLabel>
          {/* sets/reps/rest were always stored, but the form only asked for a
              name and silently saved 3x10 — the coach sets them here now. */}
          <ol>
            {exercises.map((ex, i) => (
              <li key={i} className="py-3 border-b border-ink-100 last:border-0">
                <div className="flex items-center gap-2.5">
                  <span aria-hidden className="w-7 h-7 shrink-0 rounded-full bg-surface-tint-1 text-brand-strong text-xs font-bold
                                               flex items-center justify-center tabular-nums">{i + 1}</span>
                  {/* Required: an unnamed exercise used to save, and a client's
                      plan built from it would show a blank line. */}
                  <input
                    required
                    value={ex.name}
                    onChange={(e) => updateExercise(i, { name: e.target.value })}
                    placeholder={t('coach.templates.exerciseN', { n: i + 1 })}
                    aria-label={t('coach.templates.exerciseN', { n: i + 1 })}
                    className="flex-1 min-w-0 h-11 px-3 rounded-xl border border-ink-200 bg-surface text-base text-ink-900
                               placeholder:text-ink-500 outline-none focus:border-border-brand"
                  />
                  {exercises.length > 1 && (
                    <button type="button"
                      aria-label={t('coach.templates.removeExercise')}
                      onClick={() => setExercises(prev => prev
                        .filter((_, j) => j !== i)
                        .map((x, j) => ({ ...x, orderIndex: j + 1 })))}
                      className="w-11 h-11 shrink-0 -me-2 flex items-center justify-center text-ink-500 active:text-red-600">
                      <Trash2 className="w-[18px] h-[18px]" aria-hidden />
                    </button>
                  )}
                </div>
                <div className="grid grid-cols-3 gap-2 mt-2 ps-[38px]">
                  {([
                    { key: 'sets' as const, label: t('client.workouts.sets'), min: 1 },
                    { key: 'reps' as const, label: t('client.workouts.reps'), min: 1 },
                    { key: 'restSeconds' as const, label: t('coach.templates.rest'), min: 0 },
                  ]).map(f => (
                    <label key={f.key} className="block">
                      <span className="text-[11px] font-medium text-ink-500 mb-1 block">{f.label}</span>
                      <input
                        type="number" min={f.min} inputMode="numeric"
                        value={ex[f.key] ?? ''}
                        onChange={(e) => updateExercise(i, {
                          [f.key]: e.target.value === '' ? null : Number(e.target.value),
                        })}
                        className="w-full h-10 px-3 rounded-lg border border-ink-200 bg-surface text-base text-ink-900
                                   tabular-nums outline-none focus:border-border-brand"
                      />
                    </label>
                  ))}
                </div>
              </li>
            ))}
          </ol>
          <button
            type="button"
            onClick={() => setExercises((prev) => [...prev, { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: prev.length + 1 }])}
            className="h-11 inline-flex items-center gap-1.5 text-sm text-brand font-semibold"
          >
            <Plus className="w-4 h-4" aria-hidden /> {t('coach.templates.addExerciseLabel')}
          </button>
          <Button type="submit" fullWidth loading={submitting} className="mt-2">
            {submitting ? t('common.saving') : t('coach.templates.save')}
          </Button>
        </form>

        <section className="mt-9">
          <SectionLabel className="mb-1">{t('coach.templates.yours')}</SectionLabel>
          {templates.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title={t('coach.templates.empty')}
              description={t('coach.templates.emptyHint')}
              action={{ label: t('coach.templates.build'), onClick: () => {
                const field = document.getElementById('template-name')
                field?.scrollIntoView({ behavior: 'smooth', block: 'center' })
                field?.focus({ preventScroll: true })
              } }} />
          ) : (
            <ul>
              {templates.map((tpl) => (
                <li key={tpl.id} className="py-3.5 border-b border-ink-100 last:border-0">
                  <div className="flex items-start gap-3">
                    <ClipboardList className="w-5 h-5 text-brand shrink-0 mt-0.5" aria-hidden />
                    <div className="min-w-0 flex-1">
                      <p className="font-semibold text-ink-900 leading-snug">{tpl.name}</p>
                      <p className="text-xs text-ink-500 mt-0.5">
                        {t('coach.templates.exerciseCount', { count: tpl.exercises.length })}
                      </p>
                      <ul className="mt-2 space-y-1">
                        {tpl.exercises.map((ex, i) => (
                          <li key={i} className="flex justify-between gap-3 text-xs">
                            <span className="text-ink-700 truncate">{ex.name}</span>
                            <span className="text-ink-500 tabular-nums shrink-0">
                              {ex.sets ?? '-'}×{ex.reps ?? '-'} · {t('coach.templates.restShort', { seconds: ex.restSeconds ?? 0 })}
                            </span>
                          </li>
                        ))}
                      </ul>
                    </div>
                    <button type="button" onClick={() => setDeleteTarget(tpl)}
                      aria-label={t('coach.templates.deleteLabel', { name: tpl.name })}
                      className="w-11 h-11 -my-2.5 -me-2 shrink-0 flex items-center justify-center text-ink-500 active:text-red-600">
                      <Trash2 className="w-[18px] h-[18px]" aria-hidden />
                    </button>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>

      <ConfirmModal
        open={deleteTarget !== null}
        title={t('coach.templates.deleteTitle', { name: deleteTarget?.name ?? '' })}
        message={t('coach.templates.deleteMessage')}
        confirmLabel={t('common.delete')}
        destructive
        busy={deleting}
        onCancel={() => setDeleteTarget(null)}
        onConfirm={handleDelete}
      />
    </div>
  )
}
