import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Briefcase, Phone } from 'lucide-react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { Badge, statusTone, StatusBadge } from '../../components/Badge'
import { PromptModal } from '../../components/PromptModal'
import { ConfirmModal } from '../../components/ConfirmModal'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { specialtiesApi } from '../../api/specialties'
import { coachesApi } from '../../api/coaches'
import { invitationsApi, InvitationResponse } from '../../api/invitations'
import { ApiError } from '../../api/client'
import type { CoachApplicationResponse, CoachProfileResponse, GymPositionResponse, Specialty } from '../../types'

/** `embedded` drops the page header and the browse link when this renders
 *  inside the Coaches tabs, which already carry both. */
export function GymPositions({ embedded = false }: { embedded?: boolean } = {}) {
  const { t } = useTranslation()
  const { profileId } = useAuth()
  const [positions, setPositions] = useState<GymPositionResponse[]>([])
  const { showToast } = useToast()
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [applicationsByPosition, setApplicationsByPosition] = useState<Record<number, CoachApplicationResponse[]>>({})
  const [expandedId, setExpandedId] = useState<number | null>(null)
  const [invitations, setInvitations] = useState<InvitationResponse[]>([])

  const [title, setTitle] = useState('')
  const [specialtyId, setSpecialtyId] = useState<number | ''>('')
  const [description, setDescription] = useState('')
  const [requiredCount, setRequiredCount] = useState('1')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  // Controlled so the empty state below can open the form that fills it.
  const [postOpen, setPostOpen] = useState(false)

  // Per-position "browse coaches to invite" panel
  const [invitingForPosition, setInvitingForPosition] = useState<number | null>(null)
  const [coachSearch, setCoachSearch] = useState('')
  const [coachSpecialtyId, setCoachSpecialtyId] = useState<number | ''>('')
  const [coachResults, setCoachResults] = useState<CoachProfileResponse[]>([])
  const [searchingCoaches, setSearchingCoaches] = useState(false)
  const [invitingCoach, setInvitingCoach] = useState<{ coach: CoachProfileResponse; positionId: number } | null>(null)

  // Closing is one-way and takes the posting off this list for good, so it
  // goes through a confirmation rather than firing on the first click.
  const [closingPosition, setClosingPosition] = useState<GymPositionResponse | null>(null)
  const [closing, setClosing] = useState(false)

  function load() {
    if (!profileId) return
    gymsApi.listPositionsForGym(profileId).then(setPositions)
    invitationsApi.listForGym(profileId).then(setInvitations)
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
      showToast(t('gym.positions.posted'))
      setTitle('')
      setDescription('')
      setRequiredCount('1')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.positions.createFailed'))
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
    setInvitingForPosition(null)
    const apps = await gymsApi.listApplicationsForPosition(positionId)
    setApplicationsByPosition((prev) => ({ ...prev, [positionId]: apps }))
  }

  async function handleClosePosition() {
    if (!closingPosition) return
    setClosing(true)
    try {
      await gymsApi.closePosition(closingPosition.id)
      showToast(t('gym.positions.closed'))
      setClosingPosition(null)
      // The backend stops listing closed positions, so this one drops out.
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.positions.closeFailed'))
    } finally {
      setClosing(false)
    }
  }

  async function review(applicationId: number, decision: 'ACCEPTED' | 'REJECTED', positionId: number) {
    await gymsApi.reviewApplication(applicationId, { decision })
    showToast(t('gym.positions.reviewed'))
    // Re-fetch both the position (acceptedCount/status may have changed)
    // and its application list (rejected/auto-purged ones disappear).
    load()
    const apps = await gymsApi.listApplicationsForPosition(positionId)
    setApplicationsByPosition((prev) => ({ ...prev, [positionId]: apps }))
  }

  function toggleInvitePanel(positionId: number) {
    if (invitingForPosition === positionId) {
      setInvitingForPosition(null)
      return
    }
    setInvitingForPosition(positionId)
    setExpandedId(null)
    setCoachSearch('')
    setCoachSpecialtyId('')
    setCoachResults([])
  }

  // Live search — re-runs as you type, 300ms debounce
  useEffect(() => {
    if (invitingForPosition === null) return
    const id = setTimeout(searchCoaches, 300)
    return () => clearTimeout(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [invitingForPosition, coachSearch, coachSpecialtyId])

  async function searchCoaches() {
    setSearchingCoaches(true)
    try {
      const result = await coachesApi.search({
        search: coachSearch || undefined,
        specialtyId: coachSpecialtyId ? Number(coachSpecialtyId) : undefined,
      })
      // Only independent coaches who aren't blocking job offers can be
      // invited - either would be rejected by the backend anyway.
      setCoachResults(result.filter((c) => c.isIndependent && !c.blockJobOffers))
    } finally {
      setSearchingCoaches(false)
    }
  }

  async function handleSendInvitation(message: string) {
    if (!profileId || !invitingCoach) return
    try {
      await invitationsApi.send(profileId, invitingCoach.coach.id, invitingCoach.positionId, message)
      showToast(t('gym.positions.invited'))
      setInvitingCoach(null)
      invitationsApi.listForGym(profileId).then(setInvitations)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.positions.inviteFailed'))
    }
  }

  return (
    <div>
      {!embedded && (
        <>
          <TopHeader title={t('nav.hiring')} subtitle={t('gym.positions.subtitle')} showBack={false} />
          <div className="px-5 -mt-1 mb-3">
            <Link to="/gym/browse-coaches" className="text-sm text-brand font-semibold">
              {t('gym.positions.browseProfiles')}
            </Link>
          </div>
        </>
      )}
      <div className="px-5 space-y-4 pb-6 pt-4">
        {error && <ErrorBanner message={error} />}

        <CollapsibleSection title={t('gym.positions.postTitle')}
          open={postOpen} onOpenChange={setPostOpen}>
          <form onSubmit={handleCreate} className="space-y-3 pt-3">
            <TextField label={t('gym.positions.jobTitle')} required value={title} onChange={(e) => setTitle(e.target.value)} placeholder={t('gym.positions.jobTitlePlaceholder')} />
            <SelectField label={t('gym.positions.specialtyOptional')} value={specialtyId} onChange={(e) => setSpecialtyId(e.target.value ? Number(e.target.value) : '')}>
              <option value="">{t('gym.browseCoaches.anySpecialty')}</option>
              {specialties.map((s) => (
                <option key={s.id} value={s.id}>{s.name}</option>
              ))}
            </SelectField>
            <TextField
              label={t('gym.positions.coachesNeeded')}
              type="number"
              min={1}
              value={requiredCount}
              onChange={(e) => setRequiredCount(e.target.value)}
            />
            <TextArea label={t('gym.memberships.description')} value={description} onChange={(e) => setDescription(e.target.value)} />
            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? t('gym.positions.posting') : t('gym.positions.post')}
            </Button>
          </form>
        </CollapsibleSection>

        <CollapsibleSection title={t('gym.positions.yours')}>
          <div className="pt-3">
          {positions.length === 0 ? (
            <EmptyState icon={<Briefcase className="w-6 h-6 text-brand" />}
              title={t('gym.positions.empty')}
              description={t('gym.positions.emptyHint')}
              action={{ label: t('gym.positions.postTitle'), onClick: () => setPostOpen(true) }} />
          ) : (
            <div className="space-y-2">
              {positions.map((p) => {
                const positionInvites = invitations.filter((i) => i.positionId === p.id)
                return (
                  <Card key={p.id}>
                    <div className="flex justify-between items-start cursor-pointer" onClick={() => expand(p.id)}>
                      <div>
                        <p className="font-semibold text-ink-900">{p.title}</p>
                        <p className="text-xs text-ink-500">{p.specialtyName ?? t('gym.browseCoaches.anySpecialty')}</p>
                      </div>
                      <Badge tone={statusTone(p.status)}>
                        {t(`status.${p.status}`, { defaultValue: p.status })} · {p.acceptedCount}/{p.requiredCount}
                      </Badge>
                    </div>

                    <div className="flex gap-4 mt-2">
                      <button onClick={() => expand(p.id)}
                        className="text-xs text-brand font-semibold">
                        {t(expandedId === p.id ? 'gym.positions.hideApplicants' : 'gym.positions.viewApplicants')}
                      </button>
                      <button onClick={() => toggleInvitePanel(p.id)}
                        className="py-2 -my-2 text-xs text-brand font-semibold">
                        {t(invitingForPosition === p.id ? 'gym.positions.hideBrowse' : 'gym.positions.browseCoaches')}
                      </button>
                      {p.status === 'OPEN' && (
                        <button onClick={() => setClosingPosition(p)}
                          className="py-2 -my-2 text-xs text-red-600 font-semibold">
                          {t('gym.positions.close')}
                        </button>
                      )}
                    </div>

                    {expandedId === p.id && (
                      <div className="mt-3 pt-3 border-t border-ink-100 space-y-2">
                        {(applicationsByPosition[p.id] ?? []).length === 0 ? (
                          <p className="text-xs text-ink-500">{t('gym.positions.noApplications')}</p>
                        ) : (
                          applicationsByPosition[p.id].map((a) => (
                            <div key={a.id} className="py-2 border-b border-ink-100 last:border-0">
                              <div className="flex justify-between items-center">
                                <div>
                                  <p className="text-sm font-medium text-ink-900">{a.coachFullName}</p>
                                  {a.coachPhoneNumber && (
                                    <a href={`tel:${a.coachPhoneNumber}`}
                                      className="text-xs text-brand font-medium inline-flex items-center gap-1">
                                      <Phone className="w-3.5 h-3.5" /> {a.coachPhoneNumber}
                                    </a>
                                  )}
                                </div>
                                {a.status === 'PENDING' ? (
                                  <div className="flex gap-2">
                                    <button
                                      onClick={() => review(a.id, 'ACCEPTED', p.id)}
                                      className="text-xs font-semibold text-brand"
                                    >
                                      {t('client.inquiries.accept')}
                                    </button>
                                    <button
                                      onClick={() => review(a.id, 'REJECTED', p.id)}
                                      className="text-xs font-semibold text-red-600"
                                    >
                                      {t('common.reject')}
                                    </button>
                                  </div>
                                ) : (
                                  <StatusBadge status={a.status} />
                                )}
                              </div>
                              <Link to={`/gym/coaches/${a.coachProfileId}`}
                                className="text-xs text-ink-500 font-medium mt-1 inline-block">
                                {t('coach.clients.viewProfile')}
                              </Link>
                            </div>
                          ))
                        )}
                      </div>
                    )}

                    {invitingForPosition === p.id && (
                      <div className="mt-3 pt-3 border-t border-ink-100 space-y-3">
                        <div className="flex gap-2">
                          <input
                            value={coachSearch}
                            onChange={(e) => setCoachSearch(e.target.value)}
                            placeholder={t('gym.positions.nameOrCity')}
                            className="flex-1 h-10 px-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-border-brand"
                          />
                          <select
                            value={coachSpecialtyId}
                            onChange={(e) => setCoachSpecialtyId(e.target.value ? Number(e.target.value) : '')}
                            className="h-10 px-2 rounded-pill border border-ink-300 text-sm outline-none focus:border-border-brand"
                          >
                            <option value="">{t('gym.browseCoaches.anySpecialty')}</option>
                            {specialties.map((s) => (
                              <option key={s.id} value={s.id}>{s.name}</option>
                            ))}
                          </select>
                        </div>

                        {searchingCoaches ? (
                          <p className="text-xs text-ink-500">{t('auth.register.coach.searching')}</p>
                        ) : coachResults.length > 0 ? (
                          <div className="space-y-2">
                            {coachResults.map((c) => (
                              <div key={c.id} className="flex items-center justify-between p-2 rounded-xl border border-ink-100">
                                <div>
                                  <p className="text-sm font-medium text-ink-900">{c.fullName}</p>
                                  <p className="text-xs text-ink-500">{c.specialtyNames.join(t('common.listSeparator')) || t('gym.positions.general')} · {c.city}</p>
                                </div>
                                <button
                                  onClick={() => setInvitingCoach({ coach: c, positionId: p.id })}
                                  className="text-xs font-semibold text-brand"
                                >
                                  {t('gym.positions.invite')}
                                </button>
                              </div>
                            ))}
                          </div>
                        ) : (
                          <p className="text-xs text-ink-500">{t('gym.positions.searchHint')}</p>
                        )}

                        {positionInvites.length > 0 && (
                          <div className="pt-2 border-t border-ink-100">
                            <p className="text-xs font-semibold text-ink-700 mb-1">{t('gym.positions.invitedLabel')}</p>
                            <div className="space-y-1">
                              {positionInvites.map((inv) => (
                                <div key={inv.id} className="flex justify-between items-center">
                                  <span className="text-xs text-ink-700">{inv.coachName}</span>
                                  <StatusBadge status={inv.status} />
                                </div>
                              ))}
                            </div>
                          </div>
                        )}
                      </div>
                    )}
                  </Card>
                )
              })}
            </div>
          )}
          </div>
        </CollapsibleSection>
      </div>

      <ConfirmModal
        open={closingPosition !== null}
        title={t('gym.positions.closeTitle', { name: closingPosition?.title ?? '' })}
        message={t('gym.positions.closeMessage')}
        confirmLabel={t('gym.positions.close')}
        destructive
        busy={closing}
        onCancel={() => setClosingPosition(null)}
        onConfirm={handleClosePosition}
      />

      <PromptModal
        open={invitingCoach !== null}
        title={t('gym.positions.inviteTitle', { name: invitingCoach?.coach.fullName ?? '' })}
        label={t('gym.positions.inviteLabel')}
        onCancel={() => setInvitingCoach(null)}
        onConfirm={handleSendInvitation}
      />
    </div>
  )
}
