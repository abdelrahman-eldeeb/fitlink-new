import { useEffect, useMemo, useState } from 'react'
import { Wallet, Users } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { membershipsApi } from '../../api/memberships'
import { ApiError } from '../../api/client'
import type { MembershipTierResponse, GymMembershipPurchaseResponse } from '../../types'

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
      })
      setName(''); setPrice(''); setDescription('')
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

        <Card>
          <p className="font-semibold text-ink-900 mb-3">New membership tier</p>
          <form onSubmit={handleCreate} className="space-y-3">
            <TextField label="Tier name" required value={name} onChange={e => setName(e.target.value)}
              placeholder="Monthly Unlimited" />

            <TextField label="Access duration (days)" type="number" min={1} required
              value={durationDays} onChange={e => setDurationDays(e.target.value)} />

            <TextField label="Price (EGP)" type="number" min={0} step="0.01" required
              value={price} onChange={e => setPrice(e.target.value)} placeholder="1500" />

            <TextArea label="Description (optional)" value={description}
              onChange={e => setDescription(e.target.value)} placeholder="Full gym access, all classes included" />

            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Saving…' : 'Create Membership Tier'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Your membership tiers</p>
          {tiers.length === 0 ? (
            <EmptyState icon={<Wallet className="w-6 h-6 text-teal-600" />} title="No membership tiers yet" />
          ) : (
            <div className="space-y-2">
              {tiers.map(t => (
                <Card key={t.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <p className="font-semibold text-ink-900">{t.name}</p>
                      <p className="text-xs text-ink-500">{t.durationDays} days access</p>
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

        <div>
          <p className="font-semibold text-ink-900 mb-2">Purchases</p>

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
      </div>
    </div>
  )
}
