import { useEffect, useRef, useState } from 'react'
import { Check, X, Clock, AlertTriangle } from 'lucide-react'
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
import { portfolioApi } from '../../api/portfolio'
import { penaltyApi } from '../../api/penalty'
import { PenaltyChargesList } from '../../components/PenaltyChargesList'
import { ApiError } from '../../api/client'
import type {
  CoachCancellationStatusResponse, CoachProfileResponse, PenaltyChargeResponse, PortfolioPhotoResponse, Specialty,
} from '../../types'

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
  const [blockJobOffers, setBlockJobOffers] = useState(false)
  const [savingJobOffers, setSavingJobOffers] = useState(false)
  const [allowClientWorkoutLogging, setAllowClientWorkoutLogging] = useState(false)
  const [savingWorkoutLogging, setSavingWorkoutLogging] = useState(false)
  const [savingBasics, setSavingBasics] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [certTitle, setCertTitle] = useState('')
  const certFileRef = useRef<HTMLInputElement>(null)

  // US-44 — minimum booking notice period
  const [minNoticeHours, setMinNoticeHours] = useState('')

  // US-42a — transformation photo portfolio
  const [photos, setPhotos] = useState<PortfolioPhotoResponse[]>([])
  const [photoCaption, setPhotoCaption] = useState('')
  const [consentConfirmed, setConsentConfirmed] = useState(false)
  const [uploadingPhoto, setUploadingPhoto] = useState(false)
  const photoFileRef = useRef<HTMLInputElement>(null)

  // US-58a/US-58b — cancellation penalty balance + strikes
  const [cancellationStatus, setCancellationStatus] = useState<CoachCancellationStatusResponse | null>(null)
  const [penaltyCharges, setPenaltyCharges] = useState<PenaltyChargeResponse[]>([])

  function loadCerts() {
    if (profileId) certificationsApi.list(profileId).then(setCerts).catch(() => {})
  }

  function loadPhotos() {
    if (profileId) portfolioApi.list(profileId).then(setPhotos).catch(() => {})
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
      setBlockJobOffers(p.blockJobOffers)
      setMinNoticeHours(p.minNoticeHours != null ? String(p.minNoticeHours) : '')
      setAllowClientWorkoutLogging(p.allowClientWorkoutLogging)
    })
    loadCerts()
    loadPhotos()
    coachesApi.getCancellationStatus(profileId).then(setCancellationStatus).catch(() => {})
    penaltyApi.listChargesForCoach(profileId).then(setPenaltyCharges).catch(() => {})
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
        blockJobOffers,
        minNoticeHours: minNoticeHours.trim() ? Number(minNoticeHours) : null,
        allowClientWorkoutLogging,
      })
      setProfile(updated)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save profile.')
    } finally {
      setSavingBasics(false)
    }
  }

  async function handleSetBlockJobOffers(value: boolean) {
    if (!profileId) return
    setSavingJobOffers(true)
    setError(null)
    try {
      const updated = await coachesApi.updateProfile(profileId, {
        bio: bio.trim() || null,
        experienceYears: experienceYears.trim() ? Number(experienceYears) : null,
        experienceDescription: experienceDescription.trim() || null,
        city: city.trim() || null,
        blockJobOffers: value,
        minNoticeHours: minNoticeHours.trim() ? Number(minNoticeHours) : null,
        allowClientWorkoutLogging,
      })
      setProfile(updated)
      setBlockJobOffers(updated.blockJobOffers)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save this setting.')
    } finally {
      setSavingJobOffers(false)
    }
  }

  async function handleSetWorkoutLogging(value: boolean) {
    if (!profileId) return
    setSavingWorkoutLogging(true)
    setError(null)
    try {
      const updated = await coachesApi.updateProfile(profileId, {
        bio: bio.trim() || null,
        experienceYears: experienceYears.trim() ? Number(experienceYears) : null,
        experienceDescription: experienceDescription.trim() || null,
        city: city.trim() || null,
        blockJobOffers,
        minNoticeHours: minNoticeHours.trim() ? Number(minNoticeHours) : null,
        allowClientWorkoutLogging: value,
      })
      setProfile(updated)
      setAllowClientWorkoutLogging(updated.allowClientWorkoutLogging)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save this setting.')
    } finally {
      setSavingWorkoutLogging(false)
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

  async function handleUploadPhoto() {
    if (!profileId || !photoFileRef.current?.files?.[0]) return
    if (!consentConfirmed) {
      setError("Please confirm you have the client's consent before uploading.")
      return
    }
    const file = photoFileRef.current.files[0]
    setUploadingPhoto(true)
    setError(null)
    try {
      const dataUrl = await new Promise<string>((res, rej) => {
        const r = new FileReader()
        r.onload = () => res(r.result as string)
        r.onerror = rej
        r.readAsDataURL(file)
      })
      await portfolioApi.add(profileId, {
        imageData: dataUrl, caption: photoCaption.trim() || null, consentConfirmed: true,
      })
      setPhotoCaption('')
      setConsentConfirmed(false)
      if (photoFileRef.current) photoFileRef.current.value = ''
      loadPhotos()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not upload photo.')
    } finally {
      setUploadingPhoto(false)
    }
  }

  async function handleDeletePhoto(photoId: number) {
    if (!profileId) return
    try {
      await portfolioApi.delete(profileId, photoId)
      loadPhotos()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not delete photo.')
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

        {cancellationStatus && (cancellationStatus.cancellationStrikes > 0 || cancellationStatus.creditBalance < 0) && (
          <Card className={cancellationStatus.flaggedForReview ? 'border border-red-100 bg-red-50' : 'border border-amber-100 bg-amber-50'}>
            <p className={`font-semibold inline-flex items-center gap-1.5 ${
              cancellationStatus.flaggedForReview ? 'text-red-700' : 'text-amber-700'
            }`}>
              <AlertTriangle className="w-4 h-4" /> Cancellation Standing
            </p>
            <p className={`text-xs mt-1 ${cancellationStatus.flaggedForReview ? 'text-red-600' : 'text-amber-600'}`}>
              {cancellationStatus.cancellationStrikes} cancellation strike{cancellationStatus.cancellationStrikes === 1 ? '' : 's'}
              {' · '}EGP {cancellationStatus.creditBalance.toFixed(2)} balance
              {cancellationStatus.flaggedForReview && ' · Flagged for admin review'}
            </p>
          </Card>
        )}

        {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title="Cancellation Fees" />}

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
            <TextField label="Minimum booking notice (hours)" type="number" min={0} value={minNoticeHours}
              onChange={e => setMinNoticeHours(e.target.value)}
              placeholder="e.g. 24 — leave blank for no minimum" />
          </div>
          <Button fullWidth disabled={savingBasics} onClick={handleSaveBasics} className="mt-3">
            {savingBasics ? 'Saving…' : 'Save Profile'}
          </Button>
        </Card>

        {/* Job offers toggle */}
        <Card>
          <p className="font-semibold text-ink-900 mb-1">Gym Job Offers</p>
          <p className="text-xs text-ink-500 mb-3">
            Control whether gyms can send you an invitation to fill an open position.
          </p>
          <div className="flex gap-3">
            <button onClick={() => handleSetBlockJobOffers(false)} disabled={savingJobOffers}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                !blockJobOffers ? 'border-teal-600 bg-teal-50 text-teal-700' : 'border-ink-200 text-ink-900'
              }`}>
              Open to offers
              <span className="block text-xs font-normal text-ink-500 mt-0.5">Gyms can invite you</span>
            </button>
            <button onClick={() => handleSetBlockJobOffers(true)} disabled={savingJobOffers}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                blockJobOffers ? 'border-teal-600 bg-teal-50 text-teal-700' : 'border-ink-200 text-ink-900'
              }`}>
              Blocked
              <span className="block text-xs font-normal text-ink-500 mt-0.5">No new invitations</span>
            </button>
          </div>
        </Card>

        {/* US-56 — client exercise logging toggle */}
        <Card>
          <p className="font-semibold text-ink-900 mb-1">Client Workout Logging</p>
          <p className="text-xs text-ink-500 mb-3">
            Let your clients log their own completed exercises within a session, so you both
            can track performance at an exercise level.
          </p>
          <div className="flex gap-3">
            <button onClick={() => handleSetWorkoutLogging(false)} disabled={savingWorkoutLogging}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                !allowClientWorkoutLogging ? 'border-teal-600 bg-teal-50 text-teal-700' : 'border-ink-200 text-ink-900'
              }`}>
              Off
              <span className="block text-xs font-normal text-ink-500 mt-0.5">Clients can't log exercises</span>
            </button>
            <button onClick={() => handleSetWorkoutLogging(true)} disabled={savingWorkoutLogging}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                allowClientWorkoutLogging ? 'border-teal-600 bg-teal-50 text-teal-700' : 'border-ink-200 text-ink-900'
              }`}>
              On
              <span className="block text-xs font-normal text-ink-500 mt-0.5">Clients can log exercises</span>
            </button>
          </div>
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

        {/* Portfolio — transformation photos */}
        <Card>
          <p className="font-semibold text-ink-900 mb-1">Portfolio</p>
          <p className="text-xs text-ink-500 mb-3">
            Upload before/after photos of clients' results. Only upload a photo if you have
            that client's explicit consent to share it publicly.
          </p>

          {photos.length > 0 && (
            <div className="grid grid-cols-2 gap-2 mb-4">
              {photos.map(photo => (
                <div key={photo.id} className="relative rounded-xl overflow-hidden border border-ink-100">
                  <img src={photo.imageData} alt={photo.caption ?? 'Portfolio photo'} className="w-full h-32 object-cover" />
                  {photo.caption && (
                    <p className="text-[11px] text-ink-600 px-2 py-1 truncate">{photo.caption}</p>
                  )}
                  <button
                    onClick={() => handleDeletePhoto(photo.id)}
                    className="absolute top-1 right-1 bg-white/90 rounded-full w-6 h-6 flex items-center
                               justify-center text-red-600 text-xs font-bold"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
              ))}
            </div>
          )}

          <div className="space-y-2 pt-2 border-t border-ink-100">
            <p className="text-sm font-medium text-ink-700">Add a photo</p>
            <input
              type="text"
              placeholder="Caption (optional)"
              value={photoCaption}
              onChange={e => setPhotoCaption(e.target.value)}
              className="w-full h-11 px-4 rounded-xl border border-ink-300 text-sm outline-none focus:border-teal-500"
            />
            <input
              ref={photoFileRef}
              type="file"
              accept="image/*"
              className="text-sm text-ink-700"
            />
            <label className="flex items-start gap-2 text-xs text-ink-700 pt-1">
              <input type="checkbox" checked={consentConfirmed}
                onChange={e => setConsentConfirmed(e.target.checked)}
                className="accent-teal-600 mt-0.5" />
              <span>I confirm I have obtained this client's consent to share this photo publicly on FitLink.</span>
            </label>
            <Button
              fullWidth
              disabled={uploadingPhoto || !consentConfirmed}
              onClick={handleUploadPhoto}
              className="h-10"
            >
              {uploadingPhoto ? 'Uploading…' : 'Upload Photo'}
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
