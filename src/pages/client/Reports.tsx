import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Building2, Clock, Dumbbell, Flag } from 'lucide-react'
import { useFormat } from '../../lib/format'
import { TopHeader } from '../../components/TopHeader'
import { StatusPill } from '../../components/PhotoCard'
import { VenueImage } from '../../components/VenueImage'
import { useProviderImages } from '../../hooks/useProviderImages'
import { bookingsApi } from '../../api/bookings'
import { packagesApi } from '../../api/packages'
import { membershipsApi } from '../../api/memberships'
import { schedulesApi } from '../../api/schedules'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { disputesApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { DisputeResponse } from '../../types'

/**
 * What the client reported, and what came back.
 *
 * <p>These used to sit in My Bookings' Pending tab, alongside sessions that were
 * merely mid-flight. A report waits on an admin — often for days — so it needs
 * somewhere it can be watched rather than a tab the client only opens to check
 * tonight's session. Resolution still arrives as a notification; this is the
 * place to come back to afterwards.
 */
export function ClientReports() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user, profileId } = useAuth()
  const [reports, setReports] = useState<DisputeResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!user?.id) return
    setLoading(true)
    disputesApi.listForUser(user.id)
      .then(setReports)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('client.reports.loadFailed')))
      .finally(() => setLoading(false))
  }, [user?.id, reloadKey])

  /* Each report's picture: the coach's photo for a session or package, the
     gym's cover for a class or membership. A dispute carries only the id of
     what was reported, so the client's own lists say who that was — fetched
     only for the kinds of report that exist. */
  const { coachPhoto, gymCover, loadCoaches, loadGyms } = useProviderImages()
  const [coachOf, setCoachOf] = useState<Record<string, number>>({})
  const [gymOf, setGymOf] = useState<Record<string, number>>({})
  useEffect(() => {
    if (!profileId || reports.length === 0) return
    const has = (k: keyof DisputeResponse) => reports.some(r => r[k] != null)
    const coach: Record<string, number> = {}
    const gym: Record<string, number> = {}
    Promise.allSettled([
      has('bookingId') && bookingsApi.listForClient(profileId).then(l => l.forEach(b => { coach[`b${b.id}`] = b.coachProfileId })),
      has('clientPackageId') && packagesApi.listForClient(profileId).then(l => l.forEach(p => { coach[`p${p.id}`] = p.coachProfileId })),
      has('clientMembershipId') && membershipsApi.listForClient(profileId).then(l => l.forEach(m => { gym[`m${m.id}`] = m.gymId })),
      has('classRegistrationId') && schedulesApi.getClientRegistrations(profileId).then(l => l.forEach(r => { gym[`c${r.id}`] = r.gymId })),
    ]).then(() => {
      setCoachOf(coach); setGymOf(gym)
      void loadCoaches(Object.values(coach)); void loadGyms(Object.values(gym))
    })
  }, [profileId, reports, loadCoaches, loadGyms])

  function thumb(d: DisputeResponse) {
    const coachId = d.bookingId ? coachOf[`b${d.bookingId}`] : d.clientPackageId ? coachOf[`p${d.clientPackageId}`] : undefined
    const gymId = d.clientMembershipId ? gymOf[`m${d.clientMembershipId}`] : d.classRegistrationId ? gymOf[`c${d.classRegistrationId}`] : undefined
    const isGym = !!(d.clientMembershipId || d.classRegistrationId)
    return (
      <VenueImage name={(isGym ? d.gymName : d.coachName) ?? '?'} aspect="1/1" rounded="rounded-2xl" className="w-[68px] h-[68px] shrink-0 self-start"
        image={coachId != null ? coachPhoto[coachId] : gymId != null ? gymCover[gymId] : null}
        fallbackIcon={isGym ? <Building2 className="w-6 h-6" /> : <Dumbbell className="w-6 h-6" />} />
    )
  }

  /** What was reported. Exactly one of the four target ids is set, and each
   *  reads differently to the client — a session has a coach, a class a gym. */
  function subject(d: DisputeResponse) {
    if (d.bookingId) return t('client.reports.subject.session', { name: d.coachName ?? '' })
    if (d.classRegistrationId) return t('client.reports.subject.class', { name: d.gymName ?? '' })
    if (d.clientPackageId) return t('client.reports.subject.package', { name: d.coachName ?? '' })
    if (d.clientMembershipId) return t('client.reports.subject.membership', { name: d.gymName ?? '' })
    return t('client.reports.subject.other')
  }

  if (loading) return (
    <div>
      <TopHeader title={t('client.reports.title')} />
      <div className="px-5 pt-1"><SkeletonList rows={3} /></div>
    </div>
  )

  const open = reports.filter(d => !d.resolvedAt)
  const answered = reports.filter(d => !!d.resolvedAt)

  return (
    <div>
      <TopHeader title={t('client.reports.title')} subtitle={t('client.reports.subtitle')} />
      {loadError && (
        <ErrorBanner message={loadError}
          onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />
      )}

      <div className="px-5 pb-8">
        {reports.length === 0 ? (
          <EmptyState icon={<Flag className="w-6 h-6 text-brand" />}
            title={t('client.reports.empty')}
            description={t('client.reports.emptyHint')} />
        ) : (
          <div className="space-y-5">
            {open.length > 0 && (
              <div>
                <p className="text-sm font-bold text-ink-900 mb-2.5">
                  {t('client.reports.awaiting')}
                </p>
                <div className="space-y-3">
                  {open.map(d => (
                    <article key={d.id} className="flex gap-3.5 rounded-[22px] bg-surface shadow-card border border-ink-100 p-3.5 fl-fade-in">
                      {thumb(d)}
                      <div className="flex-1 min-w-0">
                        <div className="flex justify-between items-start gap-2">
                          <p className="font-semibold text-ink-900 leading-snug">{subject(d)}</p>
                          <StatusPill tone="open">{t('client.reports.status.open')}</StatusPill>
                        </div>
                        <p dir="auto" className="text-sm text-ink-700 mt-1 text-start">{d.reason}</p>
                        <p className="text-xs text-ink-500 mt-2 flex items-start gap-1.5">
                          <Clock className="w-3.5 h-3.5 mt-px shrink-0" aria-hidden />
                          {t('client.reports.awaitingHint')}
                        </p>
                      </div>
                    </article>
                  ))}
                </div>
              </div>
            )}

            {answered.length > 0 && (
              <div>
                <p className="text-sm font-bold text-ink-900 mb-2.5">
                  {t('client.reports.answered')}
                </p>
                <div className="space-y-3">
                  {answered.map(d => (
                    <article key={d.id} className="flex gap-3.5 rounded-[22px] bg-surface shadow-card border border-ink-100 p-3.5 fl-fade-in">
                      {thumb(d)}
                      <div className="flex-1 min-w-0">
                        <div className="flex justify-between items-start gap-2">
                          <p className="font-semibold text-ink-900 leading-snug">{subject(d)}</p>
                          <StatusPill tone="resolved">{t('client.reports.status.resolved')}</StatusPill>
                        </div>
                        <p dir="auto" className="text-sm text-ink-700 mt-1 text-start">{d.reason}</p>

                        <div className="mt-2.5 rounded-xl bg-surface-tint-1 px-3 py-2.5">
                          <p className="text-xs font-semibold text-brand">{t('client.reports.response')}</p>
                          <p dir="auto" className="text-sm text-ink-900 mt-0.5 text-start">
                            {d.resolutionNotes?.trim() || t('client.reports.noNotes')}
                          </p>
                          {/* Refunds land as credit rather than money moving back
                              to a card, so point at where it actually is. */}
                          {d.refundIssued && (
                            <p className="text-xs text-brand font-semibold mt-1">
                              {/* The amount matters now that a refund can be
                                  partial — a bare "approved" reads as all of it. */}
                              {d.refundAmount != null
                                ? t(d.redeemed
                                    ? 'client.reports.refundRedeemedAmount'
                                    : 'client.reports.refundAvailableAmount',
                                  { amount: fmt.egp(d.refundAmount) })
                                : t(d.redeemed
                                    ? 'client.reports.refundRedeemed'
                                    : 'client.reports.refundAvailable')}
                            </p>
                          )}
                        </div>
                        {d.resolvedAt && (
                          <p className="text-[11px] text-ink-500 mt-1.5">
                            {fmt.date(d.resolvedAt, { month: 'short', day: 'numeric', year: 'numeric' })}
                          </p>
                        )}
                      </div>
                    </article>
                  ))}
                </div>
              </div>
            )}
          </div>
        )}
      </div>
    </div>
  )
}
