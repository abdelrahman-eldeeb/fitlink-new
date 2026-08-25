import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Wallet } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { RefundIssuedText } from '../../components/RefundIssuedText'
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
  const { t } = useTranslation()
  const fmt = useFormat()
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
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('client.memberships.loadFailed')))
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
      showToast(t('rating.issueReported'))
      setReloadKey(k => k + 1)
    } catch { showToast(t('client.packages.issueFailed'), 'error') }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title={t('client.profile.myMemberships.title')} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  // REJECTED purchases were voided — they never became memberships at all.
  const awaitingConfirmation = memberships.filter(m => m.paymentConfirmationStatus === 'PENDING')
  const activeMemberships = memberships.filter(m => m.paymentConfirmationStatus === 'CONFIRMED')

  return (
    <div>
      <TopHeader title={t('client.profile.myMemberships.title')} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">
        {/* A cash purchase isn't a membership yet — it only becomes one once the
            gym confirms the money arrived, so it's kept out of the list below
            rather than looking usable. */}
        {awaitingConfirmation.length > 0 && (
          <div className="mb-4">
            <p className="font-semibold text-ink-900 mb-2">{t('client.packages.awaiting')}</p>
            <div className="space-y-2">
              {awaitingConfirmation.map(m => (
                <Card key={m.id} className="border-amber-200 bg-amber-50">
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{m.tierName}</p>
                    <span className="text-xs font-semibold px-2 py-0.5 rounded-pill bg-amber-100 text-amber-700">
                      {t('bookings.tab.pending')}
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
          <EmptyState icon={<Wallet className="w-6 h-6 text-brand" />} title={t('client.memberships.empty')}
            description={t('client.memberships.emptyHint')}
            action={{ label: t('client.memberships.browseGyms'), to: '/client/explore' }} />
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
                      {t(expired ? 'client.packages.expired' : 'client.packages.active')}
                    </span>
                  </div>
                  <p className="text-sm text-ink-500">{m.gymName}</p>
                  <p className="text-sm font-medium text-ink-900 mt-2">
                    {t(expired ? 'client.packages.expired' : 'client.memberships.accessUntilLabel')} {fmt.date(m.expiresAt, {
                      month: 'short', day: 'numeric', year: 'numeric',
                    })}
                  </p>
                  <p className="text-xs text-ink-400 mt-1">
                    {t('client.memberships.purchasedOn')} {fmt.date(m.purchasedAt, {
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
                      prompt={t('rating.rateMembership')}
                      unavailable={!!ratingsError}
                      onRetry={reloadRatings}
                    />
                  )}
                  {disputes[m.id]?.resolvedAt && (
                    <p className={`text-xs font-semibold mt-1.5 ${
                      disputes[m.id].refundIssued ? 'text-brand' : 'text-amber-700'
                    }`}>
                      {disputes[m.id].refundIssued
                        ? <RefundIssuedText dispute={disputes[m.id]} />
                        : t('dispute.noRefund')}
                    </p>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>

      <PromptModal open={disputeMembershipId !== null} title={t('client.memberships.reportProblem')}
        label={t('client.memberships.whatWentWrong')}
        onCancel={() => setDisputeMembershipId(null)}
        onConfirm={handleRaiseDispute} />
    </div>
  )
}
