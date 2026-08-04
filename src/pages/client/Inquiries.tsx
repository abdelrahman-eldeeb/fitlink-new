import { useEffect, useState } from 'react'
import { Mail } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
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
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load your inquiries.'))
      .finally(() => setLoading(false))
  }

  useEffect(load, [profileId])

  async function respond(id: number, decision: 'ACCEPTED' | 'DECLINED') {
    setBusyId(id)
    setError(null)
    try {
      await inquiriesApi.respond(id, decision)
      showToast('Response sent')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not respond.')
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Coach Inquiries" subtitle="Coaches interested in working with you" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Coach Inquiries" subtitle="Coaches interested in working with you" />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); load() }} />}
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {inquiries.length === 0 ? (
          <EmptyState icon={<Mail className="w-6 h-6 text-teal-600" />} title="No inquiries yet"
            description="Coaches can reach out to you directly to introduce their services."
            action={{ label: 'Find a coach', to: '/client/explore' }} />
        ) : (
          <div className="space-y-3 mt-3">
            {inquiries.map(inq => (
              <Card key={inq.id}>
                <div className="flex justify-between items-start mb-2">
                  <div>
                    <p className="font-semibold text-ink-900">{inq.coachName}</p>
                    <Link to={`/client/coach/${inq.coachProfileId}`} className="text-xs text-ink-500 font-medium underline">
                      View coach profile →
                    </Link>
                    <p className="text-xs text-ink-500">{new Date(inq.sentAt).toLocaleDateString()}</p>
                  </div>
                  <Badge tone={statusTone(inq.status)}>{inq.status}</Badge>
                </div>
                {inq.message && <p className="text-sm text-ink-700 mb-3">"{inq.message}"</p>}
                {inq.status === 'PENDING' && (
                  <div className="flex gap-2">
                    <Button className="flex-1 h-11" disabled={busyId === inq.id} onClick={() => respond(inq.id, 'ACCEPTED')}>
                      Accept
                    </Button>
                    <Button variant="outline" className="flex-1 h-11" disabled={busyId === inq.id} onClick={() => respond(inq.id, 'DECLINED')}>
                      Decline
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
