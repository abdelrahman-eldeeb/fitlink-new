import { useEffect, useMemo, useState } from 'react'
import { Wallet, Users } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { useAuth } from '../../context/AuthContext'
import { membershipsApi } from '../../api/memberships'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type {
  MembershipTierResponse, GymMembershipPurchaseResponse, CoachProfileResponse,
} from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

function isMembershipPending(m: GymMembershipPurchaseResponse) {
  return new Date(m.expiresAt) > new Date()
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
  const { profileId } = useAuth()
  const [tiers, setTiers] = useState<MembershipTierResponse[]>([])
  const [name, setName] = useState('')
  const [price, setPrice] = useState('')
  const [durationDays, setDurationDays] = useState('30')
  const [description, setDescription] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [purchases, setPurchases] = useState<GymMembershipPurchaseResponse[]>([])
  const [selectedByClient, setSelectedByClient] = useState<Record<number, number>>({})
  // '' = covers any coach at the gym; otherwise the tier is bound to that coach.
  const [tierCoachId, setTierCoachId] = useState('')
  const [pendingPayments, setPendingPayments] = useState<GymMembershipPurchaseResponse[]>([])
  const [payBusyId, setPayBusyId] = useState<number | null>(null)
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])

  function load() {
    if (!profileId) return
    membershipsApi.listForGym(profileId).then(setTiers)
    membershipsApi.listPurchasesForGym(profileId).then(setPurchases).catch(() => {})
    membershipsApi.listPendingPaymentsForGym(profileId).then(setPendingPayments).catch(() => {})
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches).catch(() => {})
  }
  useEffect(load, [profileId])

  /** Confirming activates the client's membership; rejecting voids the purchase. */
  async function handlePaymentDecision(clientMembershipId: number, received: boolean) {
    setPayBusyId(clientMembershipId)
    setError(null)
    try {
      if (received) await membershipsApi.confirmPayment(clientMembershipId)
      else await membershipsApi.rejectPayment(clientMembershipId)
      setPendingPayments(prev => prev.filter(p => p.id !== clientMembershipId))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not record that decision.')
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
        coachProfileId: tierCoachId ? Number(tierCoachId) : null,
      })
      setName(''); setPrice(''); setDescription(''); setTierCoachId('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create membership tier.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleDeactivate(id: number) {
    setBusyId(id)
    try {
      await membershipsApi.deactivate(id)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not deactivate.')
    } finally {
      setBusyId(null)
    }
  }

  const pendingPurchases   = useMemo(
    () => keepMostRecentPerClient(purchases.filter(isMembershipPending)), [purchases])
  const completedPurchases = useMemo(() => groupByClient(purchases.filter(p => !isMembershipPending(p))), [purchases])

  return (
    <div>
      <TopHeader title="Memberships" subtitle="Sell time-based access to your gym" />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <CollapsibleSection title={`Cash Payments${pendingPayments.length ? ` (${pendingPayments.length})` : ''}`}>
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
                      {p.clientFullName} · {formatEGP(p.pricePaid)} in cash
                    </p>
                    <div className="flex gap-2 mt-3">
                      <button disabled={payBusyId === p.id} onClick={() => handlePaymentDecision(p.id, true)}
                        className="flex-1 h-10 rounded-pill bg-teal-600 text-white text-sm font-semibold
                                   disabled:opacity-60">
                        {payBusyId === p.id ? 'Saving…' : 'Payment received'}
                      </button>
                      <button disabled={payBusyId === p.id} onClick={() => handlePaymentDecision(p.id, false)}
                        className="flex-1 h-10 rounded-pill border border-ink-200 text-ink-700 text-sm
                                   font-semibold disabled:opacity-60">
                        Not paid
                      </button>
                    </div>
                  </Card>
                ))}
              </div>
            )}
          </div>
        </CollapsibleSection>

        <CollapsibleSection title="New membership tier">
          <form onSubmit={handleCreate} className="space-y-3 pt-3">
            <TextField label="Tier name" required value={name} onChange={e => setName(e.target.value)}
              placeholder="Monthly Unlimited" />

            <TextField label="Access duration (days)" type="number" min={1} required
              value={durationDays} onChange={e => setDurationDays(e.target.value)} />

            <TextField label="Price (EGP)" type="number" min={0} step="0.01" required
              value={price} onChange={e => setPrice(e.target.value)} placeholder="1500" />

            <TextArea label="Description (optional)" value={description}
              onChange={e => setDescription(e.target.value)} placeholder="Full gym access, all classes included" />

            <SelectField label="Coach" value={tierCoachId}
              onChange={e => setTierCoachId(e.target.value)}>
              <option value="">Any coach at this gym</option>
              {coaches.map(c => (
                <option key={c.id} value={c.id}>{c.fullName} only</option>
              ))}
            </SelectField>
            <p className="text-xs text-ink-500 -mt-1">
              {tierCoachId
                ? 'Members on this tier can only book sessions with that coach.'
                : 'Members on this tier can book any of your coaches.'}
            </p>

            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Saving…' : 'Create Membership Tier'}
            </Button>
          </form>
        </CollapsibleSection>

        <CollapsibleSection title="Your membership tiers">
          <div className="pt-3">
          {tiers.length === 0 ? (
            <EmptyState icon={<Wallet className="w-6 h-6 text-teal-600" />} title="No membership tiers yet" />
          ) : (
            <div className="space-y-2">
              {tiers.map(t => (
                <Card key={t.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <p className="font-semibold text-ink-900">{t.name}</p>
                      <p className="text-xs text-ink-500">
                        {t.durationDays} days access
                        {t.coachName ? ` · ${t.coachName} only` : ' · any coach'}
                      </p>
                      {t.description && <p className="text-xs text-ink-500 mt-1">{t.description}</p>}
                      <p className="text-sm font-semibold text-teal-700 mt-1">{formatEGP(t.price)}</p>
                    </div>
                    {t.isActive ? (
                      <button onClick={() => handleDeactivate(t.id)} disabled={busyId === t.id}
                        className="text-xs text-red-600 font-semibold">
                        {busyId === t.id ? 'Saving…' : 'Deactivate'}
                      </button>
                    ) : (
                      <span className="text-xs text-ink-400 font-medium">Inactive</span>
                    )}
                  </div>
                </Card>
              ))}
            </div>
          )}
          </div>
        </CollapsibleSection>

        <CollapsibleSection title="Purchases">
          <div className="pt-3">
          <p className="text-xs font-semibold text-ink-500 uppercase mb-1">Pending</p>
          {pendingPurchases.length === 0 ? (
            <EmptyState icon={<Users className="w-6 h-6 text-teal-600" />} title="No pending memberships" />
          ) : (
            <div className="space-y-2">
              {pendingPurchases.map(p => (
                <Card key={p.id} className="flex justify-between items-center">
                  <div>
                    <p className="font-semibold text-ink-900">{p.clientFullName}</p>
                    <p className="text-xs text-ink-500">
                      {p.tierName} · expires {new Date(p.expiresAt).toLocaleDateString(undefined, {
                        month: 'short', day: 'numeric', year: 'numeric',
                      })}
                    </p>
                  </div>
                  <span className="text-sm font-semibold text-teal-700">{formatEGP(p.pricePaid)}</span>
                </Card>
              ))}
            </div>
          )}

          {completedPurchases.length > 0 && (
            <>
              <p className="text-xs font-semibold text-ink-500 uppercase mb-1 mt-4">Completed</p>
              <div className="space-y-2">
                {completedPurchases.map(group => {
                  const client = group[0]
                  if (group.length === 1) {
                    return (
                      <Card key={client.id} className="flex justify-between items-center">
                        <div>
                          <p className="font-semibold text-ink-900">{client.clientFullName}</p>
                          <p className="text-xs text-ink-500">{client.tierName}</p>
                        </div>
                        <span className="text-sm font-semibold text-teal-700">{formatEGP(client.pricePaid)}</span>
                      </Card>
                    )
                  }
                  const selectedId = selectedByClient[client.clientProfileId] ?? group[0].id
                  const selected = group.find(g => g.id === selectedId) ?? group[0]
                  return (
                    <Card key={client.clientProfileId}>
                      <p className="font-semibold text-ink-900 mb-2">{client.clientFullName}</p>
                      <select value={selectedId}
                        onChange={e => setSelectedByClient(prev => ({
                          ...prev, [client.clientProfileId]: Number(e.target.value),
                        }))}
                        className="w-full h-9 px-2 rounded-xl border border-ink-200 text-sm bg-white outline-none
                                   focus:border-teal-500 mb-2">
                        {group.map(g => (
                          <option key={g.id} value={g.id}>
                            {g.tierName} — purchased {new Date(g.purchasedAt).toLocaleDateString(undefined, {
                              month: 'short', day: 'numeric', year: 'numeric',
                            })}
                          </option>
                        ))}
                      </select>
                      <div className="flex justify-between items-center">
                        <p className="text-xs text-ink-500">
                          expired {new Date(selected.expiresAt).toLocaleDateString(undefined, {
                            month: 'short', day: 'numeric', year: 'numeric',
                          })}
                        </p>
                        <span className="text-sm font-semibold text-teal-700">{formatEGP(selected.pricePaid)}</span>
                      </div>
                    </Card>
                  )
                })}
              </div>
            </>
          )}
          </div>
        </CollapsibleSection>
      </div>
    </div>
  )
}
