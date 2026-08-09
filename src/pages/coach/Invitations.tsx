import { useEffect, useState } from 'react'
import { Mail, Phone } from 'lucide-react'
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
import { invitationsApi, InvitationResponse } from '../../api/invitations'
import { ApiError } from '../../api/client'

/** `embedded` drops the page header when this renders inside Hiring. */
export function CoachInvitations({ embedded = false }: { embedded?: boolean } = {}) {
  const { profileId } = useAuth()
  const [invitations, setInvitations] = useState<InvitationResponse[]>([])
  const { showToast } = useToast()
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)

  function load() {
    if (!profileId) return
    invitationsApi.listForCoach(profileId).then(setInvitations)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load your invitations.'))
      .finally(() => setLoading(false))
  }

  useEffect(load, [profileId])

  async function respond(id: number, decision: 'ACCEPTED' | 'DECLINED') {
    setBusyId(id)
    setError(null)
    try {
      await invitationsApi.respond(id, decision)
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
      {!embedded && <TopHeader title="Gym Invitations" subtitle="Gyms interested in hiring you" />}
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      {!embedded && <TopHeader title="Gym Invitations" subtitle="Gyms interested in hiring you" />}
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); load() }} />}
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {invitations.length === 0 ? (
          <EmptyState icon={<Mail className="w-6 h-6 text-teal-600" />} title="No invitations yet"
            description="Gyms can invite you directly when you're listed as independent."
            action={{ label: 'Browse open positions', to: '/coach/hiring' }} />
        ) : (
          <div className="space-y-3 mt-3">
            {invitations.map(inv => (
              <Card key={inv.id}>
                <div className="flex justify-between items-start mb-2">
                  <div>
                    <p className="font-semibold text-ink-900">{inv.gymName}</p>
                    {inv.positionTitle && (
                      <p className="text-xs text-teal-700 font-medium">{inv.positionTitle}</p>
                    )}
                    <Link to={`/coach/gyms/${inv.gymId}`} className="text-xs text-ink-500 font-medium underline">
                      View gym profile →
                    </Link>
                    <p className="text-xs text-ink-500">{new Date(inv.sentAt).toLocaleDateString()}</p>
                  </div>
                  <Badge tone={statusTone(inv.status)}>{inv.status}</Badge>
                </div>
                {inv.message && <p className="text-sm text-ink-700 mb-3">"{inv.message}"</p>}
                <div className="bg-ink-50 rounded-xl p-3 mb-3 text-sm">
                  <p className="text-xs font-semibold text-ink-500 uppercase mb-1">Gym Contact</p>
                  {inv.contactEmail && (
                    <p className="text-ink-700 inline-flex items-center gap-1.5">
                      <Mail className="w-3.5 h-3.5" /> {inv.contactEmail}
                    </p>
                  )}
                  {inv.contactPhone && (
                    <p className="text-ink-700 inline-flex items-center gap-1.5">
                      <Phone className="w-3.5 h-3.5" /> {inv.contactPhone}
                    </p>
                  )}
                </div>
                {inv.status === 'PENDING' && (
                  <div className="flex gap-2">
                    <Button className="flex-1 h-11" disabled={busyId === inv.id} onClick={() => respond(inv.id, 'ACCEPTED')}>
                      Accept
                    </Button>
                    <Button variant="outline" className="flex-1 h-11" disabled={busyId === inv.id} onClick={() => respond(inv.id, 'DECLINED')}>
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
