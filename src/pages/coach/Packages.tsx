import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import {
  CalendarClock, ChevronRight, Layers, MonitorSmartphone, MoreHorizontal, PauseCircle, PlayCircle,
  Plus, Shuffle, Trash2, UserRound, Users,
} from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { InPersonPausedNotice } from '../../components/InPersonPausedNotice'
import { Sheet, SheetAction, StatusDot, StatusTabs, Stepper, Switch } from '../../components/CoachUI'
import { PackageClientsList } from '../../components/PackageClientsList'
import { ConfirmModal } from '../../components/ConfirmModal'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { coachesApi } from '../../api/coaches'
import { certificationsApi } from '../../api/certifications'
import { ApiError } from '../../api/client'
import { conversationsApi } from '../../api/conversations'
import type {
  CoachPackageResponse, ClientPackageResponse, PackageType, NutritionEligibilityResponse,
} from '../../types'
import { deliveryLabelKey, type PackageDelivery } from '../../lib/packageDelivery'

type View = 'list' | 'create' | 'clients'

export function CoachPackages() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const location = useLocation()
  /* Sub-views are history entries, so Back from Create returns to the list. */
  const view: View = (location.state as { view?: View } | null)?.view ?? 'list'
  const [filter, setFilter] = useState<'ALL' | 'ACTIVE' | 'INACTIVE'>('ALL')
  const [menuPkg, setMenuPkg] = useState<CoachPackageResponse | null>(null)
  const [packages, setPackages] = useState<CoachPackageResponse[]>([])
  const { showToast } = useToast()
  const navigate = useNavigate()
  const openView = (v: View) => navigate(location.pathname, { state: { view: v } })
  useEffect(() => { document.querySelector('.app-scroll')?.scrollTo(0, 0) }, [view])

  /* The conversation about a client's package, created on first use by the
     server — which also decides whether the package is still live enough. */
  async function messageClient(clientPackageId: number) {
    try {
      const conversation = await conversationsApi.openForPackage(clientPackageId)
      navigate(`/coach/messages/${conversation.id}`)
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('messages.openFailed'), 'error')
    }
  }
  const [isGymAffiliated, setIsGymAffiliated] = useState(false)
  const [name, setName] = useState('')
  const [packageType, setPackageType] = useState<PackageType>('SESSION_COUNT')
  const [delivery, setDelivery] = useState<PackageDelivery>('IN_PERSON')
  const [includesDietPlan, setIncludesDietPlan] = useState(false)
  /** Null until the eligibility call lands; the toggle only appears for a coach
   *  whose nutrition certificate has been approved, since the server refuses
   *  the flag from anyone else. */
  const [nutrition, setNutrition] = useState<NutritionEligibilityResponse | null>(null)
  const [sessionCount, setSessionCount] = useState('10')
  const [durationDays, setDurationDays] = useState('30')
  const [price, setPrice] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [deletePkg, setDeletePkg] = useState<CoachPackageResponse | null>(null)
  const [deleting, setDeleting] = useState(false)

  function load() {
    if (!profileId) return
    packagesApi.listForCoach(profileId).then(setPackages)
    coachesApi.getById(profileId).then(c => setIsGymAffiliated(c.affiliatedGymId != null))
    certificationsApi.nutritionEligibility(profileId).then(setNutrition).catch(() => {})
  }
  useEffect(load, [profileId])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSubmitting(true); setError(null)
    try {
      await packagesApi.create(profileId, {
        name,
        packageType,
        sessionCount: packageType === 'SESSION_COUNT' ? Number(sessionCount) : null,
        durationDays: packageType === 'TIME_BASED' ? Number(durationDays) : null,
        price: Number(price),
        // Gym-affiliated coaches can only place online packages themselves —
        // the gym places in-person ones on their behalf, and BOTH is not open
        // to them at all (the server refuses it).
        deliveryMode: isGymAffiliated ? 'ONLINE' : delivery,
        includesDietPlan,
      })
      showToast(t('coach.packages.created'))
      setName(''); setPrice(''); setIncludesDietPlan(false)
      load()
      setFilter('ALL')
      navigate(-1)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.createFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleReactivate(id: number) {
    setBusyId(id)
    try {
      await packagesApi.reactivate(id)
      showToast(t('coach.packages.reactivated'))
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.reactivateFailed'))
    } finally {
      setBusyId(null)
    }
  }

  async function handleDelete() {
    if (deletePkg === null) return
    setDeleting(true)
    setError(null)
    try {
      await packagesApi.delete(deletePkg.id)
      setDeletePkg(null)
      showToast(t('coach.packages.deleted'))
      load()
    } catch (err) {
      // Refusal because clients already bought it is the interesting case, and
      // the server's message is the one that says what to do instead.
      setDeletePkg(null)
      setError(err instanceof ApiError ? err.message : t('coach.packages.deleteFailed'))
    } finally {
      setDeleting(false)
    }
  }

  async function handleDeactivate(id: number) {
    setBusyId(id)
    try {
      await packagesApi.deactivate(id)
      showToast(t('coach.packages.deactivated'))
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.deactivateFailed'))
    } finally {
      setBusyId(null)
    }
  }

  /* "EGP 200 per session" under the price — the comparison a client makes. */
  const unitCount = Number(packageType === 'SESSION_COUNT' ? sessionCount : durationDays)
  const perUnit = Number(price) > 0 && unitCount > 0
    ? t(packageType === 'SESSION_COUNT' ? 'coach.packages.perSession' : 'coach.packages.perDay',
        { amount: fmt.egpWhole(Math.round((Number(price) / unitCount) * 100) / 100) })
    : null

  const counts = {
    ALL: packages.length,
    ACTIVE: packages.filter(p => p.isActive).length,
    INACTIVE: packages.filter(p => !p.isActive).length,
  }
  const shown = packages.filter(p => filter === 'ALL' || (filter === 'ACTIVE') === p.isActive)
  const titles: Record<View, [string, string]> = {
    list: [t('coach.packages.yours'), t('coach.packages.subtitle')],
    create: [t('coach.packages.createTitle'), t('coach.packages.createSub')],
    clients: [t('packageClients.title'), t('packageClients.subtitle')],
  }

  return (
    <div>
      <TopHeader title={titles[view][0]} subtitle={titles[view][1]}
        backFallback={view === 'list' ? undefined : location.pathname}
        action={view === 'list' ? (
          <button type="button" onClick={() => openView('create')}
            aria-label={t('coach.packages.create')}
            className="h-9 px-3.5 rounded-full bg-brand-fill text-on-fill text-xs font-semibold inline-flex items-center gap-1 whitespace-nowrap">
            <Plus className="w-4 h-4" aria-hidden /> {t('coach.packages.newShort')}
          </button>
        ) : undefined} />
      <div key={view} className="px-5 pb-8 fl-view-in">
        {error && <div className="mb-4"><ErrorBanner message={error} /></div>}
        <div className="empty:hidden mb-4"><InPersonPausedNotice /></div>

        {/* ── Catalogue ──────────────────────────────────────────────────── */}
        {view === 'list' && (
          <>
            {isGymAffiliated && (
              <p className="text-xs text-ink-700 rounded-input bg-ink-100 px-3 py-2 mb-4">{t('coach.packages.onlineOnlyNote')}</p>
            )}

            {/* Who is holding them — the renewal conversation starts here. */}
            {profileId && (
              <button type="button" onClick={() => openView('clients')}
                className="w-full flex items-center gap-3.5 py-3 mb-3 border-b border-ink-100 text-start active:opacity-70">
                <span className="w-10 h-10 rounded-xl bg-surface-tint-1 text-brand flex items-center justify-center shrink-0" aria-hidden>
                  <Users className="w-5 h-5" />
                </span>
                <span className="flex-1 min-w-0">
                  <span className="block text-[15px] font-semibold text-ink-900">{t('packageClients.title')}</span>
                  <span className="block text-xs text-ink-500">{t('packageClients.subtitle')}</span>
                </span>
                <ChevronRight className="w-4 h-4 text-ink-500 rtl-mirror" aria-hidden />
              </button>
            )}

            {packages.length === 0 ? (
              <div className="py-8">
                <p className="text-lg font-bold text-ink-900">{t('coach.packages.emptyTitle')}</p>
                <p className="text-sm text-ink-500 mt-1">{t('coach.packages.emptyHint')}</p>
                <Button className="mt-4" onClick={() => openView('create')}>{t('coach.packages.createOne')}</Button>
              </div>
            ) : (
              <>
                <StatusTabs value={filter} onChange={setFilter} options={[
                  { value: 'ALL', label: t('common.all'), count: counts.ALL },
                  { value: 'ACTIVE', label: t('coach.packages.active'), count: counts.ACTIVE },
                  { value: 'INACTIVE', label: t('coach.packages.inactive'), count: counts.INACTIVE },
                ]} />
                <ul className="divide-y divide-ink-100">
                  {shown.map(p => (
                    <li key={p.id} className={`flex items-center gap-4 py-4 transition-opacity ${p.isActive ? '' : 'opacity-60'}`}>
                      <img src={packageArt(p)} alt="" className={`w-[72px] h-[80px] rounded-2xl object-cover shrink-0 ${p.isActive ? '' : 'grayscale'}`} />
                      <div className="flex-1 min-w-0">
                        <div className="flex items-start gap-2">
                          <p className="flex-1 min-w-0 font-bold text-ink-900 leading-snug">{p.name}</p>
                          <StatusDot tone={p.isActive ? 'brand' : 'muted'}>
                            {t(p.isActive ? 'coach.packages.active' : 'coach.packages.inactive')}
                          </StatusDot>
                        </div>
                        <p className="text-xs text-ink-500 mt-1">
                          {t(deliveryLabelKey(p.deliveryMode, p.isOnline))}
                          {' · '}
                          {p.packageType === 'SESSION_COUNT'
                            ? t('client.packagePay.sessionCount', { count: p.sessionCount ?? 0 })
                            : t('client.packagePay.daysAccess', { count: p.durationDays ?? 0 })}
                          {p.includesDietPlan && <> · {t('coach.packages.withDiet')}</>}
                        </p>
                        <p className="text-lg font-bold text-brand mt-1 tabular-nums"><bdi>{fmt.egpWhole(Number(p.price))}</bdi></p>
                      </div>
                      <button type="button" onClick={() => setMenuPkg(p)} aria-label={t('coachUi.more')}
                        className="w-10 h-10 -me-2 rounded-full flex items-center justify-center text-ink-500 active:bg-ink-100">
                        <MoreHorizontal className="w-5 h-5" />
                      </button>
                    </li>
                  ))}
                </ul>
                {shown.length === 0 && <p className="text-sm text-ink-500 py-6">{t('filters.noMatches')}</p>}
              </>
            )}
          </>
        )}

        {/* ── Create: type → name → delivery → quantity → price ─────────── */}
        {view === 'create' && (
          <form onSubmit={handleCreate} className="space-y-6">
            <fieldset>
              <legend className="text-xs text-ink-500 mb-2">{t('coach.packages.typeLabel')}</legend>
              {/* Both shapes sell online as well as in person. (`pt`, not `t`:
                  the loop variable used to shadow the translator.) */}
              <div className="grid grid-cols-2 gap-3">
                {(['SESSION_COUNT', 'TIME_BASED'] as PackageType[]).map(pt => (
                  <OptionTile key={pt} selected={packageType === pt} onClick={() => setPackageType(pt)}
                    icon={pt === 'SESSION_COUNT' ? <Layers className="w-5 h-5" /> : <CalendarClock className="w-5 h-5" />}
                    title={t(pt === 'SESSION_COUNT' ? 'coach.packages.sessionBundle' : 'coach.packages.timeBased')}
                    hint={t(pt === 'SESSION_COUNT' ? 'coach.packages.sessionBundleHint' : 'coach.packages.timeBasedHint')} />
                ))}
              </div>
            </fieldset>

            <TextField label={t('coach.packages.name')} required value={name} onChange={e => setName(e.target.value)}
              placeholder={t('coach.packages.namePlaceholder')} />

            {/* Three options, and only for an independent coach. "Both" sells
                one pool of credits the client spends either way — which a
                gym-affiliated coach cannot offer, because their in-person
                packages belong to the gym. */}
            {isGymAffiliated ? (
              <p className="text-xs text-ink-700 rounded-input bg-ink-100 px-3 py-2">{t('coach.packages.onlineOnlyNote')}</p>
            ) : (
              <fieldset>
                <legend className="text-xs text-ink-500 mb-2">{t('coach.packages.deliveryLabel')}</legend>
                <div className="grid grid-cols-3 gap-2">
                  {(['IN_PERSON', 'ONLINE', 'BOTH'] as PackageDelivery[]).map(mode => (
                    <OptionTile key={mode} compact selected={delivery === mode} onClick={() => setDelivery(mode)}
                      icon={mode === 'IN_PERSON' ? <UserRound className="w-5 h-5" /> : mode === 'ONLINE' ? <MonitorSmartphone className="w-5 h-5" /> : <Shuffle className="w-5 h-5" />}
                      title={t(deliveryLabelKey(mode))} />
                  ))}
                </div>
              </fieldset>
            )}

            <div>
              <span className="block text-xs text-ink-500 mb-2">
                {t(packageType === 'SESSION_COUNT' ? 'coach.packages.numberOfSessions' : 'coach.packages.durationDays')}
              </span>
              {packageType === 'SESSION_COUNT' ? (
                <Stepper value={Number(sessionCount) || 1} onChange={n => setSessionCount(String(n))}
                  label={t('coach.packages.numberOfSessions')} suffix={t('coach.packages.sessionsUnit')} />
              ) : (
                <Stepper value={Number(durationDays) || 1} onChange={n => setDurationDays(String(n))} max={3650}
                  label={t('coach.packages.durationDays')} suffix={t('coach.packages.daysUnit')} />
              )}
            </div>

            {/* The number clients will see — set large, like a price tag.
                Above zero, as the server requires: a package is always sold. */}
            <label className="block">
              <span className="block text-xs text-ink-500 mb-2">{t('coach.packages.priceEgp')}</span>
              <span className="flex items-baseline gap-2 border-b-2 border-ink-100 focus-within:border-border-brand pb-1 transition-colors">
                <span className="text-lg font-bold text-ink-500">EGP</span>
                <input type="number" inputMode="decimal" min="0.01" step="0.01" required value={price}
                  onChange={e => setPrice(e.target.value)} placeholder="2,000"
                  className="flex-1 min-w-0 bg-transparent text-[34px] leading-tight font-bold text-ink-900 tabular-nums outline-none placeholder:text-ink-500" />
              </span>
              {perUnit && <span className="block text-xs text-ink-500 mt-1.5">{perUnit}</span>}
            </label>

            {/* Only offered to a coach who is actually cleared to write diet
                plans — the server refuses the flag from anyone else. */}
            {nutrition?.canApplyDietPlans && (
              <div className="flex items-start gap-3">
                <div className="flex-1">
                  <p className="text-sm font-semibold text-ink-900">{t('coach.packages.includesDietPlan')}</p>
                  <p className="text-xs text-ink-500 mt-0.5">{t('coach.packages.includesDietPlanHint')}</p>
                </div>
                <Switch checked={includesDietPlan} onChange={setIncludesDietPlan} label={t('coach.packages.includesDietPlan')} />
              </div>
            )}

            <Button type="submit" fullWidth loading={submitting} disabled={!name.trim() || !(Number(price) > 0)}>
              {submitting ? t('common.saving') : t('coach.packages.create')}
            </Button>
          </form>
        )}

        {/* ── Clients holding these packages ─────────────────────────────── */}
        {view === 'clients' && profileId && (
          <PackageClientsList coachProfileId={profileId} onMessage={messageClient} />
        )}
      </div>

      {menuPkg && (
        <Sheet label={menuPkg.name} onClose={() => setMenuPkg(null)}>
          <p className="text-lg font-bold text-ink-900">{menuPkg.name}</p>
          <p className="text-sm text-ink-500 tabular-nums">{fmt.egpWhole(Number(menuPkg.price))} · {t(menuPkg.isActive ? 'coach.packages.active' : 'coach.packages.inactive')}</p>
          <div className="mt-3">
            {menuPkg.isActive ? (
              <SheetAction icon={<PauseCircle className="w-5 h-5" />} label={t('coach.packages.deactivate')}
                hint={t('coach.packages.deactivateHint')} disabled={busyId === menuPkg.id}
                onClick={async () => { await handleDeactivate(menuPkg.id); setMenuPkg(null) }} />
            ) : (
              <SheetAction icon={<PlayCircle className="w-5 h-5" />} label={t('coach.packages.reactivate')}
                hint={t('coach.packages.reactivateHint')} disabled={busyId === menuPkg.id}
                onClick={async () => { await handleReactivate(menuPkg.id); setMenuPkg(null) }} />
            )}
            {/* Deactivate pauses sales; delete is for one you never want back. */}
            <SheetAction icon={<Trash2 className="w-5 h-5" />} danger label={t('common.delete')}
              hint={t('coach.packages.deleteHint')}
              onClick={() => { setDeletePkg(menuPkg); setMenuPkg(null) }} />
          </div>
        </Sheet>
      )}

      <ConfirmModal
        open={deletePkg !== null}
        title={t('coach.packages.deleteTitle', { name: deletePkg?.name ?? '' })}
        message={t('coach.packages.deleteMessage')}
        confirmLabel={t('common.delete')}
        destructive
        busy={deleting}
        onCancel={() => setDeletePkg(null)}
        onConfirm={handleDelete}
      />
    </div>
  )
}

/** A selectable tile: icon, title, optional one-line hint. */
function OptionTile({ selected, onClick, icon, title, hint, compact = false }: {
  selected: boolean
  onClick: () => void
  icon: React.ReactNode
  title: string
  hint?: string
  compact?: boolean
}) {
  return (
    <button type="button" onClick={onClick} aria-pressed={selected}
      className={`relative rounded-2xl border transition-colors ${compact ? 'px-2 py-3 text-center' : 'p-3.5 text-start'} ${
        selected ? 'border-border-brand bg-surface-tint-1' : 'border-ink-100 bg-surface'}`}>
      <span className={`flex ${compact ? 'justify-center' : ''} ${selected ? 'text-brand' : 'text-ink-500'}`} aria-hidden>{icon}</span>
      <span className={`block mt-2 font-semibold ${compact ? 'text-xs' : 'text-sm'} ${selected ? 'text-ink-900' : 'text-ink-700'}`}>{title}</span>
      {hint && <span className="block text-[11px] text-ink-500 mt-0.5 leading-snug">{hint}</span>}
      {selected && <span aria-hidden className="absolute top-2.5 end-2.5 w-2 h-2 rounded-full bg-brand-fill" />}
    </button>
  )
}

/**
 * Packages carry no picture, so each gets one of four photographs from the
 * owner's draft: a laptop for online, gym equipment otherwise (picked by id so
 * a package keeps its picture). Swap for real art when packages get images.
 */
const IN_PERSON_ART = ['/img/pkg-dumbbells.jpg', '/img/pkg-kettlebell.jpg', '/img/pkg-rings.jpg']
function packageArt(p: CoachPackageResponse) {
  return p.deliveryMode === 'ONLINE' ? '/img/pkg-laptop.jpg' : IN_PERSON_ART[p.id % IN_PERSON_ART.length]
}
