import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Clock, Flag } from 'lucide-react'
import { useFormat } from '../../lib/format'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge } from '../../components/Badge'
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
  const { user } = useAuth()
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
                <p className="text-[11px] font-semibold uppercase tracking-wide text-ink-400 mb-2">
                  {t('client.reports.awaiting')}
                </p>
                <div className="space-y-3">
                  {open.map(d => (
                    <Card key={d.id}>
                      <div className="flex justify-between items-start gap-2">
                        <p className="font-semibold text-ink-900">{subject(d)}</p>
                        <Badge tone="amber">{t('client.reports.status.open')}</Badge>
                      </div>
                      <p className="text-sm text-ink-600 mt-1">{d.reason}</p>
                      <p className="text-xs text-ink-500 mt-2 inline-flex items-center gap-1.5">
                        <Clock className="w-3.5 h-3.5 flex-shrink-0 text-ink-400" />
                        {t('client.reports.awaitingHint')}
                      </p>
                    </Card>
                  ))}
                </div>
              </div>
            )}

            {answered.length > 0 && (
              <div>
                <p className="text-[11px] font-semibold uppercase tracking-wide text-ink-400 mb-2">
                  {t('client.reports.answered')}
                </p>
                <div className="space-y-3">
                  {answered.map(d => (
                    <Card key={d.id}>
                      <div className="flex justify-between items-start gap-2">
                        <p className="font-semibold text-ink-900">{subject(d)}</p>
                        <Badge tone="teal">{t('client.reports.status.resolved')}</Badge>
                      </div>
                      <p className="text-sm text-ink-600 mt-1">{d.reason}</p>

                      <div className="mt-2 pt-2 border-t border-ink-100">
                        <p className="text-xs font-semibold text-ink-700">
                          {t('client.reports.response')}
                        </p>
                        <p className="text-sm text-ink-600 mt-0.5">
                          {d.resolutionNotes?.trim() || t('client.reports.noNotes')}
                        </p>
                        {/* Refunds land as credit rather than money moving back
                            to a card, so point at where it actually is. */}
                        {d.refundIssued && (
                          <p className="text-xs text-brand font-semibold mt-1.5">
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
                        {d.resolvedAt && (
                          <p className="text-[11px] text-ink-400 mt-1.5">
                            {fmt.date(d.resolvedAt, { month: 'short', day: 'numeric' })}
                          </p>
                        )}
                      </div>
                    </Card>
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
