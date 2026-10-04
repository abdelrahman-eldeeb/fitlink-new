import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Apple, CalendarPlus, CheckCircle2, Salad } from 'lucide-react'
import { useFormat } from '../../lib/format'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge } from '../../components/Badge'
import { Segmented } from '../../components/Segmented'
import { DayStrip } from '../../components/DayStrip'
import { TextArea } from '../../components/Fields'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { DietFoodList } from '../../components/DietFoodEditor'
import { useAuth } from '../../context/AuthContext'
import { nutritionApi } from '../../api/nutrition'
import { GroceryPanel } from './Grocery'
import { ApiError } from '../../api/client'
import type { DietDayResponse, DietFoodItem, DietPlanResponse } from '../../types'

type Bucket = 'UPCOMING' | 'COMPLETED' | 'UNUSED'
const BUCKETS: Bucket[] = ['UPCOMING', 'COMPLETED', 'UNUSED']

/**
 * The day the user means, in their own timezone.
 *
 * `toISOString()` would convert to UTC first, which in Egypt's +02:00/+03:00
 * hands back yesterday's date for anything before 2am — so a plan logged late
 * at night would land on the wrong day.
 */
function isoDate(d: Date) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

/** Upcoming reads as "waiting on you", which is the same amber every other
 *  pending thing in the app uses; unused is spent, so it greys out. */
const bucketTone = (b: Bucket) =>
  b === 'COMPLETED' ? 'teal' : b === 'UNUSED' ? 'gray' : 'amber'

/**
 * The meals half of the diet screen: pick a date, then that day carries one
 * plan, either the coach's or the client's own food log.
 *
 * <p>The three buckets are cut from the server's `bucket` field rather than
 * recomputed here, so the list and the rules that govern editing can't disagree.
 *
 * <p>Renders no header — the shell below owns that and the Meals/Groceries
 * strip under it.
 */
function MealsPanel() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const { showToast } = useToast()

  const [selectedDate, setSelectedDate] = useState(() => isoDate(new Date()))
  const [day, setDay] = useState<DietDayResponse | null>(null)
  const [dayLoading, setDayLoading] = useState(true)
  const [plans, setPlans] = useState<DietPlanResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [tab, setTab] = useState<Bucket>('UPCOMING')
  const [busy, setBusy] = useState(false)

  // Log-your-own editor
  const [title, setTitle] = useState('')
  const [notes, setNotes] = useState('')
  const [items, setItems] = useState<DietFoodItem[]>([])
  const [formError, setFormError] = useState<string | null>(null)

  // Ask-my-coach sheet
  const [requesting, setRequesting] = useState(false)
  const [requestNote, setRequestNote] = useState('')

  // Copy-an-unused-day sheet

  const reload = useCallback(() => setReloadKey(k => k + 1), [])

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    nutritionApi.listPlans(profileId)
      .then(setPlans)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('client.diet.loadFailed')))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  useEffect(() => {
    if (!profileId || !selectedDate) return
    setDayLoading(true)
    nutritionApi.getDay(profileId, selectedDate)
      .then(setDay)
      .catch(() => setDay(null))
      .finally(() => setDayLoading(false))
  }, [profileId, selectedDate, reloadKey])

  const dayLabel = (iso: string) =>
    fmt.date(`${iso}T12:00:00`, { weekday: 'short', month: 'short', day: 'numeric' })

  async function handleRequest() {
    if (!profileId) return
    setBusy(true)
    try {
      await nutritionApi.requestCoachPlan(profileId, {
        planDate: selectedDate,
        note: requestNote.trim() || null,
      })
      setRequesting(false); setRequestNote('')
      showToast(t('client.diet.requestSent'))
      reload()
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('client.diet.requestFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function run(action: () => Promise<unknown>, successKey: string) {
    if (!profileId) return
    setBusy(true)
    try {
      await action()
      showToast(t(successKey))
      reload()
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('client.diet.actionFailed'))
    } finally {
      setBusy(false)
    }
  }

  const visible = plans.filter(p => p.bucket === tab)
  const today = isoDate(new Date())

  if (loading) return <div className="px-5 pt-1"><SkeletonList rows={4} /></div>

  return (
    <div>
      {loadError && (
        <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); reload() }} />
      )}

      <div className="px-5 pb-8">
        {/* ── The chosen day ─────────────────────────────────────────────── */}
        <DayStrip value={selectedDate} onChange={setSelectedDate} />

        <Card className="mb-4 mt-3">

          {dayLoading ? (
            <p className="text-sm text-ink-500 mt-3">{t('common.loading')}</p>
          ) : day?.plan ? (
            <div className="mt-3">
              <div className="flex justify-between items-start gap-2">
                <p className="font-semibold text-ink-900">{day.plan.title}</p>
                <Badge tone={bucketTone(day.plan.bucket)}>
                  {t(`diet.bucket.${day.plan.bucket}`)}
                </Badge>
              </div>
              <p className="text-sm text-ink-500 mt-0.5">
                {day.plan.source === 'COACH'
                  ? t('client.diet.fromCoach', { name: day.plan.coachName })
                  : t('client.diet.ownLog')}
              </p>
              {day.plan.notes && <p className="text-sm text-ink-700 mt-1">{day.plan.notes}</p>}
              <DietFoodList items={day.plan.foodItems} />

              <div className="flex flex-wrap gap-2 mt-3">
                {day.plan.bucket === 'UPCOMING' && day.plan.planDate <= today && (
                  <Button className="h-10 px-4" loading={busy}
                    onClick={() => run(
                      () => nutritionApi.markCompleted(profileId!, day.plan!.id),
                      'client.diet.markedComplete')}>
                    <CheckCircle2 className="w-4 h-4 me-1.5" /> {t('client.diet.markComplete')}
                  </Button>
                )}
              </div>
              {day.plan.bucket === 'UNUSED' && (
                <p className="text-xs text-ink-500 mt-2">{t('client.diet.unusedHint')}</p>
              )}
            </div>
          ) : day?.pendingRequest ? (
            <div className="mt-3">
              <p className="text-sm text-ink-900 font-medium">
                {t('client.diet.awaitingCoach', { name: day.pendingRequest.coachName })}
              </p>
              {day.pendingRequest.note && (
                <p className="text-sm text-ink-500 mt-1">{day.pendingRequest.note}</p>
              )}
              <Button variant="ghost" className="h-10 px-4 mt-2" loading={busy}
                onClick={() => run(
                  () => nutritionApi.cancelRequest(profileId!, day.pendingRequest!.id),
                  'client.diet.requestCancelled')}>
                {t('client.diet.cancelRequest')}
              </Button>
            </div>
          ) : (
            /* An empty day now has one route out: ask the coach. Logging your
               own food was removed — a diet plan is something a packaged,
               nutrition-approved coach prescribes. */
            <div className="flex flex-col items-center text-center py-4">
              <span className="relative w-24 h-24 rounded-full bg-surface-tint-1 flex items-center justify-center" aria-hidden>
                <Salad className="w-10 h-10 text-brand" />
                <span className="absolute -bottom-1 -end-1 w-10 h-10 rounded-full bg-surface shadow-card flex items-center justify-center">
                  <Apple className="w-5 h-5 text-brand" />
                </span>
              </span>
              <p className="text-lg font-bold text-ink-900 mt-5">
                {t(selectedDate === today ? 'trainee.diet.nothingToday' : 'trainee.diet.nothingDay')}
              </p>
              <p className="text-sm text-ink-500 mt-1 max-w-[270px]">
                {day?.eligibleClientPackageId ? t('trainee.diet.askHint') : t('client.diet.emptyDay')}
              </p>
              {day?.eligibleClientPackageId ? (
                <Button fullWidth className="mt-5" onClick={() => setRequesting(true)}>
                  <CalendarPlus className="w-4 h-4 me-1.5 inline" />
                  {t('client.diet.askCoach', { name: day.eligibleCoachName })}
                </Button>
              ) : null}
              {!day?.eligibleClientPackageId && day?.requestBlockedReason && (
                <p className="text-xs text-ink-500 mt-3 max-w-[280px]">
                  {day.requestBlockedCode
                    ? t(`client.diet.blocked.${day.requestBlockedCode}`, { defaultValue: day.requestBlockedReason })
                    : day.requestBlockedReason}
                </p>
              )}
            </div>
          )}
        </Card>

        {/* ── History ────────────────────────────────────────────────────── */}
        <div className="mb-4">
          <Segmented value={tab} onChange={v => setTab(v as Bucket)}
            options={BUCKETS.map(b => ({ value: b, label: t(`diet.bucket.${b}`) }))} />
        </div>

        {visible.length === 0 ? (
          <EmptyState icon={<Apple className="w-6 h-6 text-brand" />}
            title={t(`client.diet.empty.${tab}`)}
            description={t(`client.diet.emptyHint.${tab}`)} />
        ) : (
          <div className="space-y-3">
            {visible.map(plan => (
              <Card key={plan.id}>
                <button type="button" className="w-full text-start"
                  onClick={() => setSelectedDate(plan.planDate)}>
                  <div className="flex justify-between items-start gap-2">
                    <p className="font-semibold text-ink-900">{dayLabel(plan.planDate)}</p>
                    <Badge tone={bucketTone(plan.bucket)}>
                      {t(`diet.bucket.${plan.bucket}`)}
                    </Badge>
                  </div>
                  <p className="text-sm text-ink-500 mt-0.5">
                    {plan.title}
                    {' · '}
                    {plan.source === 'COACH'
                      ? t('client.diet.fromCoach', { name: plan.coachName })
                      : t('client.diet.ownLog')}
                  </p>
                  <p className="text-xs text-brand font-semibold mt-1.5">
                    {t('client.diet.openDay')}
                  </p>
                </button>
              </Card>
            ))}
          </div>
        )}
      </div>

      {/* ── Ask-my-coach sheet ───────────────────────────────────────────── */}
      {requesting && (
        <Dialog label={t('client.diet.requestTitle', { date: dayLabel(selectedDate) })}
          onClose={() => setRequesting(false)}
          className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5">
            <p className="font-semibold text-ink-900 mb-1">
              {t('client.diet.requestTitle', { date: dayLabel(selectedDate) })}
            </p>
            <p className="text-xs text-ink-500 mb-3">{t('client.diet.requestHint')}</p>
            <TextArea label={t('client.diet.requestNote')} value={requestNote}
              onChange={e => setRequestNote(e.target.value)}
              placeholder={t('client.diet.requestNotePlaceholder')} />
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setRequesting(false)}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={busy} onClick={handleRequest}>
                {t('client.diet.sendRequest')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}

/** Meals or groceries — the two questions a day's eating raises. */
export type DietView = 'meals' | 'grocery'
const DIET_VIEWS: DietView[] = ['meals', 'grocery']

/**
 * The diet screen. Two tabs over the same day: what to eat, and what to buy to
 * eat it.
 *
 * <p>They live together rather than on separate screens because they are one
 * subject — the same date picker, the same coach, the same package entitlement
 * — and because a client who has just read Tuesday's plan is one tap from the
 * shopping it implies.
 *
 * @param initialView which tab opens first. Lets /client/grocery stay a real
 *                    address (notifications and old links land on it) without
 *                    being a second screen.
 */
export function ClientDiet({ initialView = 'meals' }: { initialView?: DietView } = {}) {
  const { t } = useTranslation()
  const [view, setView] = useState<DietView>(initialView)

  return (
    <div>
      <TopHeader title={t('client.diet.title')} subtitle={t(`client.diet.tabHint.${view}`)} />

      <div className="px-5">
        <div className="mb-4">
          <Segmented value={view} onChange={v => setView(v as DietView)}
            options={DIET_VIEWS.map(v => ({ value: v, label: t(`client.diet.tab.${v}`) }))} />
        </div>
      </div>

      {/* Keyed so switching tabs remounts rather than leaving the other tab's
          date and open sheet behind — the two panels hold separate days. */}
      {view === 'meals' ? <MealsPanel key="meals" /> : <GroceryPanel key="grocery" />}
    </div>
  )
}
