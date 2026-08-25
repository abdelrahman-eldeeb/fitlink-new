import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Dumbbell, Plus, X, Lock } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { workoutsApi } from '../../api/workouts'
import { ApiError } from '../../api/client'
import type {
  BookingResponse, LoggedExerciseItem, WorkoutLogResponse, WorkoutPlanResponse,
} from '../../types'

interface SessionEntry {
  booking: BookingResponse
  plan: WorkoutPlanResponse | null
  log: WorkoutLogResponse | null
}

/**
 * Whether the session happened online.
 *
 * deliveryMode is the slot's own flag and the authoritative one; sessionType is
 * the legacy fallback, where only the old value spells out IN_PERSON. Same
 * check My Bookings makes.
 */
function isOnline(b: BookingResponse) {
  return b.deliveryMode ? b.deliveryMode === 'ONLINE' : b.sessionType.includes('ONLINE')
}

/**
 * An online session with no plan can't be logged — mirrors the server's rule in
 * WorkoutLogServiceImpl.requireLoggableWithoutPlan.
 *
 * An online session *is* the plan, so a missing one is the coach's failure, not
 * something for the client to write up themselves; the platform refunds them
 * for it instead. In person there is a real session to record either way.
 */
function blockedForMissingOnlinePlan(e: SessionEntry) {
  return e.plan == null && isOnline(e.booking)
}

function sessionLabel(fmt: ReturnType<typeof useFormat>, b: BookingResponse) {
  return fmt.date(b.scheduledStart, { weekday: 'short', month: 'short', day: 'numeric' })
}

export function ClientWorkouts() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [entries, setEntries] = useState<SessionEntry[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  const [loggingId, setLoggingId] = useState<number | null>(null)
  const [logExercises, setLogExercises] = useState<LoggedExerciseItem[]>([])
  const [prefilledFromPlan, setPrefilledFromPlan] = useState(false)
  const [submitting, setSubmitting] = useState(false)
  const [formError, setFormError] = useState<string | null>(null)
  const { showToast } = useToast()

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    bookingsApi.listForClient(profileId)
      .then(async bookings => {
        /* Same gate the server applies: a session can be logged once it has
           started, whether or not the coach has marked it complete. */
        const started = bookings.filter(b =>
          (b.status === 'COMPLETED' || b.status === 'CONFIRMED')
          && new Date(b.scheduledStart) <= new Date())

        const loaded = await Promise.all(started.map(async booking => ({
          booking,
          plan: await workoutsApi.getPlanForBooking(booking.id).catch(() => null),
          log: await workoutsApi.getLogForBooking(booking.id).catch(() => null),
        })))
        loaded.sort((a, b) =>
          new Date(b.booking.scheduledStart).getTime() - new Date(a.booking.scheduledStart).getTime())
        setEntries(loaded)
      })
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('client.workouts.loadFailed')))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  /**
   * Opens the form seeded with the best starting point available.
   *
   * An existing log wins, then the coach's plan, then a blank row. Seeding from
   * the plan is the point of this screen: the client confirms what they were
   * given and adjusts the sets and reps they actually managed, rather than
   * retyping the whole programme to change one number.
   */
  function openLog(e: SessionEntry) {
    setFormError(null)
    setLoggingId(e.booking.id)
    if (e.log) {
      setLogExercises(e.log.exercises.map(ex => ({ ...ex })))
      setPrefilledFromPlan(false)
    } else if (e.plan) {
      setLogExercises(e.plan.exercises.map(ex => ({
        name: ex.name, sets: ex.sets, reps: ex.reps,
        weight: null, notes: ex.notes, orderIndex: ex.orderIndex,
      })))
      setPrefilledFromPlan(true)
    } else {
      setLogExercises([{ name: '', sets: null, reps: null, weight: null, notes: null, orderIndex: 0 }])
      setPrefilledFromPlan(false)
    }
  }

  function updateRow(i: number, patch: Partial<LoggedExerciseItem>) {
    setLogExercises(prev => prev.map((ex, j) => (j === i ? { ...ex, ...patch } : ex)))
  }
  function addRow() {
    setLogExercises(prev => [...prev,
      { name: '', sets: null, reps: null, weight: null, notes: null, orderIndex: prev.length }])
  }
  function removeRow(i: number) {
    setLogExercises(prev => prev.filter((_, j) => j !== i))
  }

  async function handleSubmit() {
    if (!profileId || loggingId === null) return
    const cleaned = logExercises
      .filter(ex => ex.name.trim())
      .map((ex, i) => ({ ...ex, name: ex.name.trim(), orderIndex: i }))
    if (cleaned.length === 0) {
      setFormError(t('client.workouts.needExercise'))
      return
    }
    setSubmitting(true); setFormError(null)
    try {
      const saved = await workoutsApi.submitLog(profileId, loggingId, { exercises: cleaned })
      setEntries(prev => prev.map(e => (e.booking.id === loggingId ? { ...e, log: saved } : e)))
      setLoggingId(null)
      showToast(t('client.workouts.logged'))
    } catch (err) {
      setFormError(err instanceof ApiError ? err.message : t('client.workouts.saveFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  if (loading) return (
    <div>
      <TopHeader title={t('client.profile.workouts.title')} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title={t('client.profile.workouts.title')} subtitle={t('client.workouts.subtitle')} />
      {loadError && (
        <ErrorBanner message={loadError}
          onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />
      )}
      <div className="px-5 pb-8">
        {entries.length === 0 ? (
          <EmptyState icon={<Dumbbell className="w-6 h-6 text-brand" />}
            title={t('client.workouts.empty')}
            description={t('client.workouts.emptyHint')}
            action={{ label: t('client.home.findCoach'), to: '/client/explore' }} />
        ) : (
          <div className="space-y-3">
            {entries.map(e => {
              const { booking, plan, log } = e
              const blocked = blockedForMissingOnlinePlan(e)
              return (
                <Card key={booking.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{sessionLabel(fmt, booking)}</p>
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                      log ? 'bg-surface-tint-2 text-brand' : 'bg-ink-100 text-ink-500'
                    }`}>
                      {t(log ? 'client.workouts.statusLogged' : 'client.workouts.statusNotLogged')}
                    </span>
                  </div>
                  <p className="text-sm text-ink-500">
                    {t(isOnline(booking) ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
                    {plan ? ` · Coach's plan: ${plan.name}` : ' · No coach plan'}
                  </p>

                  {log && log.exercises.length > 0 && (
                    <div className="mt-2 pt-2 border-t border-ink-100 space-y-1.5">
                      {log.exercises.map((ex, i) => (
                        <div key={i} className="flex justify-between text-sm">
                          <span className="text-ink-900 font-medium">{ex.name}</span>
                          <span className="text-ink-500">
                            {ex.sets ?? '-'}×{ex.reps ?? '-'}
                            {ex.weight != null ? ` · ${ex.weight}kg` : ''}
                          </span>
                        </div>
                      ))}
                    </div>
                  )}

                  {/* An online session with no plan is the coach's failure, and
                      the client is compensated for it — so say that rather than
                      offering a log that the server would refuse anyway. */}
                  {blocked && !log ? (
                    <p className="text-xs text-ink-500 mt-2 inline-flex items-start gap-1.5">
                      <Lock className="w-3.5 h-3.5 mt-px flex-shrink-0 text-ink-400" />
                      An online session needs a plan from your coach. There's nothing to log
                      against — you're refunded automatically when a plan is missing.
                    </p>
                  ) : (
                    <button onClick={() => openLog(e)}
                      className="text-xs text-brand font-semibold mt-2">
                      {t(log ? 'client.workouts.editLog' : plan ? 'client.workouts.logCoachPlan' : 'client.workouts.logWorkout')}
                    </button>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>

      {loggingId !== null && (
        <div className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900 mb-1">{t('client.workouts.logTitle')}</p>
            {prefilledFromPlan ? (
              <p className="text-xs text-ink-500 mb-3">
                Filled in from your coach's plan. Change the sets, reps and weight to what you
                actually did, and add or remove exercises.
              </p>
            ) : (
              <p className="text-xs text-ink-500 mb-3">{t('client.workouts.logHint')}</p>
            )}
            <div className="space-y-3">
              {logExercises.map((ex, i) => (
                <div key={i} className="border border-ink-100 rounded-xl p-3 space-y-2">
                  <div className="flex items-center gap-2">
                    <div className="flex-1">
                      <TextField label={t('client.workouts.exercise')} value={ex.name}
                        onChange={e => updateRow(i, { name: e.target.value })}
                        placeholder="e.g. Squats" />
                    </div>
                    <button type="button" onClick={() => removeRow(i)}
                      className="mt-6 p-2 text-ink-400 hover:text-red-600">
                      <X className="w-4 h-4" />
                    </button>
                  </div>
                  <div className="grid grid-cols-3 gap-2">
                    <TextField label={t('client.workouts.sets')} type="number" min={0} value={ex.sets ?? ''}
                      onChange={e => updateRow(i, { sets: e.target.value ? Number(e.target.value) : null })} />
                    <TextField label={t('client.workouts.reps')} type="number" min={0} value={ex.reps ?? ''}
                      onChange={e => updateRow(i, { reps: e.target.value ? Number(e.target.value) : null })} />
                    <TextField label={t('client.workouts.weightKg')} type="number" min={0} step="0.5" value={ex.weight ?? ''}
                      onChange={e => updateRow(i, { weight: e.target.value ? Number(e.target.value) : null })} />
                  </div>
                  <TextField label={t('client.workouts.notesOptional')} value={ex.notes ?? ''}
                    onChange={e => updateRow(i, { notes: e.target.value || null })}
                    placeholder={t('client.workouts.howDidItFeel')} />
                </div>
              ))}
            </div>
            <button type="button" onClick={addRow}
              className="w-full h-10 mt-3 rounded-card border-2 border-dashed border-ink-200 text-sm
                         font-semibold text-brand flex items-center justify-center gap-1.5">
              <Plus className="w-4 h-4" /> {t('client.workouts.addExercise')}
            </button>
            {formError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mt-3">
                {formError}
              </div>
            )}
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11"
                onClick={() => { setLoggingId(null); setFormError(null) }}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={submitting} onClick={handleSubmit}>
                {submitting ? t('common.saving') : t('client.workouts.saveLog')}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
