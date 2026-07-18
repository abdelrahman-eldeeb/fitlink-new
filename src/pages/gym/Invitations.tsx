import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { useAuth } from '../../context/AuthContext'
import { invitationsApi, InvitationResponse } from '../../api/invitations'
import { coachesApi } from '../../api/coaches'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse } from '../../types'

export function GymInvitations() {
  const { profileId } = useAuth()
  const [sent, setSent] = useState<InvitationResponse[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [searchCity, setSearchCity] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [inviting, setInviting] = useState<CoachProfileResponse | null>(null)

  function load() {
    if (!profileId) return
    Promise.all([
      invitationsApi.listForGym(profileId),
    ]).then(([s]) => setSent(s)).finally(() => setLoading(false))
  }

  useEffect(load, [profileId])

  async function searchCoaches() {
    const result = await coachesApi.search({ search: searchCity || undefined })
    // Only show coaches NOT already affiliated with a gym
    setCoaches(result.filter(c => c.isIndependent))
  }

  async function handleSendInvitation(message: string) {
    if (!profileId || !inviting) return
    try {
      await invitationsApi.send(profileId, inviting.id, null, message)
      setInviting(null)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not send invitation.')
    }
  }

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="Invite Coaches" subtitle="Send invitations to independent coaches" />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-2">Search independent coaches</p>
          <div className="flex gap-2">
            <input
              value={searchCity}
              onChange={(e) => setSearchCity(e.target.value)}
              placeholder="City (e.g. Alexandria)"
              className="flex-1 h-11 px-4 rounded-pill border border-ink-300 text-sm outline-none"
            />
            <button onClick={searchCoaches} className="h-11 px-4 rounded-pill bg-teal-600 text-white text-sm font-semibold">
              Search
            </button>
          </div>
          {coaches.length > 0 && (
            <div className="space-y-2 mt-3">
              {coaches.map(c => (
                <div key={c.id} className="flex items-center justify-between p-3 rounded-xl border border-ink-100">
                  <div>
                    <p className="font-medium text-ink-900 text-sm">{c.fullName}</p>
                    <p className="text-xs text-ink-500">{c.specialtyNames.join(', ') || 'General'} · {c.city}</p>
                  </div>
                  <button
                    onClick={() => setInviting(c)}
                    className="text-xs font-semibold text-teal-700"
                  >
                    Invite
                  </button>
                </div>
              ))}
            </div>
          )}
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Sent invitations</p>
          {sent.length === 0 ? (
            <EmptyState icon="✉️" title="No invitations sent yet" />
          ) : (
            <div className="space-y-2">
              {sent.map(inv => (
                <Card key={inv.id} className="flex justify-between items-center">
                  <div>
                    <p className="text-sm font-medium text-ink-900">{inv.coachName}</p>
                    <p className="text-xs text-ink-500">{new Date(inv.sentAt).toLocaleDateString()}</p>
                  </div>
                  <Badge tone={statusTone(inv.status)}>{inv.status}</Badge>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>

      <PromptModal
        open={inviting !== null}
        title={`Invite ${inviting?.fullName}`}
        label="Message (introduce your gym and the opportunity)"
        onCancel={() => setInviting(null)}
        onConfirm={handleSendInvitation}
      />
    </div>
  )
}
