import { useEffect, useMemo, useState } from 'react'
import { Users, Wallet } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { SectionBody } from '../../components/SectionBody'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { packagesApi } from '../../api/packages'
import { membershipsApi } from '../../api/memberships'
import type { CoachPackageClientResponse, GymMembershipPurchaseResponse } from '../../types'

function isPackagePending(p: CoachPackageClientResponse) {
  const notExpired = p.expiresAt == null || new Date(p.expiresAt) > new Date()
  const hasSessionsLeft = p.sessionsRemaining == null || p.sessionsRemaining > 0
  return notExpired && hasSessionsLeft
}

function isMembershipPending(m: GymMembershipPurchaseResponse) {
  return new Date(m.expiresAt) > new Date()
}

function groupByClient<T extends { clientProfileId: number; clientFullName: string }>(items: T[]) {
  const groups = new Map<number, T[]>()
  for (const item of items) {
    const list = groups.get(item.clientProfileId) ?? []
    list.push(item)
    groups.set(item.clientProfileId, list)
  }
  return [...groups.values()]
}

// A client can only have one active package/membership going forward, but
// older data can still have several — only show their most recent pending one.
function keepMostRecentPerClient<T extends { clientProfileId: number; purchasedAt: string }>(items: T[]) {
  const groups = new Map<number, T[]>()
  for (const item of items) {
    const list = groups.get(item.clientProfileId) ?? []
    list.push(item)
    groups.set(item.clientProfileId, list)
  }
  return [...groups.values()].map(group =>
    group.reduce((latest, item) =>
      new Date(item.purchasedAt) > new Date(latest.purchasedAt) ? item : latest
    )
  )
}

export function CoachClients() {
  const { profileId } = useAuth()
  const [selectedPackageByClient, setSelectedPackageByClient] = useState<Record<number, number>>({})
  const [selectedMembershipByClient, setSelectedMembershipByClient] = useState<Record<number, number>>({})

  /* Package clients and gym-membership clients are two independent lists, and
     the membership one needs an extra hop through the coach's gym. Behind one
     Promise.all the package list waited on both. */
  const packageSection = useSection(
    () => (profileId ? packagesApi.listClientsForCoach(profileId) : null),
    [profileId], [] as CoachPackageClientResponse[], 'Could not load your package clients.',
  )
  const membershipSection = useSection(
    () => {
      if (!profileId) return null
      return coachesApi.getById(profileId).then(async coach => {
        if (coach.affiliatedGymId == null) return { gymName: null, purchases: [] as GymMembershipPurchaseResponse[] }
        const purchases = await membershipsApi.listPurchasesForGym(coach.affiliatedGymId)
        return { gymName: coach.affiliatedGymDisplay, purchases }
      })
    },
    [profileId],
    { gymName: null as string | null, purchases: [] as GymMembershipPurchaseResponse[] },
    'Could not load your gym members.',
  )

  const packageClients = packageSection.data
  const membershipClients = membershipSection.data.purchases
  const gymName = membershipSection.data.gymName

  const packagePending   = useMemo(
    () => keepMostRecentPerClient(packageClients.filter(isPackagePending)), [packageClients])
  const packageCompleted = useMemo(() => groupByClient(packageClients.filter(p => !isPackagePending(p))), [packageClients])
  const membershipPending   = useMemo(
    () => keepMostRecentPerClient(membershipClients.filter(isMembershipPending)), [membershipClients])
  const membershipCompleted = useMemo(() => groupByClient(membershipClients.filter(m => !isMembershipPending(m))), [membershipClients])

  return (
    <div>
      <TopHeader title="My Clients" subtitle="Everyone subscribed to your packages or gym membership" showBack={false} />
      <div className="px-5 space-y-6 pb-8">

        <div>
          <p className="font-semibold text-ink-900 mb-2">Package clients</p>
          <SectionBody section={packageSection} rows={3}>

          <p className="text-xs font-semibold text-ink-500 uppercase mb-1">Pending</p>
          {packagePending.length === 0 ? (
            <EmptyState icon={<Users className="w-6 h-6 text-teal-600" />} title="No pending package clients" />
          ) : (
            <div className="space-y-2">
              {packagePending.map(p => (
                <Link key={p.id} to={`/coach/clients/${p.clientProfileId}/profile`}>
                  <Card className="hover:shadow-card-md transition-shadow">
                    <p className="font-semibold text-ink-900">{p.clientFullName}</p>
                    <p className="text-xs text-ink-500">
                      {p.packageName} ·{' '}
                      {p.packageType === 'SESSION_COUNT'
                        ? `${p.sessionsRemaining ?? 0} sessions left`
                        : p.expiresAt
                          ? `expires ${new Date(p.expiresAt).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })}`
                          : 'unlimited'}
                    </p>
                  </Card>
                </Link>
              ))}
            </div>
          )}

          {packageCompleted.length > 0 && (
            <>
              <p className="text-xs font-semibold text-ink-500 uppercase mb-1 mt-4">Completed</p>
              <div className="space-y-2">
                {packageCompleted.map(group => {
                  const client = group[0]
                  if (group.length === 1) {
                    return (
                      <Link key={client.id} to={`/coach/clients/${client.clientProfileId}/profile`}>
                        <Card className="hover:shadow-card-md transition-shadow">
                          <p className="font-semibold text-ink-900">{client.clientFullName}</p>
                          <p className="text-xs text-ink-500">{client.packageName}</p>
                        </Card>
                      </Link>
                    )
                  }
                  const selectedId = selectedPackageByClient[client.clientProfileId] ?? group[0].id
                  const selected = group.find(g => g.id === selectedId) ?? group[0]
                  return (
                    <Card key={client.clientProfileId}>
                      <div className="flex justify-between items-center gap-3 mb-2">
                        <p className="font-semibold text-ink-900">{client.clientFullName}</p>
                        <Link to={`/coach/clients/${client.clientProfileId}/profile`}
                          className="text-xs text-teal-700 font-semibold flex-shrink-0">
                          View profile →
                        </Link>
                      </div>
                      <select value={selectedId}
                        onChange={e => setSelectedPackageByClient(prev => ({
                          ...prev, [client.clientProfileId]: Number(e.target.value),
                        }))}
                        className="w-full h-9 px-2 rounded-xl border border-ink-200 text-sm bg-white outline-none
                                   focus:border-teal-500 mb-2">
                        {group.map(g => (
                          <option key={g.id} value={g.id}>
                            {g.packageName} — purchased {new Date(g.purchasedAt).toLocaleDateString(undefined, {
                              month: 'short', day: 'numeric', year: 'numeric',
                            })}
                          </option>
                        ))}
                      </select>
                      <p className="text-xs text-ink-500">
                        {selected.packageType === 'SESSION_COUNT'
                          ? `${selected.sessionsRemaining ?? 0} sessions left`
                          : selected.expiresAt
                            ? `expired ${new Date(selected.expiresAt).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })}`
                            : 'unlimited'}
                      </p>
                    </Card>
                  )
                })}
              </div>
            </>
          )}
          </SectionBody>
        </div>

        <SectionBody section={membershipSection} rows={3}>
        {gymName && (
          <div>
            <p className="font-semibold text-ink-900 mb-2">Gym membership clients</p>
            <p className="text-xs text-ink-500 mb-2">
              Anyone with an active membership at {gymName} — they can book a free in-person
              session with you once a day.
            </p>

            <p className="text-xs font-semibold text-ink-500 uppercase mb-1">Pending</p>
            {membershipPending.length === 0 ? (
              <EmptyState icon={<Wallet className="w-6 h-6 text-teal-600" />} title="No pending gym members" />
            ) : (
              <div className="space-y-2">
                {membershipPending.map(m => (
                  <Link key={m.id} to={`/coach/clients/${m.clientProfileId}/profile`}>
                    <Card className="hover:shadow-card-md transition-shadow">
                      <p className="font-semibold text-ink-900">{m.clientFullName}</p>
                      <p className="text-xs text-ink-500">
                        {m.tierName} · expires {new Date(m.expiresAt).toLocaleDateString(undefined, {
                          month: 'short', day: 'numeric', year: 'numeric',
                        })}
                      </p>
                    </Card>
                  </Link>
                ))}
              </div>
            )}

            {membershipCompleted.length > 0 && (
              <>
                <p className="text-xs font-semibold text-ink-500 uppercase mb-1 mt-4">Completed</p>
                <div className="space-y-2">
                  {membershipCompleted.map(group => {
                    const client = group[0]
                    if (group.length === 1) {
                      return (
                        <Link key={client.id} to={`/coach/clients/${client.clientProfileId}/profile`}>
                          <Card className="hover:shadow-card-md transition-shadow">
                            <p className="font-semibold text-ink-900">{client.clientFullName}</p>
                            <p className="text-xs text-ink-500">{client.tierName}</p>
                          </Card>
                        </Link>
                      )
                    }
                    const selectedId = selectedMembershipByClient[client.clientProfileId] ?? group[0].id
                    const selected = group.find(g => g.id === selectedId) ?? group[0]
                    return (
                      <Card key={client.clientProfileId}>
                        <div className="flex justify-between items-center gap-3 mb-2">
                          <p className="font-semibold text-ink-900">{client.clientFullName}</p>
                          <Link to={`/coach/clients/${client.clientProfileId}/profile`}
                            className="text-xs text-teal-700 font-semibold flex-shrink-0">
                            View profile →
                          </Link>
                        </div>
                        <select value={selectedId}
                          onChange={e => setSelectedMembershipByClient(prev => ({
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
                        <p className="text-xs text-ink-500">
                          expired {new Date(selected.expiresAt).toLocaleDateString(undefined, {
                            month: 'short', day: 'numeric', year: 'numeric',
                          })}
                        </p>
                      </Card>
                    )
                  })}
                </div>
              </>
            )}
          </div>
        )}
        </SectionBody>
      </div>
    </div>
  )
}
