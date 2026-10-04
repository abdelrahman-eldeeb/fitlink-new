import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { CalendarClock, ClipboardList, Dumbbell, MessageSquare, Receipt } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { PhotoCard, PhotoAction, StatusPill, InfoLine } from '../../components/PhotoCard'
import { useProviderImages } from '../../hooks/useProviderImages'
import { RefundIssuedText } from '../../components/RefundIssuedText'
import { CardRating } from '../../components/CardRating'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { PromptModal } from '../../components/PromptModal'
import { PackageRequestActions } from '../../components/PackageRequestActions'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { PackageUsagePanel } from '../../components/PackageUsagePanel'
import { useMyRatings } from '../../hooks/useMyRatings'
import { packageHasEnded } from '../../lib/rating'
import { packagesApi } from '../../api/packages'
import { bookingsApi } from '../../api/bookings'
import { disputesApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import { conversationsApi } from '../../api/conversations'
import type { BookingResponse, ClientPackageResponse, DisputeResponse } from '../../types'
import { deliveryLabelKey } from '../../lib/packageDelivery'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

/** `embedded`: drawn as a tab of My bundles, which owns the header. */
export function ClientMyPackages({ embedded = false }: { embedded?: boolean } = {}) {
  const { t } = useTranslation()
  const fmt = useFormat()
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
  const navigate = useNavigate()
  const [openingChat, setOpeningChat] = useState<number | null>(null)
  const { coachPhoto, loadCoaches } = useProviderImages()

  // Each card leads with its coach's own photo.
  useEffect(() => { void loadCoaches(packages.map(p => p.coachProfileId)) }, [packages, loadCoaches])

  /* The conversation about this package, created on first use by the server —
     which also decides whether the package is still live enough for one. */
  async function messageCoach(clientPackageId: number) {
    setOpeningChat(clientPackageId)
    try {
      const conversation = await conversationsApi.openForPackage(clientPackageId)
      navigate(`/client/messages/${conversation.id}`)
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('messages.openFailed'), 'error')
    } finally {
      setOpeningChat(null)
    }
  }

  useEffect(() => {
    if (!profileId) return
    packagesApi.listForClient(profileId).then(setPackages)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('client.packages.loadFailed')))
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
      await disputesApi.raise({ clientPackageId: id, reason })
      showToast(t('rating.issueReported'))
      setReloadKey(k => k + 1)
    } catch { showToast(t('client.packages.issueFailed'), 'error') }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      {!embedded && <TopHeader title={t('client.profile.myPackages.title')} />}
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  // REJECTED purchases were voided — they never became packages at all.
  const activePackages = packages.filter(p => p.paymentConfirmationStatus === 'CONFIRMED')

  return (
    <div>
      {!embedded && <TopHeader title={t('client.profile.myPackages.title')} />}
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">
        {activePackages.length === 0 ? (
          <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title={t('client.packages.empty')}
            description={t('client.packages.emptyHint')}
            action={{ label: t('client.home.findCoach'), to: '/client/explore' }} />
        ) : (
          <div className="space-y-4">
            {activePackages.map(p => {
              const expired = p.expiresAt != null && new Date(p.expiresAt) < new Date()
              const exhausted = p.sessionsRemaining != null && p.sessionsRemaining <= 0
              const rated = myRatings.packageStars[p.id] ?? null
              return (
                <PhotoCard key={p.id} name={p.coachName} image={coachPhoto[p.coachProfileId]}
                  title={p.packageName} to={`/client/coach/${p.coachProfileId}`}
                  fallbackIcon={<Dumbbell className="w-8 h-8" />}
                  subtitle={<>
                    {t('client.packages.withCoach', { name: p.coachName })}
                    {' · '}
                    {t(deliveryLabelKey(p.deliveryMode, p.isOnline))}
                  </>}
                  pill={<StatusPill tone={expired || exhausted ? 'expired' : 'active'} onPhoto>
                    {t(expired ? 'client.packages.expired' : exhausted ? 'client.packages.usedUp' : 'client.packages.active')}
                  </StatusPill>}
                  actions={!expired && !exhausted && !p.coachAssignmentPending ? (
                    <PhotoAction label={t('messages.messageCoach', { name: p.coachName })}
                      disabled={openingChat === p.id} onClick={() => { void messageCoach(p.id) }}>
                      <MessageSquare className="w-5 h-5" />
                    </PhotoAction>
                  ) : undefined}>
                  {/* Sessions left is the figure this card is for: set large. */}
                  {p.packageType === 'SESSION_COUNT' && (
                    <p className="flex items-baseline gap-2 pt-1">
                      <span className="text-num-xl text-ink-900 tabular-nums"><bdi>{p.sessionsRemaining ?? 0}</bdi></span>
                      <span className="text-sm font-medium text-ink-500">{t('client.packages.leftToBook')}</span>
                    </p>
                  )}
                  <InfoLine icon={CalendarClock}>
                    <span className="font-medium text-ink-900">
                      {p.packageType === 'SESSION_COUNT'
                        ? (p.expiresAt
                          ? t('client.packages.accessUntil', { date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric', year: 'numeric' }) })
                          : t('client.packages.sessionsRemaining', { count: p.sessionsRemaining ?? 0 }))
                        : p.expiresAt
                          ? t('client.packages.accessUntil', {
                              date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                            })
                          : t('client.packages.unlimited')}
                    </span>
                  </InfoLine>
                  {p.packageType === 'SESSION_COUNT' && p.sessionsPurchased != null && (
                    <>
                      <div className="h-1.5 rounded-full bg-ink-100 overflow-hidden mt-1.5 mb-1" aria-hidden>
                        <div className="h-full rounded-full bg-brand-fill transition-[width] duration-500"
                          style={{ width: `${Math.min(100, ((p.sessionsUsed ?? 0) / Math.max(1, p.sessionsPurchased)) * 100)}%` }} />
                      </div>
                      <p className="text-xs text-ink-500">
                        {t('client.packages.usage.sessions', {
                          bought: p.sessionsPurchased, used: p.sessionsUsed ?? 0,
                          left: p.sessionsLeft ?? 0, held: p.sessionsReserved ?? 0,
                        })}
                      </p>
                    </>
                  )}
                  <InfoLine icon={Receipt}>
                    {t('client.packages.purchased', {
                      date: fmt.date(p.purchasedAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                      amount: fmt.egp(Number(p.pricePaid)),
                    })}
                  </InfoLine>
                  {profileId && <PackageUsagePanel clientProfileId={profileId} clientPackageId={p.id} />}
                  {/* Only while the package is still usable — asking for a plan
                      against one that has expired or run out would just bounce
                      off the same rules the server applies. */}
                  {!expired && !exhausted && !p.coachAssignmentPending && (
                    <PackageRequestActions pkg={p} onDone={() => setReloadKey(k => k + 1)} />
                  )}
                  {/* Messaging is the round button on the coach's photo above. */}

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
                      prompt={t('rating.ratePackage')}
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
                      {disputes[p.id].refundIssued
                        ? <RefundIssuedText dispute={disputes[p.id]} />
                        : t('dispute.noRefund')}
                    </p>
                  )}
                </PhotoCard>
              )
            })}
          </div>
        )}
      </div>

      <PromptModal open={disputePackageId !== null} title={t('client.packages.reportProblem')}
        label={t('client.packages.whatWentWrong')}
        onCancel={() => setDisputePackageId(null)}
        onConfirm={handleRaiseDispute} />
    </div>
  )
}
