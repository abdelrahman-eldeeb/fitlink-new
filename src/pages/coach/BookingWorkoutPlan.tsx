import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useParams } from 'react-router-dom'
import { AlertTriangle } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { workoutsApi } from '../../api/workouts'
import { bookingsApi } from '../../api/bookings'
import { healthApi } from '../../api/health'
import { ApiError } from '../../api/client'
import type { BookingResponse, ExerciseItem, HealthNoteResponse, TemplateResponse, WorkoutPlanResponse } from '../../types'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'


const BLANK_EXERCISES: ExerciseItem[] = [
  { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: 1 },
]

export function CoachBookingWorkoutPlan() {
  const { t } = useTranslation()
  const { bookingId } = useParams()
  const { profileId } = useAuth()
  const [booking, setBooking] = useState<BookingResponse | null>(null)
  const { showToast } = useToast()
  const [plan, setPlan] = useState<WorkoutPlanResponse | null>(null)
  const [templates, setTemplates] = useState<TemplateResponse[]>([])
  const [planMode, setPlanMode] = useState<'TEMPLATE' | 'BUILD'>('TEMPLATE')
  const [openTemplateId, setOpenTemplateId] = useState<number | null>(null)
  const [limitations, setLimitations] = useState<HealthNoteResponse[]>([])
  const [planName, setPlanName] = useState('')
  const [notes, setNotes] = useState('')
  const [exercises, setExercises] = useState<ExerciseItem[]>(BLANK_EXERCISES)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!bookingId) return
    setLoading(true)
    Promise.all([
      bookingsApi.getById(Number(bookingId)),
      workoutsApi.getPlanForBooking(Number(bookingId)).catch(() => null),
    ]).then(([b, p]) => {
      setBooking(b)
      setPlan(p)
      if (p) {
        setPlanName(p.name)
        setNotes(p.notes ?? '')
        setExercises(p.exercises)
      }
      // US-25b — surface injury/medical notes before the coach builds a plan.
      healthApi.listNotes(b.clientProfileId)
        .then(notes => setLimitations(notes.filter(n => n.noteType === 'INJURY' || n.noteType === 'MEDICAL')))
        .catch(() => {})
    }).finally(() => setLoading(false))
    if (profileId) workoutsApi.listTemplates(profileId).then(setTemplates)
  }, [bookingId, profileId])

  const editable = booking?.status === 'CONFIRMED'

  // Unsaved = the build form differs from the plan last saved (or from the
  // blank form when there is none yet). Applying a template saves at once.
  const baseline = plan
    ? { name: plan.name, notes: plan.notes ?? '', exercises: plan.exercises }
    : { name: '', notes: '', exercises: BLANK_EXERCISES }
  const dirty = !loading && editable
    && JSON.stringify({ name: planName, notes, exercises }) !== JSON.stringify(baseline)
  const { prompt: unsavedPrompt } = useUnsavedChangesGuard(dirty)

  // A coach with no templates saved shouldn't land on an empty list — send
  // them to the build form and let them switch back if they make one later.
  useEffect(() => {
    if (templates.length === 0) setPlanMode('BUILD')
  }, [templates.length])

  function updateExercise(index: number, patch: Partial<ExerciseItem>) {
    setExercises((prev) => prev.map((ex, i) => (i === index ? { ...ex, ...patch } : ex)))
  }

  function addExerciseRow() {
    setExercises((prev) => [...prev, { name: '', sets: 3, reps: 10, restSeconds: 60, notes: null, orderIndex: prev.length + 1 }])
  }

  async function handleSavePlan(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId || !bookingId) return
    setSubmitting(true)
    setError(null)
    try {
      const saved = await workoutsApi.assignPlan(profileId, Number(bookingId), {
        name: planName,
        notes: notes || null,
        exercises,
      })
      showToast(t('coach.plan.assigned'))
      setPlan(saved)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.plan.saveFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleApplyTemplate(templateId: number) {
    if (!profileId || !bookingId) return
    setSubmitting(true)
    setError(null)
    try {
      const saved = await workoutsApi.applyTemplate(profileId, Number(bookingId), { templateId })
      setPlan(saved)
      setPlanName(saved.name)
      setNotes(saved.notes ?? '')
      setExercises(saved.exercises)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.plan.applyFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-4"><Skeleton className="h-5 w-40 rounded-full" /><SkeletonList rows={3} /></div>
    </div>
  )
  if (!booking) return <ErrorBanner message={t('coach.plan.notFound')} />

  return (
    <div>
      {unsavedPrompt}
      <TopHeader title={t('coach.plan.title')} subtitle={booking.clientFullName} />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        {limitations.length > 0 && (
          <Card className="border-red-200 bg-red-50">
            <p className="text-sm font-semibold text-red-700 inline-flex items-center gap-1.5">
              <AlertTriangle className="w-4 h-4" /> Injuries &amp; limitations to consider
            </p>
            <div className="mt-2 space-y-1.5">
              {limitations.map(n => (
                <div key={n.id} className="text-sm text-red-700">
                  <span className="text-xs font-semibold uppercase">{n.noteType}</span>
                  {' — '}{n.description}
                </div>
              ))}
            </div>
          </Card>
        )}

        {!editable && (
          <Card className="border-amber-200 bg-amber-50">
            <p className="text-sm font-semibold text-amber-700">
              {t(booking.status === 'COMPLETED' ? 'coach.plan.sessionCompleted' : 'coach.plan.sessionEnded')} {t('coach.plan.planLocked')}
              still be viewed but no longer edited.
            </p>
          </Card>
        )}

        {!editable ? (
          plan ? (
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
          ) : (
            <Card><p className="text-sm text-ink-500">{t('coach.plan.none')}</p></Card>
          )
        ) : (
          <>
            {plan && (
              <Card className="border-border-brand-subtle bg-surface-tint-1">
                <p className="text-xs font-semibold text-brand uppercase">{t('coach.plan.currentlyAssigned')}</p>
                <p className="font-semibold text-ink-900 mt-1">{plan.name}</p>
                <p className="text-xs text-ink-500">{plan.exercises.length} exercises</p>
              </Card>
            )}

            {/* Two ways to set a plan, chosen explicitly. They used to sit
                stacked on the page, so the template list read as a footnote to
                the build form rather than an equal option. */}
            <div className="flex gap-2">
              {([
                { v: 'TEMPLATE' as const, label: t('coach.plan.applyTemplate') },
                { v: 'BUILD' as const, label: plan ? t('coach.plan.editPlan') : t('coach.plan.buildNew') },
              ]).map(o => (
                <button key={o.v} type="button" onClick={() => setPlanMode(o.v)}
                  className={`flex-1 h-11 rounded-pill text-sm font-medium border transition-colors ${
                    planMode === o.v
                      ? 'bg-brand-fill text-on-fill border-border-brand'
                      : 'border-ink-300 text-ink-700'
                  }`}>
                  {o.label}
                </button>
              ))}
            </div>

            {planMode === 'TEMPLATE' && (
              <Card>
                {templates.length === 0 ? (
                  <>
                    <p className="text-sm text-ink-500">
                      {t('coach.plan.noTemplates')}
                    </p>
                    <Link to="/coach/templates"
                      className="text-xs font-semibold text-brand mt-2 inline-block">
                      Create one →
                    </Link>
                  </>
                ) : (
                  <>
                    <p className="font-semibold text-ink-900 mb-2">{t('coach.templates.yours')}</p>
                    <p className="text-xs text-ink-500 mb-3">
                      {t('coach.plan.openToPreview')}
                    </p>
                    <div className="space-y-2">
                      {templates.map((tpl) => (
                        <div key={tpl.id} className="rounded-xl border border-ink-100">
                          {/* Expanding rather than applying on tap: applying
                              overwrites whatever plan the client already has,
                              so it shouldn't happen from a single blind tap. */}
                          <button
                            onClick={() => setOpenTemplateId(openTemplateId === tpl.id ? null : tpl.id)}
                            className="w-full text-start p-3">
                            <p className="text-sm font-medium text-ink-900">{tpl.name}</p>
                            <p className="text-xs text-ink-500">
                              {t('coach.plan.exerciseCount', { count: tpl.exercises.length })}
                              {' · '}{t(openTemplateId === tpl.id ? 'coach.plan.hide' : 'common.view')}
                            </p>
                          </button>

                          {openTemplateId === tpl.id && (
                            <div className="px-3 pb-3">
                              <div className="space-y-1.5 border-t border-ink-100 pt-2">
                                {tpl.exercises.map((ex, i) => (
                                  <div key={i} className="flex justify-between gap-3 text-xs">
                                    <span className="text-ink-900 font-medium">{ex.name}</span>
                                    <span className="text-ink-500 whitespace-nowrap">
                                      {ex.sets ?? '-'}×{ex.reps ?? '-'} · {ex.restSeconds ?? 0}s
                                    </span>
                                  </div>
                                ))}
                              </div>
                              {tpl.exercises.some(ex => ex.notes) && (
                                <div className="mt-2 space-y-0.5">
                                  {tpl.exercises.filter(ex => ex.notes).map((ex, i) => (
                                    <p key={i} className="text-[11px] text-ink-400">
                                      {ex.name}: {ex.notes}
                                    </p>
                                  ))}
                                </div>
                              )}
                              <Button fullWidth className="mt-3 h-10"
                                loading={submitting}
                                onClick={() => handleApplyTemplate(tpl.id)}>
                                {t(plan ? 'coach.plan.replaceWithTemplate' : 'coach.plan.applyToClient')}
                              </Button>
                            </div>
                          )}
                        </div>
                      ))}
                    </div>
                  </>
                )}
              </Card>
            )}

            {planMode === 'BUILD' && (
            <Card>
              <p className="font-semibold text-ink-900 mb-3">{t(plan ? 'coach.plan.editPlan' : 'coach.plan.buildNew')}</p>
              <form onSubmit={handleSavePlan} className="space-y-3">
                <TextField label={t('coach.plan.planName')} required value={planName} onChange={(e) => setPlanName(e.target.value)} placeholder={t('coach.plan.planNamePlaceholder')} />
                <TextArea label={t('coach.plan.notes')} value={notes} onChange={(e) => setNotes(e.target.value)} placeholder={t('coach.plan.notesPlaceholder')} />

                <p className="text-sm font-medium text-ink-700">{t('coach.plan.exercises')}</p>
                {exercises.map((ex, i) => (
                  <div key={i} className="grid grid-cols-4 gap-2 items-end border-b border-ink-100 pb-3">
                    <input
                      value={ex.name}
                      onChange={(e) => updateExercise(i, { name: e.target.value })}
                      placeholder={t('coach.plan.exercisePlaceholder')}
                      className="col-span-4 h-10 px-3 rounded-lg border border-ink-300 text-sm outline-none"
                    />
                    <input
                      type="number"
                      value={ex.sets ?? ''}
                      onChange={(e) => updateExercise(i, { sets: Number(e.target.value) })}
                      placeholder={t('client.workouts.sets')}
                      className="h-10 px-2 rounded-lg border border-ink-300 text-sm outline-none"
                    />
                    <input
                      type="number"
                      value={ex.reps ?? ''}
                      onChange={(e) => updateExercise(i, { reps: Number(e.target.value) })}
                      placeholder={t('client.workouts.reps')}
                      className="h-10 px-2 rounded-lg border border-ink-300 text-sm outline-none"
                    />
                    <input
                      type="number"
                      value={ex.restSeconds ?? ''}
                      onChange={(e) => updateExercise(i, { restSeconds: Number(e.target.value) })}
                      placeholder={t('coach.templates.rest')}
                      className="h-10 px-2 rounded-lg border border-ink-300 text-sm outline-none"
                    />
                  </div>
                ))}
                <button type="button" onClick={addExerciseRow} className="text-sm text-brand font-semibold">
                  + Add exercise
                </button>

                <Button type="submit" fullWidth loading={submitting}>
                  {submitting ? t('common.saving') : plan ? t('coach.plan.saveChanges') : t('coach.plan.assignPlan')}
                </Button>
              </form>
            </Card>
            )}
          </>
        )}
      </div>
    </div>
  )
}
