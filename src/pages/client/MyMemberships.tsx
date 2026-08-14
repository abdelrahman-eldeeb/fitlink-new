import { useEffect, useState } from 'react'
import { Wallet } from 'lucide-react'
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
import { membershipsApi } from '../../api/memberships'
import { disputesApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { ClientMembershipResponse, DisputeResponse } from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function ClientMyMemberships() {
  const { profileId, user } = useAuth()
  const [memberships, setMemberships] = useState<ClientMembershipResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [disputes, setDisputes] = useState<Record<number, DisputeResponse>>({})
  const [disputeMembershipId, setDisputeMembershipId] = useState<number | null>(null)
  const {
    myRatings, busyKey, loadError: ratingsError, reload: reloadRatings, rateMembership,
  } = useMyRatings(profileId)
  const { showToast } = useToast()

  useEffect(() => {
    if (!profileId) return
    membershipsApi.listForClient(profileId).then(setMemberships)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load your memberships.'))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  /* Which memberships already carry a report — a dispute is one per
     membership, same as a class registration. */
  useEffect(() => {
    if (memberships.length === 0) return
    Promise.allSettled(
      memberships.map(m => disputesApi.getByClientMembershipId(m.id).then(d => ({ id: m.id, d })))
    ).then(rs => {
      const map: Record<number, DisputeResponse> = {}
      rs.forEach(r => { if (r.status === 'fulfilled') map[r.value.id] = r.value.d })
      setDisputes(map)
    })
  }, [memberships])

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeMembershipId === null) return
    const id = disputeMembershipId
    setDisputeMembershipId(null)
    try {
      await disputesApi.raise({ clientMembershipId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported')
      setReloadKey(k => k + 1)
    } catch { showToast('Could not submit issue.', 'error') }
  }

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
          <EmptyState icon={<Wallet className="w-6 h-6 text-brand" />} title="No memberships yet"
            description="Buy a membership tier from a gym's profile."
            action={{ label: 'Browse gyms', to: '/client/explore' }} />
        ) : (
          <div className="space-y-3">
            {activeMemberships.map(m => {
              const expired = new Date(m.expiresAt) < new Date()
              const rated = myRatings.membershipStars[m.id] ?? null
              return (
                <Card key={m.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{m.tierName}</p>
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                      expired ? 'bg-ink-100 text-ink-500' : 'bg-surface-tint-2 text-brand'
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
                  {/* Only once it has run out — the server refuses to rate a
                      membership the client is still using. This list is already
                      CONFIRMED-only, so payment needs no second check. */}
                  {(rated != null || expired) && (
                    <CardRating
                      stars={rated}
                      busy={busyKey === `rate-membership-${m.id}`}
                      onRate={async (n, review, report) => {
                        if (await rateMembership(m.id, n, review) && report) setDisputeMembershipId(m.id)
                      }}
                      canReport
                      reported={!!disputes[m.id]}
                      onReport={() => setDisputeMembershipId(m.id)}
                      prompt="Rate this membership"
                      unavailable={!!ratingsError}
                      onRetry={reloadRatings}
                    />
                  )}
                  {disputes[m.id]?.resolvedAt && (
                    <p className={`text-xs font-semibold mt-1.5 ${
                      disputes[m.id].refundIssued ? 'text-brand' : 'text-amber-700'
                    }`}>
                      Admin: {disputes[m.id].refundIssued ? 'Refund issued' : 'No refund'}
                    </p>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>

      <PromptModal open={disputeMembershipId !== null} title="Report a membership problem"
        label="What went wrong with this membership?"
        onCancel={() => setDisputeMembershipId(null)}
        onConfirm={handleRaiseDispute} />
    </div>
  )
}
