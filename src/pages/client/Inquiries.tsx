import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Mail } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { StatusBadge } from '../../components/Badge'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { inquiriesApi, InquiryResponse } from '../../api/inquiries'
import { ApiError } from '../../api/client'

/** Client-side "coach inquiries" — mirrors CoachInvitations, but for
 *  coaches reaching out to a client instead of gyms reaching out to a coach. */
export function ClientInquiries() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [inquiries, setInquiries] = useState<InquiryResponse[]>([])
  const { showToast } = useToast()
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)

  function load() {
    if (!profileId) return
    inquiriesApi.listForClient(profileId).then(setInquiries)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('client.inquiries.loadFailed')))
      .finally(() => setLoading(false))
  }

  useEffect(load, [profileId])

  async function respond(id: number, decision: 'ACCEPTED' | 'DECLINED') {
    setBusyId(id)
    setError(null)
    try {
      await inquiriesApi.respond(id, decision)
      showToast(t('client.inquiries.responseSent'))
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('client.inquiries.respondFailed'))
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title={t('client.inquiries.title')} subtitle={t('client.inquiries.subtitle')} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title={t('client.inquiries.title')} subtitle={t('client.inquiries.subtitle')} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); load() }} />}
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {inquiries.length === 0 ? (
          <EmptyState icon={<Mail className="w-6 h-6 text-brand" />} title={t('client.inquiries.empty')}
            description={t('client.inquiries.emptyHint')}
            action={{ label: t('client.home.findCoach'), to: '/client/explore' }} />
        ) : (
          <div className="space-y-3 mt-3">
            {inquiries.map(inq => (
              <Card key={inq.id}>
                <div className="flex justify-between items-start mb-2">
                  <div>
                    <p className="font-semibold text-ink-900">{inq.coachName}</p>
                    <Link to={`/client/coach/${inq.coachProfileId}`} className="inline-block py-1 text-xs text-ink-500 font-medium underline">
                      {t('client.myBookings.viewCoachProfile')}
                    </Link>
                    <p className="text-xs text-ink-500">{fmt.date(inq.sentAt)}</p>
                  </div>
                  <StatusBadge status={inq.status} />
                </div>
                {inq.message && <p className="text-sm text-ink-700 mb-3">"{inq.message}"</p>}
                {inq.status === 'PENDING' && (
                  <div className="flex gap-2">
                    <Button className="flex-1 h-11" disabled={busyId === inq.id} onClick={() => respond(inq.id, 'ACCEPTED')}>
                      {t('client.inquiries.accept')}
                    </Button>
                    <Button variant="outline" className="flex-1 h-11" disabled={busyId === inq.id} onClick={() => respond(inq.id, 'DECLINED')}>
                      {t('client.inquiries.decline')}
                    </Button>
                  </div>
                )}
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
