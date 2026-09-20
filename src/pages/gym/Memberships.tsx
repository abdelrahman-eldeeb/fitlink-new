import { useEffect, useMemo, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Wallet, Users } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { ConfirmModal } from '../../components/ConfirmModal'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { membershipsApi } from '../../api/memberships'
import { ApiError } from '../../api/client'
import { ClientSearchField, LifecycleFilter } from '../../components/ListFilters'
import type { Lifecycle } from '../../components/ListFilters'
import { isExpiringSoon, matchesName } from '../../lib/lifecycle'
import type { MembershipTierResponse, GymMembershipPurchaseResponse } from '../../types'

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
  if (!reachable) return <span className="font-semibold text-ink-900">{children}</span>
  return (
    <Link to={`/gym/clients/${clientProfileId}/profile`}
      className="font-semibold text-ink-900 hover:text-brand">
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
  const [newTierOpen, setNewTierOpen] = useState(false)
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
  const [pendingPayments, setPendingPayments] = useState<GymMembershipPurchaseResponse[]>([])
  const [payBusyId, setPayBusyId] = useState<number | null>(null)
  const [query, setQuery] = useState('')
  const [lifecycle, setLifecycle] = useState<Lifecycle>('active')
  const [expiringOnly, setExpiringOnly] = useState(false)

  function load() {
    if (!profileId) return
    membershipsApi.listForGym(profileId).then(setTiers)
    membershipsApi.listPurchasesForGym(profileId).then(setPurchases).catch(() => {})
    membershipsApi.listPendingPaymentsForGym(profileId).then(setPendingPayments).catch(() => {})
  }
  useEffect(load, [profileId])

  /** Confirming activates the client's membership; rejecting voids the purchase. */
  async function handlePaymentDecision(clientMembershipId: number, received: boolean) {
    setPayBusyId(clientMembershipId)
    setError(null)
    try {
      if (received) await membershipsApi.confirmPayment(clientMembershipId)
      else await membershipsApi.rejectPayment(clientMembershipId)
      showToast(t(received ? 'coach.packages.paymentConfirmed' : 'coach.packages.paymentRejected'))
      setPendingPayments(prev => prev.filter(p => p.id !== clientMembershipId))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.decisionFailed'))
    } finally {
      setPayBusyId(null)
    }
  }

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

  return (
    <div>
      <TopHeader title={t('gym.home.memberships')} subtitle={t('gym.memberships.subtitle')} />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <CollapsibleSection title={`${t('coach.packages.cashPayments')}${pendingPayments.length ? ` (${pendingPayments.length})` : ''}`}>
          <div className="pt-3">
            {pendingPayments.length === 0 ? (
              <p className="text-sm text-ink-500">
                Nothing waiting. A membership bought with cash lands here and only activates
                once you confirm the money arrived.
              </p>
            ) : (
              <div className="space-y-2">
                {pendingPayments.map(p => (
                  <Card key={p.id} className="border-amber-200 bg-amber-50">
                    <p className="font-semibold text-ink-900">{p.tierName}</p>
                    <p className="text-xs text-ink-500 mt-0.5">
                      <ClientProfileLink clientProfileId={p.clientProfileId} reachable={p.clientProfileReachable}>
                        {p.clientFullName}
                      </ClientProfileLink>
                      {' · '}{fmt.egp(p.pricePaid)} in cash
                    </p>
                    <div className="flex gap-2 mt-3">
                      <button disabled={payBusyId === p.id} onClick={() => handlePaymentDecision(p.id, true)}
                        className="flex-1 h-10 rounded-pill bg-brand-fill text-on-fill text-sm font-semibold
                                   disabled:opacity-60">
                        {payBusyId === p.id ? t('common.saving') : t('coach.packages.paymentReceived')}
                      </button>
                      <button disabled={payBusyId === p.id} onClick={() => handlePaymentDecision(p.id, false)}
                        className="flex-1 h-10 rounded-pill border border-ink-200 text-ink-700 text-sm
                                   font-semibold disabled:opacity-60">
                        {t('coach.packages.notPaid')}
                      </button>
                    </div>
                  </Card>
                ))}
              </div>
            )}
          </div>
        </CollapsibleSection>

        <CollapsibleSection title={t('gym.memberships.newTier')} open={newTierOpen} onOpenChange={setNewTierOpen}>
          <form onSubmit={handleCreate} className="space-y-3 pt-3">
            <TextField label={t('gym.memberships.tierName')} required value={name} onChange={e => setName(e.target.value)}
              placeholder={t('gym.memberships.tierNamePlaceholder')} />

            <TextField label={t('coach.packages.durationDays')} type="number" min={1} required
              value={durationDays} onChange={e => setDurationDays(e.target.value)} />

            {/* More than 1 EGP, as the server requires (owner, 2026-09-16). */}
            <TextField label={t('coach.packages.priceEgp')} type="number" min="1.01" step="0.01" required
              value={price} onChange={e => setPrice(e.target.value)} placeholder="1500" />

            <TextArea label={t('gym.memberships.description')} value={description}
              onChange={e => setDescription(e.target.value)} placeholder={t('gym.memberships.descriptionPlaceholder')} />

            {/* Off by default. A tier that includes classes lets members take a
                place without paying at the door, so it has to be a deliberate
                choice rather than something a gym opts out of. */}
            <label className="flex items-start gap-3 py-1 cursor-pointer">
              <input type="checkbox" checked={includesClasses}
                onChange={e => setIncludesClasses(e.target.checked)}
                className="mt-0.5 w-4 h-4 accent-brand-fill" />
              <span>
                <span className="text-sm font-medium text-ink-900 block">{t('gym.memberships.includeClasses')}</span>
                <span className="text-xs text-ink-500">
                  {t('gym.memberships.includeClassesHint')}
                </span>
              </span>
            </label>

            <p className="text-xs text-ink-500">
              {t('gym.memberships.coversWholeGym')}
            </p>

            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? t('common.saving') : t('gym.memberships.createTier')}
            </Button>
          </form>
        </CollapsibleSection>

        <CollapsibleSection title={t('gym.memberships.yourTiers')}>
          <div className="pt-3">
          {tiers.length === 0 ? (
            <EmptyState icon={<Wallet className="w-6 h-6 text-brand" />} title={t('gym.memberships.noTiers')}
              action={{ label: t('gym.memberships.createOne'), onClick: () => setNewTierOpen(true) }} />
          ) : (
            <div className="space-y-2">
              {/* `tier`, not `t` — the loop variable used to shadow the translator. */}
              {tiers.map(tier => (
                <Card key={tier.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <p className="font-semibold text-ink-900">{tier.name}</p>
                      <p className="text-xs text-ink-500">
                        {t('client.packagePay.daysAccess', { count: tier.durationDays })}
                        {' · '}{t(tier.includesClasses ? 'gym.memberships.classesIncluded' : 'gym.memberships.sessionsOnly')}
                      </p>
                      {tier.description && <p className="text-xs text-ink-500 mt-1">{tier.description}</p>}
                      <p className="text-sm font-semibold text-brand mt-1">{fmt.egp(tier.price)}</p>
                    </div>
                    <div className="text-end flex-shrink-0">
                      {tier.isActive ? (
                        <button onClick={() => handleSetTierActive(tier.id, false)} disabled={busyId === tier.id}
                          className="py-2 -my-2 text-xs text-red-600 font-semibold">
                          {busyId === tier.id ? t('common.saving') : t('coach.packages.deactivate')}
                        </button>
                      ) : (
                        <>
                          <span className="block text-xs text-ink-400 font-medium">{t('coach.packages.inactive')}</span>
                          <button onClick={() => handleSetTierActive(tier.id, true)} disabled={busyId === tier.id}
                            className="text-xs text-brand font-semibold mt-1">
                            {busyId === tier.id ? t('common.saving') : t('coach.packages.reactivate')}
                          </button>
                        </>
                      )}
                      {/* Separate from deactivate on purpose: one pauses sales,
                          this one is for a tier you never want back. */}
                      <button onClick={() => setDeleteTier(tier)} disabled={busyId === tier.id}
                        className="block ms-auto text-xs text-ink-400 font-semibold mt-2">
                        {t('common.delete')}
                      </button>
                    </div>
                  </div>
                </Card>
              ))}
            </div>
          )}
          </div>
        </CollapsibleSection>

        <CollapsibleSection title={t('gym.memberships.purchases')}>
          <div className="pt-3">
          {/* Search plus the active/completed switch. The two stages used to
              print one after the other, which meant scrolling past every
              current member to reach a lapsed one. */}
          <div className="space-y-2 mb-3">
            <ClientSearchField value={query} onChange={setQuery} />
            <LifecycleFilter
              value={lifecycle}
              onChange={setLifecycle}
              expiringSoon={expiringOnly}
              onExpiringSoonChange={setExpiringOnly}
              expiringCount={expiringCount}
            />
          </div>

          {lifecycle === 'active' ? (
          shownActive.length === 0 ? (
            <EmptyState icon={<Users className="w-6 h-6 text-brand" />}
              title={pendingPurchases.length === 0 ? t('gym.memberships.noActive') : t('filters.noMatches')} />
          ) : (
            <div className="space-y-2">
              {shownActive.map(p => (
                <Card key={p.id} className="flex justify-between items-center">
                  <div>
                    <ClientProfileLink clientProfileId={p.clientProfileId} reachable={p.clientProfileReachable}>
                      {p.clientFullName}
                    </ClientProfileLink>
                    <p className="text-xs text-ink-500">
                      {p.tierName} · {t('coach.clients.expires', {
                        date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                      })}
                    </p>
                  </div>
                  <div className="text-end flex-shrink-0">
                    <span className="text-sm font-semibold text-brand">{fmt.egp(p.pricePaid)}</span>
                    {/* Flagged on the row as well as filterable, so a gym
                        scrolling the full list still spots them. */}
                    {isExpiringSoon(p) && (
                      <span className="block mt-1 text-[10px] font-semibold px-2 py-0.5 rounded-pill
                                       bg-amber-50 text-amber-700">
                        {t('filters.expiringSoon')}
                      </span>
                    )}
                  </div>
                </Card>
              ))}
            </div>
          )
          ) : (
            shownCompleted.length === 0 ? (
              <EmptyState icon={<Users className="w-6 h-6 text-brand" />}
                title={completedPurchases.length === 0 ? t('gym.memberships.noCompleted') : t('filters.noMatches')} />
            ) : (
              <div className="space-y-2">
                {shownCompleted.map(group => {
                  const client = group[0]
                  if (group.length === 1) {
                    return (
                      <Card key={client.id} className="flex justify-between items-center">
                        <div>
                          <ClientProfileLink clientProfileId={client.clientProfileId}
                            reachable={client.clientProfileReachable}>
                            {client.clientFullName}
                          </ClientProfileLink>
                          <p className="text-xs text-ink-500">{client.tierName}</p>
                        </div>
                        <span className="text-sm font-semibold text-brand">{fmt.egp(client.pricePaid)}</span>
                      </Card>
                    )
                  }
                  const selectedId = selectedByClient[client.clientProfileId] ?? group[0].id
                  const selected = group.find(g => g.id === selectedId) ?? group[0]
                  return (
                    <Card key={client.clientProfileId}>
                      <p className="mb-2">
                        <ClientProfileLink clientProfileId={client.clientProfileId}
                          reachable={group.some(g => g.clientProfileReachable)}>
                          {client.clientFullName}
                        </ClientProfileLink>
                      </p>
                      <select value={selectedId}
                        onChange={e => setSelectedByClient(prev => ({
                          ...prev, [client.clientProfileId]: Number(e.target.value),
                        }))}
                        className="w-full h-9 px-2 rounded-xl border border-ink-200 text-sm bg-surface outline-none
                                   focus:border-border-brand mb-2">
                        {group.map(g => (
                          <option key={g.id} value={g.id}>
                            {t('coach.clients.purchasedOption', {
                              name: g.tierName,
                              date: fmt.date(g.purchasedAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                            })}
                          </option>
                        ))}
                      </select>
                      <div className="flex justify-between items-center">
                        <p className="text-xs text-ink-500">
                          {t('coach.clients.expiredOn', {
                            date: fmt.date(selected.expiresAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                          })}
                        </p>
                        <span className="text-sm font-semibold text-brand">{fmt.egp(selected.pricePaid)}</span>
                      </div>
                    </Card>
                  )
                })}
              </div>
            )
          )}
          </div>
        </CollapsibleSection>
      </div>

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
