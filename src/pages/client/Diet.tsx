import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Apple, CalendarPlus, CheckCircle2, Copy, Trash2, UtensilsCrossed } from 'lucide-react'
import { useFormat } from '../../lib/format'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge } from '../../components/Badge'
import { TextField, TextArea } from '../../components/Fields'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { DietFoodEditor, DietFoodList, emptyFoodItem } from '../../components/DietFoodEditor'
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
  const [editing, setEditing] = useState(false)
  const [title, setTitle] = useState('')
  const [notes, setNotes] = useState('')
  const [items, setItems] = useState<DietFoodItem[]>([])
  const [formError, setFormError] = useState<string | null>(null)

  // Ask-my-coach sheet
  const [requesting, setRequesting] = useState(false)
  const [requestNote, setRequestNote] = useState('')

  // Copy-an-unused-day sheet
  const [reusingPlan, setReusingPlan] = useState<DietPlanResponse | null>(null)
  const [reuseDate, setReuseDate] = useState('')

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

  /** Seeds the editor from whatever is already on the day, so editing a log
   *  starts from what was saved rather than from an empty form. */
  function openEditor() {
    const plan = day?.plan
    setFormError(null)
    setTitle(plan?.title ?? '')
    setNotes(plan?.notes ?? '')
    setItems(plan && plan.foodItems.length > 0
      ? plan.foodItems.map(i => ({ ...i }))
      : [emptyFoodItem(0)])
    setEditing(true)
  }

  async function handleSaveLog() {
    if (!profileId) return
    const cleaned = items
      .filter(i => i.name.trim())
      .map((i, idx) => ({ ...i, name: i.name.trim(), orderIndex: idx }))
    if (cleaned.length === 0) {
      setFormError(t('client.diet.needFood'))
      return
    }
    setBusy(true); setFormError(null)
    try {
      await nutritionApi.saveOwnPlan(profileId, selectedDate, {
        title: title.trim() || null,
        notes: notes.trim() || null,
        foodItems: cleaned,
      })
      setEditing(false)
      showToast(t('client.diet.logSaved'))
      reload()
    } catch (err) {
      setFormError(err instanceof ApiError ? err.message : t('client.diet.saveFailed'))
    } finally {
      setBusy(false)
    }
  }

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

  async function handleReuse() {
    if (!profileId || !reusingPlan) return
    const plan = reusingPlan
    const target = reuseDate
    setReusingPlan(null)
    await run(() => nutritionApi.reuse(profileId, plan.id, target), 'client.diet.copied')
    setSelectedDate(target)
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
        <Card className="mb-4">
          <TextField label={t('client.diet.pickDay')} type="date" value={selectedDate}
            onChange={e => setSelectedDate(e.target.value)} />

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
              {day.plan.notes && <p className="text-sm text-ink-600 mt-1">{day.plan.notes}</p>}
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
                {day.plan.editable && (
                  <Button variant="ghost" className="h-10 px-4" onClick={openEditor}>
                    {t('client.diet.editLog')}
                  </Button>
                )}
                {day.plan.editable && (
                  <Button variant="ghost" className="h-10 px-4" loading={busy}
                    onClick={() => run(
                      () => nutritionApi.deleteOwnPlan(profileId!, day.plan!.id),
                      'client.diet.deleted')}>
                    <Trash2 className="w-4 h-4 me-1.5" /> {t('common.delete')}
                  </Button>
                )}
                {/* An unused day is frozen, but its food isn't lost — it can be
                    put to work on a day that hasn't happened yet. */}
                {day.plan.bucket === 'UNUSED' && (
                  <Button variant="ghost" className="h-10 px-4"
                    onClick={() => { setReusingPlan(day.plan!); setReuseDate(today) }}>
                    <Copy className="w-4 h-4 me-1.5" /> {t('client.diet.copyToDay')}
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
            /* An empty day is the fork the whole screen is built around:
               the coach's plan, or your own food. */
            <div className="mt-3">
              <p className="text-sm text-ink-500">{t('client.diet.emptyDay')}</p>
              <div className="flex flex-wrap gap-2 mt-3">
                <Button className="h-10 px-4" onClick={openEditor}>
                  <UtensilsCrossed className="w-4 h-4 me-1.5" /> {t('client.diet.logMyOwn')}
                </Button>
                {day?.eligibleClientPackageId ? (
                  <Button variant="ghost" className="h-10 px-4" onClick={() => setRequesting(true)}>
                    <CalendarPlus className="w-4 h-4 me-1.5" />
                    {t('client.diet.askCoach', { name: day.eligibleCoachName })}
                  </Button>
                ) : null}
              </div>
              {!day?.eligibleClientPackageId && day?.requestBlockedReason && (
                <p className="text-xs text-ink-500 mt-2">{day.requestBlockedReason}</p>
              )}
            </div>
          )}
        </Card>

        {/* ── History ────────────────────────────────────────────────────── */}
        <div className="flex gap-2 mb-4">
          {BUCKETS.map(b => (
            <button key={b} onClick={() => setTab(b)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                tab === b
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t(`diet.bucket.${b}`)}
            </button>
          ))}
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

      {/* ── Log-your-own sheet ───────────────────────────────────────────── */}
      {editing && (
        <div className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900 mb-1">
              {t('client.diet.logTitle', { date: dayLabel(selectedDate) })}
            </p>
            <p className="text-xs text-ink-500 mb-3">
              {selectedDate < today ? t('client.diet.logPastHint') : t('client.diet.logHint')}
            </p>

            <TextField label={t('client.diet.dayTitle')} value={title}
              onChange={e => setTitle(e.target.value)}
              placeholder={t('client.diet.dayTitlePlaceholder')} />
            <div className="mt-3">
              <TextArea label={t('client.diet.dayNotes')} value={notes}
                onChange={e => setNotes(e.target.value)} />
            </div>

            <div className="mt-3">
              <DietFoodEditor items={items} onChange={setItems} />
            </div>

            {formError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mt-3">
                {formError}
              </div>
            )}
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11"
                onClick={() => { setEditing(false); setFormError(null) }}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={busy} onClick={handleSaveLog}>
                {busy ? t('common.saving') : t('client.diet.saveLog')}
              </Button>
            </div>
          </div>
        </div>
      )}

      {/* ── Ask-my-coach sheet ───────────────────────────────────────────── */}
      {requesting && (
        <div className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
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
        </div>
      )}

      {/* ── Copy-an-unused-day sheet ─────────────────────────────────────── */}
      {reusingPlan && (
        <div className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5">
            <p className="font-semibold text-ink-900 mb-1">{t('client.diet.copyTitle')}</p>
            <p className="text-xs text-ink-500 mb-3">{t('client.diet.copyHint')}</p>
            <TextField label={t('client.diet.copyTo')} type="date" min={today} value={reuseDate}
              onChange={e => setReuseDate(e.target.value)} />
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setReusingPlan(null)}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={busy} disabled={!reuseDate}
                onClick={handleReuse}>
                {t('client.diet.copyConfirm')}
              </Button>
            </div>
          </div>
        </div>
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
        <div className="flex gap-2 mb-4">
          {DIET_VIEWS.map(v => (
            <button key={v} onClick={() => setView(v)}
              className={`flex-1 h-11 rounded-pill text-sm font-medium border transition-colors ${
                view === v
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t(`client.diet.tab.${v}`)}
            </button>
          ))}
        </div>
      </div>

      {/* Keyed so switching tabs remounts rather than leaving the other tab's
          date and open sheet behind — the two panels hold separate days. */}
      {view === 'meals' ? <MealsPanel key="meals" /> : <GroceryPanel key="grocery" />}
    </div>
  )
}
