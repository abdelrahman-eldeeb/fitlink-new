import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { Badge, statusTone } from '../../components/Badge'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import type { CoachApplicationResponse, GymPositionResponse, Specialty } from '../../types'

export function GymPositions() {
  const { profileId } = useAuth()
  const [positions, setPositions] = useState<GymPositionResponse[]>([])
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [applicationsByPosition, setApplicationsByPosition] = useState<Record<number, CoachApplicationResponse[]>>({})
  const [expandedId, setExpandedId] = useState<number | null>(null)

  const [title, setTitle] = useState('')
  const [specialtyId, setSpecialtyId] = useState<number | ''>('')
  const [description, setDescription] = useState('')
  const [requiredCount, setRequiredCount] = useState('1')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  function load() {
    if (!profileId) return
    gymsApi.listPositionsForGym(profileId).then(setPositions)
  }
  useEffect(load, [profileId])
  useEffect(() => {
    specialtiesApi.listActive().then(setSpecialties)
  }, [])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSubmitting(true)
    setError(null)
    try {
      await gymsApi.createPosition(profileId, {
        title,
        specialtyId: specialtyId ? Number(specialtyId) : null,
        description: description || null,
        requiredCount: Number(requiredCount) || 1,
      })
      setTitle('')
      setDescription('')
      setRequiredCount('1')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create position.')
    } finally {
      setSubmitting(false)
    }
  }

  async function expand(positionId: number) {
    if (expandedId === positionId) {
      setExpandedId(null)
      return
    }
    setExpandedId(positionId)
    const apps = await gymsApi.listApplicationsForPosition(positionId)
    setApplicationsByPosition((prev) => ({ ...prev, [positionId]: apps }))
  }

  async function review(applicationId: number, decision: 'ACCEPTED' | 'REJECTED', positionId: number) {
    await gymsApi.reviewApplication(applicationId, { decision })
    // Re-fetch both the position (acceptedCount/status may have changed)
    // and its application list (rejected/auto-purged ones disappear).
    load()
    const apps = await gymsApi.listApplicationsForPosition(positionId)
    setApplicationsByPosition((prev) => ({ ...prev, [positionId]: apps }))
  }

  return (
    <div>
      <TopHeader title="Hiring" subtitle="Post positions, review applications" showBack={false} />
      <div className="px-5 -mt-1 mb-3">
        <Link to="/gym/browse-coaches" className="text-sm text-teal-700 font-semibold">
          Browse coach profiles →
        </Link>
      </div>
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Post a position</p>
          <form onSubmit={handleCreate} className="space-y-3">
            <TextField label="Title" required value={title} onChange={(e) => setTitle(e.target.value)} placeholder="S&C Trainer" />
            <SelectField label="Specialty (optional)" value={specialtyId} onChange={(e) => setSpecialtyId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">Any specialty</option>
              {specialties.map((s) => (
                <option key={s.id} value={s.id}>{s.name}</option>
              ))}
            </SelectField>
            <TextField
              label="Coaches needed"
              type="number"
              min={1}
              value={requiredCount}
              onChange={(e) => setRequiredCount(e.target.value)}
            />
            <TextArea label="Description (optional)" value={description} onChange={(e) => setDescription(e.target.value)} />
            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Posting…' : 'Post Position'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Your positions</p>
          {positions.length === 0 ? (
            <EmptyState icon="🧑‍🏫" title="No positions posted yet" />
          ) : (
            <div className="space-y-2">
              {positions.map((p) => (
                <Card key={p.id}>
                  <div className="flex justify-between items-start cursor-pointer" onClick={() => expand(p.id)}>
                    <div>
                      <p className="font-semibold text-ink-900">{p.title}</p>
                      <p className="text-xs text-ink-500">{p.specialtyName ?? 'Any specialty'}</p>
                    </div>
                    <Badge tone={statusTone(p.status)}>
                      {p.status} · {p.acceptedCount}/{p.requiredCount}
                    </Badge>
                  </div>

                  <button onClick={() => expand(p.id)}
                    className="text-xs text-teal-700 font-semibold mt-2 inline-block">
                    {expandedId === p.id ? 'Hide applicants ↑' : 'View applicants →'}
                  </button>

                  {expandedId === p.id && (
                    <div className="mt-3 pt-3 border-t border-ink-100 space-y-2">
                      {(applicationsByPosition[p.id] ?? []).length === 0 ? (
                        <p className="text-xs text-ink-500">No applications yet.</p>
                      ) : (
                        applicationsByPosition[p.id].map((a) => (
                          <div key={a.id} className="py-2 border-b border-ink-100 last:border-0">
                            <div className="flex justify-between items-center">
                              <div>
                                <p className="text-sm font-medium text-ink-900">{a.coachFullName}</p>
                                {a.coachPhoneNumber && (
                                  <a href={`tel:${a.coachPhoneNumber}`}
                                    className="text-xs text-teal-700 font-medium">
                                    📞 {a.coachPhoneNumber}
                                  </a>
                                )}
                              </div>
                              {a.status === 'PENDING' ? (
                                <div className="flex gap-2">
                                  <button
                                    onClick={() => review(a.id, 'ACCEPTED', p.id)}
                                    className="text-xs font-semibold text-teal-700"
                                  >
                                    Accept
                                  </button>
                                  <button
                                    onClick={() => review(a.id, 'REJECTED', p.id)}
                                    className="text-xs font-semibold text-red-600"
                                  >
                                    Reject
                                  </button>
                                </div>
                              ) : (
                                <Badge tone={statusTone(a.status)}>{a.status}</Badge>
                              )}
                            </div>
                            <Link to={`/gym/coaches/${a.coachProfileId}`}
                              className="text-xs text-ink-500 font-medium mt-1 inline-block">
                              View profile →
                            </Link>
                          </div>
                        ))
                      )}
                    </div>
                  )}
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
