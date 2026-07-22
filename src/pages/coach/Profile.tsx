import { useEffect, useRef, useState } from 'react'
import { Check, X, Clock } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { TextField, TextArea } from '../../components/Fields'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { RejectionModal } from '../../components/RejectionModal'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { specialtiesApi } from '../../api/specialties'
import { certificationsApi, CertificationResponse } from '../../api/certifications'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, Specialty } from '../../types'

const certStatusTone = (s: string) =>
  s === 'APPROVED' ? 'teal' : s === 'REJECTED' ? 'red' : 'amber'

function CertStatusLabel({ status }: { status: string }) {
  if (status === 'APPROVED') return <span className="inline-flex items-center gap-1"><Check className="w-3.5 h-3.5" /> Approved</span>
  if (status === 'REJECTED') return <span className="inline-flex items-center gap-1"><X className="w-3.5 h-3.5" /> Rejected</span>
  return <span className="inline-flex items-center gap-1"><Clock className="w-3.5 h-3.5" /> Pending</span>
}

export function CoachProfile() {
  const { user, profileId, logout } = useAuth()
  const [profile, setProfile] = useState<CoachProfileResponse | null>(null)
  const [allSpecialties, setAllSpecialties] = useState<Specialty[]>([])
  const [selected, setSelected] = useState<Set<number>>(new Set())
  const [certs, setCerts] = useState<CertificationResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [showRejection, setShowRejection] = useState(false)

  // Basic profile fields (bio, experience, city) — shown to clients but had no edit form
  const [bio, setBio] = useState('')
  const [experienceYears, setExperienceYears] = useState('')
  const [experienceDescription, setExperienceDescription] = useState('')
  const [city, setCity] = useState('')
  const [savingBasics, setSavingBasics] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [certTitle, setCertTitle] = useState('')
  const certFileRef = useRef<HTMLInputElement>(null)

  function loadCerts() {
    if (profileId) certificationsApi.list(profileId).then(setCerts).catch(() => {})
  }

  useEffect(() => {
    if (!profileId) return
    Promise.all([coachesApi.getById(profileId), specialtiesApi.listActive()]).then(([p, all]) => {
      setProfile(p)
      setAllSpecialties(all)
      setSelected(new Set(all.filter(s => p.specialtyNames.includes(s.name)).map(s => s.id)))
      if (p.pendingRejectionReason) setShowRejection(true)
      setBio(p.bio ?? '')
      setExperienceYears(p.experienceYears != null ? String(p.experienceYears) : '')
      setExperienceDescription(p.experienceDescription ?? '')
      setCity(p.city ?? '')
    })
    loadCerts()
  }, [profileId])

  async function handleAcknowledgeRejection() {
    if (!profileId) return
    setShowRejection(false)
    const updated = await coachesApi.acknowledgeRejection(profileId)
    setProfile(updated)
  }

  function toggle(id: number) {
    setSelected(prev => {
      const next = new Set(prev)
      next.has(id) ? next.delete(id) : next.add(id)
      return next
    })
  }

  async function handleSaveBasics() {
    if (!profileId) return
    setSavingBasics(true)
    setError(null)
    try {
      const updated = await coachesApi.updateProfile(profileId, {
        bio: bio.trim() || null,
        experienceYears: experienceYears.trim() ? Number(experienceYears) : null,
        experienceDescription: experienceDescription.trim() || null,
        city: city.trim() || null,
      })
      setProfile(updated)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save profile.')
    } finally {
      setSavingBasics(false)
    }
  }

  async function handleSaveSpecialties() {
    if (!profileId) return
    setSaving(true)
    setError(null)
    try {
      const updated = await coachesApi.updateSpecialties(profileId, Array.from(selected))
      setProfile(updated)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save specialties.')
    } finally {
      setSaving(false)
    }
  }

  async function handleUploadCert() {
    if (!profileId || !certFileRef.current?.files?.[0]) return
    const file = certFileRef.current.files[0]
    setUploading(true)
    setError(null)
    try {
      const base64 = await new Promise<string>((res, rej) => {
        const r = new FileReader()
        r.onload = () => res((r.result as string).split(',')[1])
        r.onerror = rej
        r.readAsDataURL(file)
      })
      await certificationsApi.add(profileId, certTitle || file.name, base64)
      setCertTitle('')
      if (certFileRef.current) certFileRef.current.value = ''
      loadCerts()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not upload certification.')
    } finally {
      setUploading(false)
    }
  }

  async function handleDeleteCert(certId: number) {
    if (!profileId) return
    try {
      await certificationsApi.delete(profileId, certId)
      loadCerts()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not delete certification.')
    }
  }

  if (!profile) return <Spinner />

  return (
    <div>
      {showRejection && profile.pendingRejectionReason && (
        <RejectionModal role="coach" reason={profile.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      <TopHeader title="Profile" showBack={false} />
      <div className="px-5 space-y-4 pb-6">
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

        {/* Basic profile — bio, experience, city (shown on the client-facing profile) */}
        <Card>
          <p className="font-semibold text-ink-900 mb-3">Edit Profile</p>
          <div className="space-y-3">
            <TextField label="City" value={city} onChange={e => setCity(e.target.value)}
              placeholder="Alexandria" />
            <TextField label="Years of experience" type="number" min={0} value={experienceYears}
              onChange={e => setExperienceYears(e.target.value)} placeholder="5" />
            <TextArea label="Bio" value={bio} onChange={e => setBio(e.target.value)}
              placeholder="A short introduction clients will see on your profile" />
            <TextArea label="Experience" value={experienceDescription}
              onChange={e => setExperienceDescription(e.target.value)}
              placeholder="Describe your coaching background and experience" />
          </div>
          <Button fullWidth disabled={savingBasics} onClick={handleSaveBasics} className="mt-3">
            {savingBasics ? 'Saving…' : 'Save Profile'}
          </Button>
        </Card>

        {/* Specialties */}
        <Card>
          <p className="font-semibold text-ink-900 mb-3">Specialties</p>
          <div className="flex flex-wrap gap-2 mb-3">
            {allSpecialties.map(s => (
              <button
                key={s.id}
                onClick={() => toggle(s.id)}
                className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                  selected.has(s.id)
                    ? 'bg-teal-600 text-white border-teal-600'
                    : 'border-ink-300 text-ink-700'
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

        {/* Certifications */}
        <Card>
          <p className="font-semibold text-ink-900 mb-3">Certifications</p>

          {/* Existing certs */}
          {certs.length > 0 && (
            <div className="space-y-2 mb-4">
              {certs.map(cert => (
                <div
                  key={cert.id}
                  className="flex items-center justify-between p-3 rounded-xl border border-ink-100"
                >
                  <div className="flex-1 min-w-0">
                    <p className="text-sm font-medium text-ink-900 truncate">{cert.title}</p>
                    {cert.status === 'REJECTED' && cert.rejectionReason && (
                      <p className="text-xs text-red-600 mt-0.5">Rejected: {cert.rejectionReason}</p>
                    )}
                  </div>
                  <div className="flex items-center gap-2 ml-2">
                    <Badge tone={certStatusTone(cert.status) as any}>
                      <CertStatusLabel status={cert.status} />
                    </Badge>
                    <button
                      onClick={() => handleDeleteCert(cert.id)}
                      className="text-xs text-red-600 font-semibold"
                    >
                      Remove
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}

          {/* Upload new */}
          <div className="space-y-2 pt-2 border-t border-ink-100">
            <p className="text-sm font-medium text-ink-700">Add a certification</p>
            <input
              type="text"
              placeholder="Title (e.g. NSCA-CPT, Level 3 PT)"
              value={certTitle}
              onChange={e => setCertTitle(e.target.value)}
              className="w-full h-11 px-4 rounded-xl border border-ink-300 text-sm outline-none focus:border-teal-500"
            />
            <input
              ref={certFileRef}
              type="file"
              accept=".pdf"
              className="text-sm text-ink-700"
            />
            <Button
              fullWidth
              disabled={uploading}
              onClick={handleUploadCert}
              className="h-10"
            >
              {uploading ? 'Uploading…' : 'Upload PDF'}
            </Button>
          </div>
        </Card>

        <Button variant="ghost" fullWidth onClick={logout}>
          Sign Out
        </Button>
      </div>
    </div>
  )
}
