import { useEffect, useState } from 'react'
import { ClipboardList } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { CardRating } from '../../components/CardRating'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { useMyRatings } from '../../hooks/useMyRatings'
import { packageHasEnded } from '../../lib/rating'
import { packagesApi } from '../../api/packages'
import { bookingsApi } from '../../api/bookings'
import { disputesApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { BookingResponse, ClientPackageResponse, DisputeResponse } from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function ClientMyPackages() {
  const { profileId, user } = useAuth()
  const [packages, setPackages] = useState<ClientPackageResponse[]>([])
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [disputes, setDisputes] = useState<Record<number, DisputeResponse>>({})
  const [disputePackageId, setDisputePackageId] = useState<number | null>(null)
  const {
    myRatings, busyKey, loadError: ratingsError, reload: reloadRatings, ratePackage,
  } = useMyRatings(profileId)
  const { showToast } = useToast()

  useEffect(() => {
    if (!profileId) return
    packagesApi.listForClient(profileId).then(setPackages)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load your packages.'))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  /* A session-count package isn't finished the moment its counter hits zero —
     the last session may still be ahead of it. packageHasEnded needs the
     bookings to tell the difference, and rating one the server still considers
     live would just bounce. Kept off the loading path: the list renders without
     it, and the stars appear when it lands. */
  useEffect(() => {
    if (!profileId) return
    bookingsApi.listForClient(profileId).then(setBookings).catch(() => {})
  }, [profileId, reloadKey])

  /* Which packages already carry a report, so a card offers raising one only
     when there isn't one — a dispute is one per package, same as a booking. */
  useEffect(() => {
    if (packages.length === 0) return
    Promise.allSettled(
      packages.map(p => disputesApi.getByClientPackageId(p.id).then(d => ({ id: p.id, d })))
    ).then(rs => {
      const map: Record<number, DisputeResponse> = {}
      rs.forEach(r => { if (r.status === 'fulfilled') map[r.value.id] = r.value.d })
      setDisputes(map)
    })
  }, [packages])

  async function handleRaiseDispute(reason: string) {
    if (!user || disputePackageId === null) return
    const id = disputePackageId
    setDisputePackageId(null)
    try {
      await disputesApi.raise({ clientPackageId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported')
      setReloadKey(k => k + 1)
    } catch { showToast('Could not submit issue.', 'error') }
  }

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
          <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title="No packages yet"
            description="Buy a session bundle or time-based package from a coach's profile."
            action={{ label: 'Find a coach', to: '/client/explore' }} />
        ) : (
          <div className="space-y-3">
            {activePackages.map(p => {
              const expired = p.expiresAt != null && new Date(p.expiresAt) < new Date()
              const exhausted = p.sessionsRemaining != null && p.sessionsRemaining <= 0
              const rated = myRatings.packageStars[p.id] ?? null
              return (
                <Card key={p.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{p.packageName}</p>
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                      expired || exhausted ? 'bg-ink-100 text-ink-500' : 'bg-surface-tint-2 text-brand'
                    }`}>
                      {expired ? 'Expired' : exhausted ? 'Used up' : 'Active'}
                    </span>
                  </div>
                  <p className="text-sm text-ink-500">
                    with {p.coachName}
                    {' · '}
                    <span className={p.isOnline ? 'text-brand' : 'text-ink-500'}>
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
                  {(rated != null || packageHasEnded(p, bookings)) && (
                    <CardRating
                      stars={rated}
                      busy={busyKey === `rate-package-${p.id}`}
                      onRate={async (n, review, report) => {
                        if (await ratePackage(p.id, n, review) && report) setDisputePackageId(p.id)
                      }}
                      canReport
                      reported={!!disputes[p.id]}
                      onReport={() => setDisputePackageId(p.id)}
                      prompt="Rate this package"
                      unavailable={!!ratingsError}
                      onRetry={reloadRatings}
                    />
                  )}
                  {/* An admin's verdict, once they've reached one. Mirrors the
                      session and class cards; a refund lands in My Credit. */}
                  {disputes[p.id]?.resolvedAt && (
                    <p className={`text-xs font-semibold mt-1.5 ${
                      disputes[p.id].refundIssued ? 'text-brand' : 'text-amber-700'
                    }`}>
                      Admin: {disputes[p.id].refundIssued ? 'Refund issued' : 'No refund'}
                    </p>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>

      <PromptModal open={disputePackageId !== null} title="Report a package problem"
        label="What went wrong with this package?"
        onCancel={() => setDisputePackageId(null)}
        onConfirm={handleRaiseDispute} />
    </div>
  )
}
