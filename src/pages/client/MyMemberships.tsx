import { useEffect, useState } from 'react'
import { Wallet } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { membershipsApi } from '../../api/memberships'
import type { ClientMembershipResponse } from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function ClientMyMemberships() {
  const { profileId } = useAuth()
  const [memberships, setMemberships] = useState<ClientMembershipResponse[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!profileId) return
    membershipsApi.listForClient(profileId).then(setMemberships).finally(() => setLoading(false))
  }, [profileId])

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="My Memberships" showBack={false} />
      <div className="px-5 pb-8">
        {memberships.length === 0 ? (
          <EmptyState icon={<Wallet className="w-6 h-6 text-teal-600" />} title="No memberships yet"
            description="Buy a membership tier from a gym's profile." />
        ) : (
          <div className="space-y-3">
            {memberships.map(m => {
              const expired = new Date(m.expiresAt) < new Date()
              return (
                <Card key={m.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{m.tierName}</p>
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                      expired ? 'bg-ink-100 text-ink-500' : 'bg-teal-100 text-teal-700'
                    }`}>
                      {expired ? 'Expired' : 'Active'}
                    </span>
                  </div>
                  <p className="text-sm text-ink-500">{m.gymName}</p>
                  <p className="text-sm font-medium text-ink-900 mt-2">
                    {expired ? 'Expired' : 'Access until'} {new Date(m.expiresAt).toLocaleDateString(undefined, {
                      month: 'short', day: 'numeric', year: 'numeric',
                    })}
                  </p>
                  <p className="text-xs text-ink-400 mt-1">
                    Purchased {new Date(m.purchasedAt).toLocaleDateString(undefined, {
                      month: 'short', day: 'numeric', year: 'numeric',
                    })} · {formatEGP(m.pricePaid)}
                  </p>
                </Card>
              )
            })}
          </div>
        )}
      </div>
    </div>
  )
}
