import { useEffect, useState } from 'react'
import { Wallet } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { membershipsApi } from '../../api/memberships'
import { ApiError } from '../../api/client'
import type { ClientMembershipResponse } from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function ClientMyMemberships() {
  const { profileId } = useAuth()
  const [memberships, setMemberships] = useState<ClientMembershipResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!profileId) return
    membershipsApi.listForClient(profileId).then(setMemberships)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load your memberships.'))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="My Memberships" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  // REJECTED purchases were voided — they never became memberships at all.
  const awaitingConfirmation = memberships.filter(m => m.paymentConfirmationStatus === 'PENDING')
  const activeMemberships = memberships.filter(m => m.paymentConfirmationStatus === 'CONFIRMED')

  return (
    <div>
      <TopHeader title="My Memberships" />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">
        {/* A cash purchase isn't a membership yet — it only becomes one once the
            gym confirms the money arrived, so it's kept out of the list below
            rather than looking usable. */}
        {awaitingConfirmation.length > 0 && (
          <div className="mb-4">
            <p className="font-semibold text-ink-900 mb-2">Awaiting confirmation</p>
            <div className="space-y-2">
              {awaitingConfirmation.map(m => (
                <Card key={m.id} className="border-amber-200 bg-amber-50">
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{m.tierName}</p>
                    <span className="text-xs font-semibold px-2 py-0.5 rounded-pill bg-amber-100 text-amber-700">
                      Pending
                    </span>
                  </div>
                  <p className="text-sm text-ink-500">{m.gymName}</p>
                  <p className="text-xs text-ink-500 mt-2">
                    Pay {formatEGP(m.pricePaid)} in cash at {m.gymName}. The membership
                    activates once they confirm they've been paid.
                  </p>
                </Card>
              ))}
            </div>
          </div>
        )}

        {activeMemberships.length === 0 ? (
          <EmptyState icon={<Wallet className="w-6 h-6 text-teal-600" />} title="No memberships yet"
            description="Buy a membership tier from a gym's profile."
            action={{ label: 'Browse gyms', to: '/client/explore' }} />
        ) : (
          <div className="space-y-3">
            {activeMemberships.map(m => {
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
