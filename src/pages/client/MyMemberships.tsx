import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Building2, Hourglass, Receipt, Wallet } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { PhotoCard, StatusPill, InfoLine } from '../../components/PhotoCard'
import { useProviderImages } from '../../hooks/useProviderImages'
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

/** `embedded`: drawn as a tab of My bundles, which owns the header. */
export function ClientMyMemberships({ embedded = false }: { embedded?: boolean } = {}) {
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
  const { gymCover, loadGyms } = useProviderImages()

  useEffect(() => {
    if (!profileId) return
    membershipsApi.listForClient(profileId).then(setMemberships)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('client.memberships.loadFailed')))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  // Each card leads with its gym's own cover picture.
  useEffect(() => { void loadGyms(memberships.map(m => m.gymId)) }, [memberships, loadGyms])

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
      await disputesApi.raise({ clientMembershipId: id, reason })
      showToast(t('rating.issueReported'))
      setReloadKey(k => k + 1)
    } catch { showToast(t('client.packages.issueFailed'), 'error') }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      {!embedded && <TopHeader title={t('client.profile.myMemberships.title')} />}
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  // REJECTED purchases were voided — they never became memberships at all.
  const activeMemberships = memberships.filter(m => m.paymentConfirmationStatus === 'CONFIRMED')

  return (
    <div>
      {!embedded && <TopHeader title={t('client.profile.myMemberships.title')} />}
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">
        {activeMemberships.length === 0 ? (
          <EmptyState icon={<Wallet className="w-6 h-6 text-brand" />} title={t('client.memberships.empty')}
            description={t('client.memberships.emptyHint')}
            action={{ label: t('client.memberships.browseGyms'), to: '/client/explore' }} />
        ) : (
          <div className="space-y-4">
            {activeMemberships.map(m => {
              const expired = new Date(m.expiresAt) < new Date()
              const rated = myRatings.membershipStars[m.id] ?? null
              return (
                <PhotoCard key={m.id} name={m.gymName} image={gymCover[m.gymId]}
                  title={m.tierName} subtitle={m.gymName} to={`/client/gym/${m.gymId}`}
                  fallbackIcon={<Building2 className="w-8 h-8" />}
                  pill={<StatusPill tone={expired ? 'expired' : 'active'} onPhoto>
                    {t(expired ? 'client.packages.expired' : 'client.packages.active')}
                  </StatusPill>}>
                  <InfoLine icon={Hourglass}>
                    <span className="font-medium text-ink-900">
                      {t(expired ? 'client.packages.expired' : 'client.memberships.accessUntilLabel')} {fmt.date(m.expiresAt, {
                        month: 'short', day: 'numeric', year: 'numeric',
                      })}
                    </span>
                  </InfoLine>
                  <InfoLine icon={Receipt}>
                    {t('client.memberships.purchasedOn')} {fmt.date(m.purchasedAt, {
                      month: 'short', day: 'numeric', year: 'numeric',
                    })} · <bdi>{formatEGP(m.pricePaid)}</bdi>
                  </InfoLine>
                  {/* Only once it has run out — the server refuses to rate a
                      membership the client is still using. This list is already
                      CONFIRMED-only, so payment needs no second check. */}
                  {(rated != null || expired) && (
                    <div className="mt-1 pt-1 border-t border-ink-100">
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
                    </div>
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
                </PhotoCard>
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
