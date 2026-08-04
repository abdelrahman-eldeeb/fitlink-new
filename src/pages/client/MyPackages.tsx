import { useEffect, useState } from 'react'
import { ClipboardList } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { ApiError } from '../../api/client'
import type { ClientPackageResponse } from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function ClientMyPackages() {
  const { profileId } = useAuth()
  const [packages, setPackages] = useState<ClientPackageResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!profileId) return
    packagesApi.listForClient(profileId).then(setPackages)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load your packages.'))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="My Packages" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  // REJECTED purchases were voided — they never became packages at all.
  const awaitingConfirmation = packages.filter(p => p.paymentConfirmationStatus === 'PENDING')
  const activePackages = packages.filter(p => p.paymentConfirmationStatus === 'CONFIRMED')

  return (
    <div>
      <TopHeader title="My Packages" />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">
        {/* A cash purchase isn't a package yet — it only becomes one once the
            coach or gym confirms the money arrived, so it's kept out of the
            list below rather than looking usable. */}
        {awaitingConfirmation.length > 0 && (
          <div className="mb-4">
            <p className="font-semibold text-ink-900 mb-2">Awaiting confirmation</p>
            <div className="space-y-2">
              {awaitingConfirmation.map(p => (
                <Card key={p.id} className="border-amber-200 bg-amber-50">
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{p.packageName}</p>
                    <span className="text-xs font-semibold px-2 py-0.5 rounded-pill bg-amber-100 text-amber-700">
                      Pending
                    </span>
                  </div>
                  <p className="text-sm text-ink-500">with {p.coachName}</p>
                  <p className="text-xs text-ink-500 mt-2">
                    Pay {formatEGP(p.pricePaid)} in cash to {p.coachName}. The package activates
                    once they confirm they've been paid.
                  </p>
                </Card>
              ))}
            </div>
          </div>
        )}

        {activePackages.length === 0 ? (
          <EmptyState icon={<ClipboardList className="w-6 h-6 text-teal-600" />} title="No packages yet"
            description="Buy a session bundle or time-based package from a coach's profile."
            action={{ label: 'Find a coach', to: '/client/explore' }} />
        ) : (
          <div className="space-y-3">
            {activePackages.map(p => {
              const expired = p.expiresAt != null && new Date(p.expiresAt) < new Date()
              const exhausted = p.sessionsRemaining != null && p.sessionsRemaining <= 0
              return (
                <Card key={p.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{p.packageName}</p>
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                      expired || exhausted ? 'bg-ink-100 text-ink-500' : 'bg-teal-100 text-teal-700'
                    }`}>
                      {expired ? 'Expired' : exhausted ? 'Used up' : 'Active'}
                    </span>
                  </div>
                  <p className="text-sm text-ink-500">
                    with {p.coachName}
                    {' · '}
                    <span className={p.isOnline ? 'text-teal-600' : 'text-ink-500'}>
                      {p.isOnline ? 'Online' : 'In-person'}
                    </span>
                  </p>
                  <p className="text-sm font-medium text-ink-900 mt-2">
                    {p.packageType === 'SESSION_COUNT'
                      ? `${p.sessionsRemaining} session${p.sessionsRemaining !== 1 ? 's' : ''} remaining`
                      : p.expiresAt
                        ? `Access until ${new Date(p.expiresAt).toLocaleDateString(undefined, {
                            month: 'short', day: 'numeric', year: 'numeric',
                          })}`
                        : 'Unlimited access'}
                  </p>
                  <p className="text-xs text-ink-400 mt-1">
                    Purchased {new Date(p.purchasedAt).toLocaleDateString(undefined, {
                      month: 'short', day: 'numeric', year: 'numeric',
                    })} · {formatEGP(p.pricePaid)}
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
