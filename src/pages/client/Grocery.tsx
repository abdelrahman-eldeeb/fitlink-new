import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { CalendarPlus, CheckCircle2, Copy, ShoppingBasket, ShoppingCart, Trash2 } from 'lucide-react'
import { useFormat } from '../../lib/format'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge } from '../../components/Badge'
import { TextField, TextArea } from '../../components/Fields'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import {
  GroceryItemEditor, GroceryItemList, emptyShoppingItem,
} from '../../components/GroceryItemEditor'
import { useAuth } from '../../context/AuthContext'
import { groceryApi } from '../../api/grocery'
import { ApiError } from '../../api/client'
import type { GroceryDayResponse, GroceryListResponse, ShoppingItem } from '../../types'

type Bucket = 'UPCOMING' | 'COMPLETED' | 'UNUSED'
const BUCKETS: Bucket[] = ['UPCOMING', 'COMPLETED', 'UNUSED']

/**
 * The day the user means, in their own timezone. `toISOString()` would convert
 * to UTC first, which in Egypt's +02:00/+03:00 hands back yesterday's date for
 * anything before 2am.
 */
function isoDate(d: Date) {
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

const bucketTone = (b: Bucket) =>
  b === 'COMPLETED' ? 'teal' : b === 'UNUSED' ? 'gray' : 'amber'

/**
 * Grocery lists — the shopping half of the diet screen, and one of its two
 * tabs rather than a screen of its own: it is the same day, the same coach and
 * the same package, answering "what do I buy" instead of "what do I eat".
 *
 * <p>Where it differs from the meals tab is the tick. On a coach's list the
 * client can't change a word, but they can check items off as they buy them —
 * so the read-only view here is interactive in a way the meals one never is.
 *
 * <p>Renders no header: the Diet screen owns that, and the tab strip under it.
 */
export function GroceryPanel() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const { showToast } = useToast()

  const [selectedDate, setSelectedDate] = useState(() => isoDate(new Date()))
  const [day, setDay] = useState<GroceryDayResponse | null>(null)
  const [dayLoading, setDayLoading] = useState(true)
  const [lists, setLists] = useState<GroceryListResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [tab, setTab] = useState<Bucket>('UPCOMING')
  const [busy, setBusy] = useState(false)

  // Write-your-own editor
  const [editing, setEditing] = useState(false)
  const [title, setTitle] = useState('')
  const [notes, setNotes] = useState('')
  const [items, setItems] = useState<ShoppingItem[]>([])
  const [formError, setFormError] = useState<string | null>(null)

  // Ask-my-coach sheet
  const [requesting, setRequesting] = useState(false)
  const [requestNote, setRequestNote] = useState('')

  // Copy-onto-another-day sheet
  const [reusingList, setReusingList] = useState<GroceryListResponse | null>(null)
  const [reuseDate, setReuseDate] = useState('')

  const reload = useCallback(() => setReloadKey(k => k + 1), [])

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    groceryApi.listLists(profileId)
      .then(setLists)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('grocery.loadFailed')))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  useEffect(() => {
    if (!profileId || !selectedDate) return
    setDayLoading(true)
    groceryApi.getDay(profileId, selectedDate)
      .then(setDay)
      .catch(() => setDay(null))
      .finally(() => setDayLoading(false))
  }, [profileId, selectedDate, reloadKey])

  const dayLabel = (iso: string) =>
    fmt.date(`${iso}T12:00:00`, { weekday: 'short', month: 'short', day: 'numeric' })

  /** Seeds the editor from whatever is already on the day, so editing starts
   *  from what was saved rather than from an empty form. */
  function openEditor() {
    const list = day?.list
    setFormError(null)
    setTitle(list?.title ?? '')
    setNotes(list?.notes ?? '')
    setItems(list && list.items.length > 0
      ? list.items.map(i => ({ ...i }))
      : [emptyShoppingItem(0)])
    setEditing(true)
  }

  async function handleSaveList() {
    if (!profileId) return
    const cleaned = items
      .filter(i => i.name.trim())
      .map((i, idx) => ({ ...i, name: i.name.trim(), orderIndex: idx }))
    if (cleaned.length === 0) {
      setFormError(t('grocery.needItem'))
      return
    }
    setBusy(true); setFormError(null)
    try {
      await groceryApi.saveOwnList(profileId, selectedDate, {
        title: title.trim() || null,
        notes: notes.trim() || null,
        items: cleaned,
      })
      setEditing(false)
      showToast(t('grocery.listSaved'))
      reload()
    } catch (err) {
      setFormError(err instanceof ApiError ? err.message : t('grocery.saveFailed'))
    } finally {
      setBusy(false)
    }
  }

  /**
   * Ticking an item swaps in the whole list the server sends back rather than
   * flipping the local flag: the response carries the recounted progress, and
   * a local count that drifted from the server's would be worse than a beat of
   * latency.
   */
  async function handleToggle(item: ShoppingItem) {
    if (!profileId || !day?.list || item.id == null) return
    setBusy(true)
    try {
      const updated = await groceryApi.setItemPurchased(
        profileId, day.list.id, item.id, !item.purchased)
      setDay(d => (d ? { ...d, list: updated } : d))
      setLists(ls => ls.map(l => (l.id === updated.id ? updated : l)))
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('grocery.actionFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function handleRequest() {
    if (!profileId) return
    setBusy(true)
    try {
      await groceryApi.requestCoachList(profileId, {
        listDate: selectedDate,
        note: requestNote.trim() || null,
      })
      setRequesting(false); setRequestNote('')
      showToast(t('grocery.requestSent'))
      reload()
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('grocery.requestFailed'))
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
      showToast(err instanceof ApiError ? err.message : t('grocery.actionFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function handleReuse() {
    if (!profileId || !reusingList) return
    const list = reusingList
    const target = reuseDate
    setReusingList(null)
    await run(() => groceryApi.reuse(profileId, list.id, target), 'grocery.copied')
    setSelectedDate(target)
  }

  const visible = lists.filter(l => l.bucket === tab)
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
          <TextField label={t('grocery.pickDay')} type="date" value={selectedDate}
            onChange={e => setSelectedDate(e.target.value)} />

          {dayLoading ? (
            <p className="text-sm text-ink-500 mt-3">{t('common.loading')}</p>
          ) : day?.list ? (
            <div className="mt-3">
              <div className="flex justify-between items-start gap-2">
                <p className="font-semibold text-ink-900">{day.list.title}</p>
                <Badge tone={bucketTone(day.list.bucket)}>
                  {t(`grocery.bucket.${day.list.bucket}`)}
                </Badge>
              </div>
              <p className="text-sm text-ink-500 mt-0.5">
                {day.list.source === 'COACH'
                  ? t('grocery.fromCoach', { name: day.list.coachName })
                  : t('grocery.ownList')}
                {' · '}
                {t('grocery.progress', {
                  bought: day.list.purchasedCount, total: day.list.itemCount,
                })}
              </p>
              {day.list.notes && <p className="text-sm text-ink-600 mt-1">{day.list.notes}</p>}

              {/* Tappable rows on the coach's list as much as the client's own:
                  what you bought is yours to report either way. */}
              <GroceryItemList items={day.list.items} busy={busy}
                onToggle={day.list.tickable ? handleToggle : undefined} />

              <div className="flex flex-wrap gap-2 mt-3">
                {day.list.bucket === 'UPCOMING' && (
                  <Button className="h-10 px-4" loading={busy}
                    onClick={() => run(
                      () => groceryApi.markCompleted(profileId!, day.list!.id),
                      'grocery.markedShopped')}>
                    <CheckCircle2 className="w-4 h-4 me-1.5" /> {t('grocery.markShopped')}
                  </Button>
                )}
                {day.list.editable && (
                  <Button variant="ghost" className="h-10 px-4" onClick={openEditor}>
                    {t('grocery.editList')}
                  </Button>
                )}
                {day.list.editable && (
                  <Button variant="ghost" className="h-10 px-4" loading={busy}
                    onClick={() => run(
                      () => groceryApi.deleteOwnList(profileId!, day.list!.id),
                      'grocery.deleted')}>
                    <Trash2 className="w-4 h-4 me-1.5" /> {t('common.delete')}
                  </Button>
                )}
                {/* Copying is offered on any list, not only an unused one — a
                    weekly shop is the same list again next Saturday. */}
                <Button variant="ghost" className="h-10 px-4"
                  onClick={() => { setReusingList(day.list!); setReuseDate(today) }}>
                  <Copy className="w-4 h-4 me-1.5" /> {t('grocery.copyToDay')}
                </Button>
              </div>
              {day.list.bucket === 'UNUSED' && (
                <p className="text-xs text-ink-500 mt-2">{t('grocery.unusedHint')}</p>
              )}
            </div>
          ) : day?.pendingRequest ? (
            <div className="mt-3">
              <p className="text-sm text-ink-900 font-medium">
                {t('grocery.awaitingCoach', { name: day.pendingRequest.coachName })}
              </p>
              {day.pendingRequest.note && (
                <p className="text-sm text-ink-500 mt-1">{day.pendingRequest.note}</p>
              )}
              <Button variant="ghost" className="h-10 px-4 mt-2" loading={busy}
                onClick={() => run(
                  () => groceryApi.cancelRequest(profileId!, day.pendingRequest!.id),
                  'grocery.requestCancelled')}>
                {t('grocery.cancelRequest')}
              </Button>
            </div>
          ) : (
            /* An empty day is the fork the whole screen is built around: the
               coach's list, or your own. */
            <div className="mt-3">
              <p className="text-sm text-ink-500">{t('grocery.emptyDay')}</p>
              <div className="flex flex-wrap gap-2 mt-3">
                <Button className="h-10 px-4" onClick={openEditor}>
                  <ShoppingCart className="w-4 h-4 me-1.5" /> {t('grocery.writeMyOwn')}
                </Button>
                {day?.eligibleClientPackageId ? (
                  <Button variant="ghost" className="h-10 px-4" onClick={() => setRequesting(true)}>
                    <CalendarPlus className="w-4 h-4 me-1.5" />
                    {t('grocery.askCoach', { name: day.eligibleCoachName })}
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
              {t(`grocery.bucket.${b}`)}
            </button>
          ))}
        </div>

        {visible.length === 0 ? (
          <EmptyState icon={<ShoppingBasket className="w-6 h-6 text-brand" />}
            title={t(`grocery.empty.${tab}`)}
            description={t(`grocery.emptyHint.${tab}`)} />
        ) : (
          <div className="space-y-3">
            {visible.map(list => (
              <Card key={list.id}>
                <button type="button" className="w-full text-start"
                  onClick={() => setSelectedDate(list.listDate)}>
                  <div className="flex justify-between items-start gap-2">
                    <p className="font-semibold text-ink-900">{dayLabel(list.listDate)}</p>
                    <Badge tone={bucketTone(list.bucket)}>
                      {t(`grocery.bucket.${list.bucket}`)}
                    </Badge>
                  </div>
                  <p className="text-sm text-ink-500 mt-0.5">
                    {list.title}
                    {' · '}
                    {list.source === 'COACH'
                      ? t('grocery.fromCoach', { name: list.coachName })
                      : t('grocery.ownList')}
                  </p>
                  <p className="text-xs text-ink-500 mt-0.5">
                    {t('grocery.progress', {
                      bought: list.purchasedCount, total: list.itemCount,
                    })}
                  </p>
                  <p className="text-xs text-brand font-semibold mt-1.5">
                    {t('grocery.openDay')}
                  </p>
                </button>
              </Card>
            ))}
          </div>
        )}
      </div>

      {/* ── Write-your-own sheet ─────────────────────────────────────────── */}
      {editing && (
        <div className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900 mb-1">
              {t('grocery.listTitle', { date: dayLabel(selectedDate) })}
            </p>
            <p className="text-xs text-ink-500 mb-3">
              {selectedDate < today ? t('grocery.listPastHint') : t('grocery.listHint')}
            </p>

            <TextField label={t('grocery.dayTitle')} value={title}
              onChange={e => setTitle(e.target.value)}
              placeholder={t('grocery.dayTitlePlaceholder')} />
            <div className="mt-3">
              <TextArea label={t('grocery.dayNotes')} value={notes}
                onChange={e => setNotes(e.target.value)} />
            </div>

            <div className="mt-3">
              <GroceryItemEditor items={items} onChange={setItems} />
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
              <Button className="flex-1 h-11" loading={busy} onClick={handleSaveList}>
                {busy ? t('common.saving') : t('grocery.saveList')}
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
              {t('grocery.requestTitle', { date: dayLabel(selectedDate) })}
            </p>
            <p className="text-xs text-ink-500 mb-3">{t('grocery.requestHint')}</p>
            <TextArea label={t('grocery.requestNote')} value={requestNote}
              onChange={e => setRequestNote(e.target.value)}
              placeholder={t('grocery.requestNotePlaceholder')} />
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setRequesting(false)}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={busy} onClick={handleRequest}>
                {t('grocery.sendRequest')}
              </Button>
            </div>
          </div>
        </div>
      )}

      {/* ── Copy-onto-another-day sheet ──────────────────────────────────── */}
      {reusingList && (
        <div className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5">
            <p className="font-semibold text-ink-900 mb-1">{t('grocery.copyTitle')}</p>
            <p className="text-xs text-ink-500 mb-3">{t('grocery.copyHint')}</p>
            <TextField label={t('grocery.copyTo')} type="date" min={today} value={reuseDate}
              onChange={e => setReuseDate(e.target.value)} />
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setReusingList(null)}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={busy} disabled={!reuseDate}
                onClick={handleReuse}>
                {t('grocery.copyConfirm')}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
