import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { RejectionModal } from '../../components/RejectionModal'
import { coachesApi } from '../../api/coaches'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, Specialty } from '../../types'

export function CoachProfile() {
  const { user, profileId, logout } = useAuth()
  const [profile, setProfile] = useState<CoachProfileResponse | null>(null)
  const [allSpecialties, setAllSpecialties] = useState<Specialty[]>([])
  const [selected, setSelected] = useState<Set<number>>(new Set())
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [showRejection, setShowRejection] = useState(false)

  useEffect(() => {
    if (!profileId) return
    Promise.all([coachesApi.getById(profileId), specialtiesApi.listActive()]).then(([p, all]) => {
      setProfile(p)
      setAllSpecialties(all)
      setSelected(new Set(all.filter((s) => p.specialtyNames.includes(s.name)).map((s) => s.id)))
      if (p.pendingRejectionReason) setShowRejection(true)
    })
  }, [profileId])

  async function handleAcknowledgeRejection() {
    if (!profileId) return
    setShowRejection(false)
    const updated = await coachesApi.acknowledgeRejection(profileId)
    setProfile(updated)
  }

  function toggle(id: number) {
    setSelected((prev) => {
      const next = new Set(prev)
      next.has(id) ? next.delete(id) : next.add(id)
      return next
    })
  }

  async function handleSaveSpecialties() {
    if (!profileId) return
    setSaving(true)
    setError(null)
    try {
      const updated = await coachesApi.updateSpecialties(profileId, { specialtyIds: Array.from(selected) })
      setProfile(updated)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save specialties.')
    } finally {
      setSaving(false)
    }
  }

  if (!profile) return <Spinner />

  return (
    <div>
      {showRejection && profile.pendingRejectionReason && (
        <RejectionModal role="coach" reason={profile.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      <TopHeader title="Profile" showBack={false} />
      <div className="px-5 space-y-4">
        <Card className="flex items-center gap-3">
          <div className="w-14 h-14 rounded-full bg-teal-100 flex items-center justify-center text-xl font-bold text-teal-700">
            {user?.fullName.charAt(0)}
          </div>
          <div className="flex-1">
            <p className="font-semibold text-ink-900">{user?.fullName}</p>
            <p className="text-sm text-ink-500">{profile.city}</p>
          </div>
          <Badge tone={statusTone(profile.approvalStatus)}>{profile.approvalStatus}</Badge>
        </Card>

        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Specialties</p>
          <div className="flex flex-wrap gap-2 mb-3">
            {allSpecialties.map((s) => (
              <button
                key={s.id}
                onClick={() => toggle(s.id)}
                className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                  selected.has(s.id) ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-300 text-ink-700'
                }`}
              >
                {s.name}
              </button>
            ))}
          </div>
          <Button fullWidth disabled={saving} onClick={handleSaveSpecialties}>
            {saving ? 'Saving…' : 'Save Specialties'}
          </Button>
        </Card>

        {profile.gymRevenueSharePercentage !== null && (
          <Card>
            <p className="text-sm text-ink-500">Gym revenue share (admin-set)</p>
            <p className="text-lg font-bold text-ink-900">{profile.gymRevenueSharePercentage}% to gym</p>
          </Card>
        )}

        {profile.certificationPdfStatus && (
          <Card className={
            profile.certificationPdfStatus === 'REJECTED'
              ? 'border-red-200 bg-red-50'
              : profile.certificationPdfStatus === 'APPROVED'
              ? 'border-teal-200 bg-teal-50'
              : 'border-amber-200 bg-amber-50'
          }>
            <p className="text-sm font-semibold text-ink-900 mb-1">Certification PDF</p>
            <p className={`text-xs font-semibold ${
              profile.certificationPdfStatus === 'REJECTED' ? 'text-red-700'
              : profile.certificationPdfStatus === 'APPROVED' ? 'text-teal-700'
              : 'text-amber-700'
            }`}>
              {profile.certificationPdfStatus === 'PENDING' && '⏳ Pending admin review'}
              {profile.certificationPdfStatus === 'APPROVED' && '✓ Approved by admin'}
              {profile.certificationPdfStatus === 'REJECTED' && '✗ Rejected by admin'}
            </p>
            {profile.certificationPdfStatus === 'REJECTED' && profile.certificationPdfRejection && (
              <p className="text-xs text-red-700 mt-1">Reason: {profile.certificationPdfRejection}</p>
            )}
          </Card>
        )}

        <Button variant="ghost" fullWidth onClick={logout}>
          Sign Out
        </Button>
      </div>
    </div>
  )
}
