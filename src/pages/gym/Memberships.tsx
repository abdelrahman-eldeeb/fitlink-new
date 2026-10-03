import { useEffect, useMemo, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { ChevronDown, Layers, MoreHorizontal, PauseCircle, PlayCircle, Plus, Trash2, Users, Wallet } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Initials, Sheet, SheetAction, StatTile, StatusDot, StatusTabs, Stepper, Switch } from '../../components/CoachUI'
import { Button } from '../../components/Button'
import { TextField, TextArea } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { ConfirmModal } from '../../components/ConfirmModal'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { membershipsApi } from '../../api/memberships'
import { ApiError } from '../../api/client'
import { ClientSearchField } from '../../components/ListFilters'
import type { Lifecycle } from '../../components/ListFilters'
import { isExpiringSoon, matchesName } from '../../lib/lifecycle'
import type { MembershipTierResponse, GymMembershipPurchaseResponse } from '../../types'

type Tab = 'members' | 'tiers'

function isMembershipPending(m: GymMembershipPurchaseResponse) {
  return new Date(m.expiresAt) > new Date()
}

/** Anyone who bought a membership here is a client of this gym, so their
 *  name doubles as a way into their profile — same page the gym reaches
 *  from Attendance. Not when the server says it would not open: a cash sale
 *  the gym turned down, or a membership refunded in full, is no purchase
 *  (owner, 2026-09-18), and the link would only lead to "not found". */
function ClientProfileLink({ clientProfileId, reachable, children }: {
  clientProfileId: number
  reachable: boolean | null | undefined
  children: React.ReactNode
}) {
  if (!reachable) return <span className="block font-semibold text-ink-900 truncate">{children}</span>
  return (
    <Link to={`/gym/clients/${clientProfileId}/profile`}
      className="block font-semibold text-ink-900 truncate hover:text-brand">
      {children}
    </Link>
  )
}

function groupByClient(items: GymMembershipPurchaseResponse[]) {
  const groups = new Map<number, GymMembershipPurchaseResponse[]>()
  for (const item of items) {
    const list = groups.get(item.clientProfileId) ?? []
    list.push(item)
    groups.set(item.clientProfileId, list)
  }
  return [...groups.values()]
}

// A client can only have one active membership per gym going forward, but
// older data can still have several — only show their most recent pending one.
function keepMostRecentPerClient(items: GymMembershipPurchaseResponse[]) {
  return groupByClient(items).map(group =>
    group.reduce((latest, item) =>
      new Date(item.purchasedAt) > new Date(latest.purchasedAt) ? item : latest
    )
  )
}

export function GymMemberships() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [tiers, setTiers] = useState<MembershipTierResponse[]>([])
  const { showToast } = useToast()
  /* Members or tiers, in the URL so the dashboard can open the tiers tab
     (and the new-tier form, with ?new=1) directly. Replaced, not pushed:
     switching tabs is not a step Back should undo. */
  const [searchParams, setSearchParams] = useSearchParams()
  const tab: Tab = searchParams.get('tab') === 'tiers' ? 'tiers' : 'members'
  function selectTab(next: Tab) {
    setSearchParams(next === 'tiers' ? { tab: 'tiers' } : {}, { replace: true })
  }
  const [newTierOpen, setNewTierOpen] = useState(() => searchParams.get('new') === '1')
  // The tier whose ⋯ menu is open.
  const [menuFor, setMenuFor] = useState<number | null>(null)
  const [name, setName] = useState('')
  const [price, setPrice] = useState('')
  const [durationDays, setDurationDays] = useState('30')
  const [description, setDescription] = useState('')
  const [includesClasses, setIncludesClasses] = useState(false)
  const [deleteTier, setDeleteTier] = useState<MembershipTierResponse | null>(null)
  const [deleting, setDeleting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [purchases, setPurchases] = useState<GymMembershipPurchaseResponse[]>([])
  const [selectedByClient, setSelectedByClient] = useState<Record<number, number>>({})
  const [query, setQuery] = useState('')
  const [lifecycle, setLifecycle] = useState<Lifecycle>('active')
  const [expiringOnly, setExpiringOnly] = useState(false)

  function load() {
    if (!profileId) return
    membershipsApi.listForGym(profileId).then(setTiers)
    membershipsApi.listPurchasesForGym(profileId).then(setPurchases).catch(() => {})
  }
  useEffect(load, [profileId])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSubmitting(true); setError(null)
    try {
      await membershipsApi.create(profileId, {
        name,
        price: Number(price),
        durationDays: Number(durationDays),
        description: description || null,
        includesClasses,
      })
      showToast(t('gym.memberships.tierCreated'))
      setNewTierOpen(false)
      setName(''); setPrice(''); setDescription(''); setIncludesClasses(false)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.memberships.createFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleDeleteTier() {
    if (deleteTier === null) return
    setDeleting(true)
    setError(null)
    try {
      await membershipsApi.delete(deleteTier.id)
      setDeleteTier(null)
      showToast(t('gym.memberships.tierDeleted'))
      load()
    } catch (err) {
      // The "someone already bought it" refusal is the useful case, and it is
      // the server's message that explains what to do instead.
      setDeleteTier(null)
      setError(err instanceof ApiError ? err.message : t('gym.memberships.deleteFailed'))
    } finally {
      setDeleting(false)
    }
  }

  async function handleSetTierActive(id: number, active: boolean) {
    setBusyId(id)
    setError(null)
    try {
      if (active) await membershipsApi.activate(id)
      else await membershipsApi.deactivate(id)
      showToast(t(active ? 'gym.memberships.tierActivated' : 'gym.memberships.tierDeactivated'))
      load()
    } catch (err) {
      setError(err instanceof ApiError
        ? err.message
        : t(active ? 'coach.packages.reactivateFailed' : 'coach.packages.deactivateFailed'))
    } finally {
      setBusyId(null)
    }
  }

  const pendingPurchases   = useMemo(
    () => keepMostRecentPerClient(purchases.filter(isMembershipPending)), [purchases])
  const completedPurchases = useMemo(() => groupByClient(purchases.filter(p => !isMembershipPending(p))), [purchases])

  /* A membership runs on the clock alone — no session tally — so "expiring
     soon" here is purely 75% of the way from start date to expiry date. */
  const expiringCount = useMemo(
    () => pendingPurchases.filter(p => isExpiringSoon(p)).length, [pendingPurchases])

  const shownActive = pendingPurchases.filter(p =>
    matchesName(p.clientFullName, query) && (!expiringOnly || isExpiringSoon(p)))
  // Grouped per client, so a group matches when the client's name does — every
  // row in it carries the same name.
  const shownCompleted = completedPurchases.filter(g => matchesName(g[0].clientFullName, query))

  const menuTier = menuFor ? tiers.find(x => x.id === menuFor) ?? null : null
  const lifeTab: 'active' | 'expiring' | 'completed' =
    lifecycle === 'completed' ? 'completed' : expiringOnly ? 'expiring' : 'active'

  return (
    <div>
      {/* A tab-bar screen: no Back (navigation contract). */}
      <TopHeader title={t('gym.home.memberships')} subtitle={t('gym.memberships.subtitle')} showBack={false} />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}

        {/* The owner's draft tiles: who holds a membership now, and how many
            tiers are on sale. Each opens its tab. */}
        <div className="flex gap-3 pt-1 pb-4">
          <button type="button" onClick={() => selectTab('members')} className="flex-1 min-w-0 flex text-start">
            <StatTile icon={<Users className="w-5 h-5" />} value={pendingPurchases.length}
              label={t('gym.coachSetup.activeMembers')} />
          </button>
          <button type="button" onClick={() => selectTab('tiers')} className="flex-1 min-w-0 flex text-start">
            <StatTile tone="amber" icon={<Layers className="w-5 h-5" />} value={tiers.filter(x => x.isActive).length}
              label={t('gym.coachSetup.tiersOnSale')} />
          </button>
        </div>

        <StatusTabs<Tab> value={tab} onChange={selectTab} options={[
          { value: 'members', label: t('gym.memberships.tab.members'), count: pendingPurchases.length,
            icon: <Users className="w-4 h-4" /> },
          { value: 'tiers', label: t('gym.memberships.tab.tiers'), count: tiers.length,
            icon: <Layers className="w-4 h-4" /> },
        ]} />

        {tab === 'members' && (
          <section className="pt-3">
            {/* Search plus active / expiring / completed — the same filter
                language as the coach's My Clients. */}
            <ClientSearchField value={query} onChange={setQuery} />
            <div className="mt-2 -mx-5 px-5 flex gap-2 overflow-x-auto" role="radiogroup" aria-label={t('gym.memberships.purchases')}>
              {([
                ['active', t('filters.active'), pendingPurchases.length],
                ['expiring', t('filters.expiringSoon'), expiringCount],
                ['completed', t('filters.completed'), null],
              ] as const).map(([key, label, count]) => {
                const on = lifeTab === key
                return (
                  <button key={key} type="button" role="radio" aria-checked={on}
                    onClick={() => {
                      setLifecycle(key === 'completed' ? 'completed' : 'active')
                      setExpiringOnly(key === 'expiring')
                    }}
                    className={`h-9 px-3 shrink-0 whitespace-nowrap rounded-full text-sm font-semibold inline-flex items-center gap-1.5 border transition-colors ${
                      on ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-700'}`}>
                    {label}
                    {count != null && count > 0 && (
                      <span className={`min-w-5 h-5 px-1.5 rounded-full text-[11px] font-bold inline-flex items-center justify-center tabular-nums ${
                        key === 'expiring' ? 'bg-amber-50 text-amber-700' : 'bg-ink-100 text-ink-700'}`}>{count}</span>
                    )}
                  </button>
                )
              })}
            </div>

            {lifecycle === 'active' ? (
              shownActive.length === 0 ? (
                <EmptyState icon={<Users className="w-6 h-6 text-brand" />}
                  title={pendingPurchases.length === 0 ? t('gym.memberships.noActive') : t('filters.noMatches')}
                  description={pendingPurchases.length === 0 && tiers.length === 0 ? t('gym.home.noTiersHint') : undefined}
                  action={pendingPurchases.length === 0 && tiers.length === 0
                    ? { label: t('gym.memberships.newTier'), onClick: () => { selectTab('tiers'); setNewTierOpen(true) } }
                    : undefined} />
              ) : (
                <ul className="mt-1">
                  {shownActive.map(p => (
                    <li key={p.id} className="flex items-center gap-3 py-3 border-b border-ink-100 last:border-0">
                      <Initials name={p.clientFullName} size={40} />
                      <div className="flex-1 min-w-0">
                        <ClientProfileLink clientProfileId={p.clientProfileId} reachable={p.clientProfileReachable}>
                          {p.clientFullName}
                        </ClientProfileLink>
                        <p className="text-xs text-ink-500 truncate">{p.tierName}</p>
                        <p className="text-xs text-ink-500">
                          {t('coach.clients.expires', {
                            date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                          })}
                        </p>
                      </div>
                      <div className="text-end shrink-0">
                        <span className="block text-sm font-semibold text-ink-900 tabular-nums"><bdi>{fmt.egp(p.pricePaid)}</bdi></span>
                        {/* Flagged on the row as well as filterable, so a gym
                            scrolling the full list still spots them. */}
                        {isExpiringSoon(p) && <StatusDot tone="amber">{t('filters.expiringSoon')}</StatusDot>}
                      </div>
                    </li>
                  ))}
                </ul>
              )
            ) : (
              shownCompleted.length === 0 ? (
                <EmptyState icon={<Users className="w-6 h-6 text-brand" />}
                  title={completedPurchases.length === 0 ? t('gym.memberships.noCompleted') : t('filters.noMatches')} />
              ) : (
                <ul className="mt-1">
                  {shownCompleted.map(group => {
                    const client = group[0]
                    const selectedId = selectedByClient[client.clientProfileId] ?? group[0].id
                    const selected = group.find(g => g.id === selectedId) ?? group[0]
                    return (
                      <li key={client.clientProfileId} className="flex items-start gap-3 py-3 border-b border-ink-100 last:border-0">
                        <Initials name={client.clientFullName} size={40} />
                        <div className="flex-1 min-w-0">
                          <ClientProfileLink clientProfileId={client.clientProfileId}
                            reachable={group.some(g => g.clientProfileReachable)}>
                            {client.clientFullName}
                          </ClientProfileLink>
                          {group.length === 1 ? (
                            <p className="text-xs text-ink-500 truncate">
                              {client.tierName} · {t('coach.clients.expiredOn', {
                                date: fmt.date(client.expiresAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                              })}
                            </p>
                          ) : (
                            <>
                              {/* Several past memberships: pick which one to read. */}
                              <label className="relative mt-0.5 flex items-center gap-1 text-xs text-ink-700 font-semibold">
                                <span className="truncate">
                                  {t('coach.clients.purchasedOption', {
                                    name: selected.tierName,
                                    date: fmt.date(selected.purchasedAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                                  })}
                                </span>
                                <ChevronDown className="w-3.5 h-3.5 shrink-0" aria-hidden />
                                <select value={selectedId} aria-label={client.clientFullName}
                                  onChange={e => setSelectedByClient(prev => ({
                                    ...prev, [client.clientProfileId]: Number(e.target.value),
                                  }))}
                                  className="absolute inset-0 w-full h-full opacity-0 cursor-pointer">
                                  {group.map(g => (
                                    <option key={g.id} value={g.id}>
                                      {t('coach.clients.purchasedOption', {
                                        name: g.tierName,
                                        date: fmt.date(g.purchasedAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                                      })}
                                    </option>
                                  ))}
                                </select>
                              </label>
                              <p className="text-xs text-ink-500">
                                {t('coach.clients.expiredOn', {
                                  date: fmt.date(selected.expiresAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                                })}
                              </p>
                            </>
                          )}
                        </div>
                        <span className="text-sm font-semibold text-ink-900 tabular-nums shrink-0"><bdi>{fmt.egp(selected.pricePaid)}</bdi></span>
                      </li>
                    )
                  })}
                </ul>
              )
            )}
          </section>
        )}

        {tab === 'tiers' && (
          <section className="pt-3">
            <div className="border-y border-ink-100">
              <button type="button" onClick={() => setNewTierOpen(o => !o)} aria-expanded={newTierOpen}
                className="w-full flex items-center gap-3 py-3.5 text-start">
                <Plus className="w-5 h-5 text-brand shrink-0" aria-hidden />
                <span className="flex-1 text-[15px] font-semibold text-ink-900">{t('gym.memberships.newTier')}</span>
                <ChevronDown className={`w-4 h-4 text-ink-500 transition-transform ${newTierOpen ? 'rotate-180' : ''}`} aria-hidden />
              </button>
              {newTierOpen && (
                <form onSubmit={handleCreate} className="space-y-4 pb-5 fl-fade-in">
                  <TextField label={t('gym.memberships.tierName')} required value={name} onChange={e => setName(e.target.value)}
                    placeholder={t('gym.memberships.tierNamePlaceholder')} />
                  <div className="grid grid-cols-2 gap-3">
                    <div>
                      <span className="text-sm font-medium text-ink-700 mb-1.5 block">{t('coach.packages.durationDays')}</span>
                      <Stepper label={t('coach.packages.durationDays')} value={Number(durationDays) || 1} min={1} max={3650}
                        onChange={n => setDurationDays(String(n))} />
                    </div>
                    {/* More than 1 EGP, as the server requires (owner, 2026-09-16). */}
                    <label className="block">
                      <span className="text-sm font-medium text-ink-700 mb-1.5 block">{t('coach.packages.priceEgp')}</span>
                      <span className="flex items-center h-12 px-4 rounded-xl border border-ink-200 bg-surface focus-within:border-border-brand">
                        <span className="text-sm text-ink-500 me-2">EGP</span>
                        <input type="number" min="1.01" step="0.01" required inputMode="decimal"
                          value={price} onChange={e => setPrice(e.target.value)} placeholder="1500"
                          className="flex-1 min-w-0 bg-transparent text-base font-semibold text-ink-900 outline-none tabular-nums" />
                      </span>
                    </label>
                  </div>
                  <TextArea label={t('gym.memberships.description')} value={description}
                    onChange={e => setDescription(e.target.value)} placeholder={t('gym.memberships.descriptionPlaceholder')} />
                  {/* Off by default. A tier that includes classes lets members
                      take a place without paying at the door, so it has to be a
                      deliberate choice rather than something a gym opts out of. */}
                  <div className="flex items-start gap-3">
                    <span className="flex-1 min-w-0">
                      <span className="text-sm font-semibold text-ink-900 block">{t('gym.memberships.includeClasses')}</span>
                      <span className="text-xs text-ink-500">{t('gym.memberships.includeClassesHint')}</span>
                    </span>
                    <Switch checked={includesClasses} onChange={setIncludesClasses} label={t('gym.memberships.includeClasses')} />
                  </div>
                  <p className="text-xs text-ink-500">{t('gym.memberships.coversWholeGym')}</p>
                  <Button type="submit" fullWidth loading={submitting}>
                    {submitting ? t('common.saving') : t('gym.memberships.createTier')}
                  </Button>
                </form>
              )}
            </div>

            {tiers.length === 0 ? (
              <EmptyState icon={<Wallet className="w-6 h-6 text-brand" />} title={t('gym.memberships.noTiers')}
                description={t('gym.home.noTiersHint')}
                action={{ label: t('gym.memberships.createOne'), onClick: () => setNewTierOpen(true) }} />
            ) : (
              <ul>
                {/* `tier`, not `t` — the loop variable used to shadow the translator. */}
                {tiers.map(tier => (
                  <li key={tier.id} className="py-3.5 border-b border-ink-100 last:border-0">
                    <div className="flex items-start gap-3">
                      <div className="flex-1 min-w-0">
                        <p className={`font-semibold leading-snug break-words ${tier.isActive ? 'text-ink-900' : 'text-ink-500'}`}>{tier.name}</p>
                        <div className="mt-0.5">
                          <StatusDot tone={tier.isActive ? 'brand' : 'muted'}>
                            {t(tier.isActive ? 'coach.packages.active' : 'coach.packages.inactive')}
                          </StatusDot>
                        </div>
                        <p className="text-xs text-ink-500 mt-0.5">
                          {t('client.packagePay.daysAccess', { count: tier.durationDays })}
                          {' · '}{t(tier.includesClasses ? 'gym.memberships.classesIncluded' : 'gym.memberships.sessionsOnly')}
                        </p>
                        {tier.description && <p className="text-xs text-ink-500 mt-1 line-clamp-2">{tier.description}</p>}
                      </div>
                      <span className="text-[15px] font-bold text-ink-900 tabular-nums shrink-0"><bdi>{fmt.egp(tier.price)}</bdi></span>
                      <button type="button" onClick={() => setMenuFor(tier.id)} aria-label={t('coachUi.more')}
                        disabled={busyId === tier.id}
                        className="w-10 h-10 -my-2 -me-2 shrink-0 flex items-center justify-center text-ink-500 rounded-full active:bg-ink-100 disabled:opacity-50">
                        <MoreHorizontal className="w-5 h-5" aria-hidden />
                      </button>
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </section>
        )}
      </div>

      {/* Deactivate pauses sales; delete is for a tier you never want back —
          separate on purpose, and the destructive one last. */}
      {menuTier && (
        <Sheet label={menuTier.name} onClose={() => setMenuFor(null)}>
          <p className="text-base font-bold text-ink-900 mb-1 truncate">{menuTier.name}</p>
          {menuTier.isActive ? (
            <SheetAction icon={<PauseCircle className="w-5 h-5" />} label={t('coach.packages.deactivate')}
              hint={t('gym.memberships.deactivateHint')}
              onClick={() => { handleSetTierActive(menuTier.id, false); setMenuFor(null) }} />
          ) : (
            <SheetAction icon={<PlayCircle className="w-5 h-5" />} label={t('coach.packages.reactivate')}
              onClick={() => { handleSetTierActive(menuTier.id, true); setMenuFor(null) }} />
          )}
          <SheetAction danger icon={<Trash2 className="w-5 h-5" />} label={t('common.delete')}
            onClick={() => { setDeleteTier(menuTier); setMenuFor(null) }} />
        </Sheet>
      )}

      <ConfirmModal
        open={deleteTier !== null}
        title={t('gym.memberships.deleteTitle', { name: deleteTier?.name ?? '' })}
        message={t('gym.memberships.deleteMessage')}
        confirmLabel={t('common.delete')}
        destructive
        busy={deleting}
        onCancel={() => setDeleteTier(null)}
        onConfirm={handleDeleteTier}
      />
    </div>
  )
}
