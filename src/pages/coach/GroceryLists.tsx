import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { Clock, Files, Lock, Plus, ShoppingBasket } from 'lucide-react'
import { useFormat } from '../../lib/format'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge } from '../../components/Badge'
import { SelectField, TextField, TextArea } from '../../components/Fields'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import {
  GroceryItemEditor, GroceryItemList, emptyShoppingItem,
} from '../../components/GroceryItemEditor'
import { useAuth } from '../../context/AuthContext'
import { groceryApi } from '../../api/grocery'
import { certificationsApi } from '../../api/certifications'
import { ApiError } from '../../api/client'
import { useDraftDirty, useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'
import type {
  GroceryListRequestResponse, GroceryListResponse, GroceryTemplateResponse,
  NutritionEligibilityResponse, ShoppingItem,
} from '../../types'

type Tab = 'requests' | 'lists' | 'templates'
const TABS: Tab[] = ['requests', 'lists', 'templates']

/** What the coach is currently writing: a fresh list answering a request, or a
 *  rewrite of one they already sent. Both hit the same endpoint. */
interface Draft {
  clientProfileId: number
  clientName: string
  listDate: string
  title: string
  notes: string
  items: ShoppingItem[]
}

/** A template being written. `id` null means it hasn't been saved yet. */
interface TemplateDraft {
  id: number | null
  name: string
  notes: string
  items: ShoppingItem[]
}

/**
 * The coach's grocery screen — the diet-plan screen again for the shopping half
 * of the same package, gated on the same nutrition certificate.
 */
function isoToday() {
  const d = new Date()
  return `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')}`
}

export function CoachGroceryLists() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const { showToast } = useToast()

  const [eligibility, setEligibility] = useState<NutritionEligibilityResponse | null>(null)
  const [requests, setRequests] = useState<GroceryListRequestResponse[]>([])
  const [lists, setLists] = useState<GroceryListResponse[]>([])
  const [templates, setTemplates] = useState<GroceryTemplateResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [tab, setTab] = useState<Tab>('requests')
  const [busy, setBusy] = useState(false)

  const [draft, setDraft] = useState<Draft | null>(null)
  const [formError, setFormError] = useState<string | null>(null)

  /* Deep link from My Clients: ?clientProfileId=&clientName= opens a blank
     draft for that client straight away. The coach picks the client on the
     screen they were already looking at, rather than arriving here and
     hunting for the same name in a list. Consumed once — the params are
     cleared so a refresh doesn't reopen a draft the coach dismissed. */
  const [searchParams, setSearchParams] = useSearchParams()
  useEffect(() => {
    const id = Number(searchParams.get('clientProfileId'))
    if (!id) return
    setDraft({
      clientProfileId: id,
      clientName: searchParams.get('clientName') ?? '',
      listDate: isoToday(),
      title: '',
      notes: '',
      items: [emptyShoppingItem(0)],
    })
    setSearchParams({}, { replace: true })
  }, [searchParams, setSearchParams])

  const [templateDraft, setTemplateDraft] = useState<TemplateDraft | null>(null)
  const [templateError, setTemplateError] = useState<string | null>(null)

  const [decliningId, setDecliningId] = useState<number | null>(null)
  const [declineReason, setDeclineReason] = useState('')

  const reload = useCallback(() => setReloadKey(k => k + 1), [])

  // The plan and template editors are dialogs, but the tab bar and the phone's
  // Back still leave this screen from under them — ask before a draft goes.
  const planDirty = useDraftDirty(draft)
  const templateDirty = useDraftDirty(templateDraft)
  const { prompt: unsavedPrompt } = useUnsavedChangesGuard(planDirty || templateDirty)

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    Promise.all([
      certificationsApi.nutritionEligibility(profileId),
      groceryApi.listCoachRequests(profileId),
      groceryApi.listCoachLists(profileId),
      groceryApi.listTemplates(profileId),
    ])
      .then(([elig, reqs, written, tpls]) => {
        setEligibility(elig); setRequests(reqs); setLists(written); setTemplates(tpls)
      })
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('coach.grocery.loadFailed')))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  const dayLabel = (iso: string) =>
    fmt.date(`${iso}T12:00:00`, { weekday: 'short', month: 'short', day: 'numeric' })

  function openForRequest(req: GroceryListRequestResponse) {
    setFormError(null)
    setDraft({
      clientProfileId: req.clientProfileId,
      clientName: req.clientName,
      listDate: req.listDate,
      title: '',
      notes: '',
      items: [emptyShoppingItem(0)],
    })
  }

  function openForList(list: GroceryListResponse) {
    setFormError(null)
    setDraft({
      clientProfileId: list.clientProfileId,
      clientName: list.clientName,
      listDate: list.listDate,
      title: list.title,
      notes: list.notes ?? '',
      items: list.items.length > 0 ? list.items.map(i => ({ ...i })) : [emptyShoppingItem(0)],
    })
  }

  /**
   * Loads a template's items into the open list, as a starting point rather
   * than a commitment — the coach adjusts quantities for this client and this
   * week before sending, which is the whole reason it isn't applied whole.
   */
  function applyTemplate(templateId: string) {
    if (!draft || !templateId) return
    const template = templates.find(x => x.id === Number(templateId))
    if (!template) return
    setDraft({
      ...draft,
      title: draft.title.trim() || template.name,
      notes: draft.notes.trim() || (template.notes ?? ''),
      // Ids dropped: these are the template's rows, not this list's, and a
      // stale id would send a tick at a row on someone else's list.
      items: template.items.map(i => ({ ...i, id: null, purchased: false })),
    })
  }

  /** Turns whatever is in the open list into a reusable template. This is how a
   *  library actually gets built — from a list that worked, not from a blank
   *  form the coach remembers to fill in separately. */
  async function saveDraftAsTemplate() {
    if (!profileId || !draft) return
    const cleaned = cleanItems(draft.items)
    if (cleaned.length === 0) { setFormError(t('coach.grocery.needItem')); return }
    setBusy(true); setFormError(null)
    try {
      await groceryApi.createTemplate(profileId, {
        name: draft.title.trim() || t('coach.grocery.untitledTemplate'),
        notes: draft.notes.trim() || null,
        items: cleaned,
      })
      showToast(t('coach.grocery.templateSaved'))
      reload()
    } catch (err) {
      setFormError(err instanceof ApiError ? err.message : t('coach.grocery.saveFailed'))
    } finally {
      setBusy(false)
    }
  }

  function cleanItems(items: ShoppingItem[]) {
    return items
      .filter(i => i.name.trim())
      .map((i, idx) => ({ ...i, name: i.name.trim(), orderIndex: idx }))
  }

  async function handleSave() {
    if (!profileId || !draft) return
    const cleaned = cleanItems(draft.items)
    if (cleaned.length === 0) { setFormError(t('coach.grocery.needItem')); return }
    setBusy(true); setFormError(null)
    try {
      await groceryApi.saveCoachList(profileId, {
        clientProfileId: draft.clientProfileId,
        listDate: draft.listDate,
        title: draft.title.trim() || null,
        notes: draft.notes.trim() || null,
        items: cleaned,
      })
      setDraft(null)
      showToast(t('coach.grocery.listSent'))
      reload()
    } catch (err) {
      setFormError(err instanceof ApiError ? err.message : t('coach.grocery.saveFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function handleSaveTemplate() {
    if (!profileId || !templateDraft) return
    const cleaned = cleanItems(templateDraft.items)
    if (cleaned.length === 0) { setTemplateError(t('coach.grocery.needItem')); return }
    if (!templateDraft.name.trim()) { setTemplateError(t('coach.grocery.needTemplateName')); return }
    setBusy(true); setTemplateError(null)
    try {
      const body = {
        name: templateDraft.name.trim(),
        notes: templateDraft.notes.trim() || null,
        items: cleaned,
      }
      if (templateDraft.id === null) await groceryApi.createTemplate(profileId, body)
      else await groceryApi.updateTemplate(profileId, templateDraft.id, body)
      setTemplateDraft(null)
      showToast(t('coach.grocery.templateSaved'))
      reload()
    } catch (err) {
      setTemplateError(err instanceof ApiError ? err.message : t('coach.grocery.saveFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function handleDeleteTemplate(templateId: number) {
    if (!profileId) return
    setBusy(true)
    try {
      await groceryApi.deleteTemplate(profileId, templateId)
      showToast(t('coach.grocery.templateDeleted'))
      reload()
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('coach.grocery.saveFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function handleDecline() {
    if (!profileId || decliningId === null) return
    setBusy(true)
    try {
      await groceryApi.declineRequest(profileId, decliningId, declineReason.trim())
      setDecliningId(null); setDeclineReason('')
      showToast(t('coach.grocery.declined'))
      reload()
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('coach.grocery.saveFailed'))
    } finally {
      setBusy(false)
    }
  }

  if (loading) return (
    <div>
      <TopHeader title={t('coach.grocery.title')} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  /* Without an approved nutrition certificate there is nothing on this screen
     to act on, and the server would refuse every write anyway — so say where
     the certificate stands instead of showing an empty inbox. */
  if (eligibility && !eligibility.canApplyDietPlans) {
    return (
      <div>
        <TopHeader title={t('coach.grocery.title')} />
        <div className="px-5">
          <Card>
            <div className="flex items-start gap-2">
              <Lock className="w-5 h-5 text-ink-400 flex-shrink-0 mt-0.5" />
              <div>
                <p className="font-semibold text-ink-900">{t('coach.grocery.lockedTitle')}</p>
                <p className="text-sm text-ink-500 mt-1">
                  {eligibility.pendingReview
                    ? t('coach.diet.lockedPending')
                    : eligibility.rejectionReason
                      ? t('coach.diet.lockedRejected', { reason: eligibility.rejectionReason })
                      : t('coach.grocery.lockedNotSubmitted')}
                </p>
                {!eligibility.pendingReview && (
                  <Link to="/coach/profile?section=certifications&certKind=NUTRITION"
                    className="text-xs text-brand font-semibold mt-0.5 py-1.5 inline-block">
                    {t('coach.diet.uploadCert')}
                  </Link>
                )}
              </div>
            </div>
          </Card>
        </div>
      </div>
    )
  }

  const pending = requests.filter(r => r.status === 'PENDING')

  return (
    <div>
      {unsavedPrompt}
      <TopHeader title={t('coach.grocery.title')} subtitle={t('coach.grocery.subtitle')} />
      {loadError && (
        <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); reload() }} />
      )}

      <div className="px-5 pb-8">
        <div className="flex gap-2 mb-4">
          {TABS.map(v => (
            <button key={v} onClick={() => setTab(v)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                tab === v
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t(`coach.grocery.tab.${v}`)}
              {v === 'requests' && pending.length > 0 ? ` (${pending.length})` : ''}
            </button>
          ))}
        </div>

        {tab === 'requests' ? (
          pending.length === 0 ? (
            <EmptyState icon={<Clock className="w-6 h-6 text-brand" />}
              title={t('coach.grocery.emptyRequests')}
              description={t('coach.grocery.emptyRequestsHint')} />
          ) : (
            <div className="space-y-3">
              {pending.map(req => (
                <Card key={req.id}>
                  <div className="flex justify-between items-start gap-2">
                    <p className="font-semibold text-ink-900">{req.clientName}</p>
                    <Badge tone="amber">{dayLabel(req.listDate)}</Badge>
                  </div>
                  <p className="text-sm text-ink-500 mt-0.5">{req.packageName}</p>
                  {req.note && <p className="text-sm text-ink-600 mt-1.5">{req.note}</p>}
                  <div className="flex gap-2 mt-3">
                    <Button className="h-10 px-4" onClick={() => openForRequest(req)}>
                      {t('coach.grocery.writeList')}
                    </Button>
                    <Button variant="ghost" className="h-10 px-4"
                      onClick={() => { setDecliningId(req.id); setDeclineReason('') }}>
                      {t('coach.diet.decline')}
                    </Button>
                  </div>
                </Card>
              ))}
            </div>
          )
        ) : tab === 'lists' ? (
          lists.length === 0 ? (
            <EmptyState icon={<ShoppingBasket className="w-6 h-6 text-brand" />}
              title={t('coach.grocery.emptyLists')}
              description={t('coach.grocery.emptyListsHint')} />
          ) : (
            <div className="space-y-3">
              {lists.map(list => (
                <Card key={list.id}>
                  <div className="flex justify-between items-start gap-2">
                    <p className="font-semibold text-ink-900">{list.clientName}</p>
                    <Badge tone={list.bucket === 'COMPLETED' ? 'teal'
                      : list.bucket === 'UNUSED' ? 'gray' : 'amber'}>
                      {t(`grocery.bucket.${list.bucket}`)}
                    </Badge>
                  </div>
                  <p className="text-sm text-ink-500 mt-0.5">
                    {dayLabel(list.listDate)} · {list.title}
                    {' · '}
                    {t('grocery.progress', {
                      bought: list.purchasedCount, total: list.itemCount,
                    })}
                  </p>
                  {/* No onToggle: the coach can see how the shop is going, but
                      ticking an item is the client's statement to make. */}
                  <GroceryItemList items={list.items} />
                  {/* Only a day still ahead and not yet shopped is the coach's
                      to rewrite — the server enforces the same. */}
                  {list.bucket === 'UPCOMING' && (
                    <button onClick={() => openForList(list)}
                      className="text-xs text-brand font-semibold mt-2">
                      {t('coach.grocery.editList')}
                    </button>
                  )}
                </Card>
              ))}
            </div>
          )
        ) : (
          <div>
            <Button fullWidth className="h-11 mb-3"
              onClick={() => {
                setTemplateError(null)
                setTemplateDraft({ id: null, name: '', notes: '', items: [emptyShoppingItem(0)] })
              }}>
              <Plus className="w-4 h-4 me-1.5" /> {t('coach.grocery.newTemplate')}
            </Button>

            {templates.length === 0 ? (
              <EmptyState icon={<Files className="w-6 h-6 text-brand" />}
                title={t('coach.grocery.emptyTemplates')}
                description={t('coach.grocery.emptyTemplatesHint')} />
            ) : (
              <div className="space-y-3">
                {templates.map(tpl => (
                  <Card key={tpl.id}>
                    <p className="font-semibold text-ink-900">{tpl.name}</p>
                    {tpl.notes && <p className="text-sm text-ink-500 mt-0.5">{tpl.notes}</p>}
                    <GroceryItemList items={tpl.items} />
                    <div className="flex gap-3 mt-2">
                      <button
                        onClick={() => {
                          setTemplateError(null)
                          setTemplateDraft({
                            id: tpl.id, name: tpl.name, notes: tpl.notes ?? '',
                            items: tpl.items.map(i => ({ ...i })),
                          })
                        }}
                        className="text-xs text-brand font-semibold">
                        {t('common.edit')}
                      </button>
                      <button onClick={() => handleDeleteTemplate(tpl.id)} disabled={busy}
                        className="text-xs text-red-600 font-semibold">
                        {t('common.delete')}
                      </button>
                    </div>
                  </Card>
                ))}
              </div>
            )}
          </div>
        )}
      </div>

      {/* ── Write / rewrite a list ───────────────────────────────────────── */}
      {draft && (
        <Dialog label={t('coach.grocery.listFor', { name: draft.clientName, date: dayLabel(draft.listDate) })}
          onClose={() => { setDraft(null); setFormError(null) }}
          className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900 mb-1">
              {t('coach.grocery.listFor', {
                name: draft.clientName, date: dayLabel(draft.listDate),
              })}
            </p>
            <p className="text-xs text-ink-500 mb-3">{t('coach.grocery.listHint')}</p>

            {/* Resets to the placeholder after each pick, so the same template
                can be re-applied if the coach changes their mind mid-edit. */}
            {templates.length > 0 && (
              <div className="mb-3">
                <SelectField label={t('coach.grocery.startFromTemplate')} value=""
                  onChange={e => applyTemplate(e.target.value)}>
                  <option value="">{t('coach.diet.chooseTemplate')}</option>
                  {templates.map(tpl => (
                    <option key={tpl.id} value={tpl.id}>{tpl.name}</option>
                  ))}
                </SelectField>
              </div>
            )}

            <TextField label={t('coach.grocery.listTitle')} value={draft.title}
              onChange={e => setDraft({ ...draft, title: e.target.value })}
              placeholder={t('coach.grocery.listTitlePlaceholder')} />
            <div className="mt-3">
              <TextArea label={t('coach.diet.planNotes')} value={draft.notes}
                onChange={e => setDraft({ ...draft, notes: e.target.value })} />
            </div>

            <div className="mt-3">
              <GroceryItemEditor items={draft.items}
                onChange={next => setDraft({ ...draft, items: next })} />
            </div>

            <button type="button" onClick={saveDraftAsTemplate} disabled={busy}
              className="text-xs text-brand font-semibold mt-3">
              {t('coach.grocery.saveAsTemplate')}
            </button>

            {formError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mt-3">
                {formError}
              </div>
            )}
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11"
                onClick={() => { setDraft(null); setFormError(null) }}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={busy} onClick={handleSave}>
                {busy ? t('common.saving') : t('coach.grocery.sendList')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {/* ── Create / edit a template ─────────────────────────────────────── */}
      {templateDraft && (
        <Dialog label={t(templateDraft.id === null ? 'coach.grocery.newTemplate' : 'coach.grocery.editTemplate')}
          onClose={() => { setTemplateDraft(null); setTemplateError(null) }}
          className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900 mb-1">
              {t(templateDraft.id === null
                ? 'coach.grocery.newTemplate' : 'coach.grocery.editTemplate')}
            </p>
            <p className="text-xs text-ink-500 mb-3">{t('coach.grocery.templateHint')}</p>

            <TextField label={t('coach.diet.templateName')} value={templateDraft.name}
              onChange={e => setTemplateDraft({ ...templateDraft, name: e.target.value })}
              placeholder={t('coach.grocery.templateNamePlaceholder')} />
            <div className="mt-3">
              <TextArea label={t('coach.diet.planNotes')} value={templateDraft.notes}
                onChange={e => setTemplateDraft({ ...templateDraft, notes: e.target.value })} />
            </div>

            <div className="mt-3">
              <GroceryItemEditor items={templateDraft.items}
                onChange={next => setTemplateDraft({ ...templateDraft, items: next })} />
            </div>

            {templateError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mt-3">
                {templateError}
              </div>
            )}
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11"
                onClick={() => { setTemplateDraft(null); setTemplateError(null) }}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={busy} onClick={handleSaveTemplate}>
                {busy ? t('common.saving') : t('common.save')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {/* ── Decline ──────────────────────────────────────────────────────── */}
      {decliningId !== null && (
        <Dialog label={t('coach.grocery.declineTitle')} onClose={() => setDecliningId(null)}
          className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5">
            <p className="font-semibold text-ink-900 mb-1">{t('coach.grocery.declineTitle')}</p>
            <p className="text-xs text-ink-500 mb-3">{t('coach.diet.declineHint')}</p>
            <TextArea label={t('coach.diet.declineReason')} value={declineReason}
              onChange={e => setDeclineReason(e.target.value)} />
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setDecliningId(null)}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={busy} disabled={!declineReason.trim()}
                onClick={handleDecline}>
                {t('coach.diet.confirmDecline')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}
