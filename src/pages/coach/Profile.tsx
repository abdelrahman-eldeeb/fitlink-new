import { useEffect, useRef, useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { Camera, Check, X, Clock, AlertTriangle, ChevronRight } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { ThemeToggle } from '../../components/ThemeToggle'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { RejectionModal } from '../../components/RejectionModal'
import { WalletIcon } from '../../components/Icons'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { specialtiesApi } from '../../api/specialties'
import { gymsApi } from '../../api/gyms'
import { fileToScaledDataUrl } from '../../lib/image'
import { mergedYears } from '../../lib/experience'
import { certificationsApi, CertificationResponse } from '../../api/certifications'
import { CertModal } from '../../components/CertModal'
import { portfolioApi } from '../../api/portfolio'
import { penaltyApi } from '../../api/penalty'
import { PenaltyChargesList } from '../../components/PenaltyChargesList'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { TrainingHistoryEditor } from '../../components/TrainingHistoryEditor'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { ApiError } from '../../api/client'
import type {
  CoachCancellationStatusResponse, CoachProfileResponse, PenaltyChargeResponse, PortfolioPhotoResponse, Specialty, TrainingHistoryEntry, GymResponse,
}  from '../../types'

const certStatusTone = (s: string) =>
  s === 'APPROVED' ? 'teal' : s === 'REJECTED' ? 'red' : 'amber'

function CertStatusLabel({ status }: { status: string }) {
  if (status === 'APPROVED') return <span className="inline-flex items-center gap-1"><Check className="w-3.5 h-3.5" /> Approved</span>
  if (status === 'REJECTED') return <span className="inline-flex items-center gap-1"><X className="w-3.5 h-3.5" /> Rejected</span>
  return <span className="inline-flex items-center gap-1"><Clock className="w-3.5 h-3.5" /> Pending</span>
}

export function CoachProfile() {
  const { user, profileId, logout } = useAuth()
  const navigate = useNavigate()
  const [profile, setProfile] = useState<CoachProfileResponse | null>(null)
  const { showToast } = useToast()
  const [allSpecialties, setAllSpecialties] = useState<Specialty[]>([])
  const [selected, setSelected] = useState<Set<number>>(new Set())
  const [certs, setCerts] = useState<CertificationResponse[]>([])
  const [viewingCert, setViewingCert] = useState<CertificationResponse | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [showRejection, setShowRejection] = useState(false)

  // Basic profile fields (bio, experience, city) — shown to clients but had no edit form
  const [bio, setBio] = useState('')
  const [history, setHistory] = useState<TrainingHistoryEntry[]>([])
  const [gyms, setGyms] = useState<GymResponse[]>([])
  const [experienceDescription, setExperienceDescription] = useState('')
  const [city, setCity] = useState('')
  const [blockJobOffers, setBlockJobOffers] = useState(false)
  const [savingJobOffers, setSavingJobOffers] = useState(false)
  const [savingBasics, setSavingBasics] = useState(false)
  const [uploading, setUploading] = useState(false)
  const [certTitle, setCertTitle] = useState('')
  const [certFileChosen, setCertFileChosen] = useState(false)
  const certFileRef = useRef<HTMLInputElement>(null)

  // US-44 — minimum booking notice period
  const [minNoticeHours, setMinNoticeHours] = useState('')

  // US-42a — transformation photo portfolio
  const [photos, setPhotos] = useState<PortfolioPhotoResponse[]>([])
  const [uploadingProfilePhoto, setUploadingProfilePhoto] = useState(false)

  // Same merge rule the server applies, so the number on screen matches the one
  // that gets saved rather than appearing to change on reload.
  const derivedYears = mergedYears(history)
  const historyValid = history.length > 0 && history.every(h =>
    (h.gymId != null || h.gymName.trim() !== '') && h.endYear >= h.startYear)
  const profilePhotoRef = useRef<HTMLInputElement>(null)
  const [photoCaption, setPhotoCaption] = useState('')
  const [consentConfirmed, setConsentConfirmed] = useState(false)
  const [uploadingPhoto, setUploadingPhoto] = useState(false)
  const photoFileRef = useRef<HTMLInputElement>(null)

  // US-58a/US-58b — cancellation penalty balance + strikes
  const [cancellationStatus, setCancellationStatus] = useState<CoachCancellationStatusResponse | null>(null)
  const [penaltyCharges, setPenaltyCharges] = useState<PenaltyChargeResponse[]>([])
  const [compensation, setCompensation] = useState<PenaltyChargeResponse[]>([])
  const [redeeming, setRedeeming] = useState(false)

  function loadCerts() {
    if (profileId) certificationsApi.list(profileId).then(setCerts).catch(() => {})
  }

  function loadPhotos() {
    if (profileId) portfolioApi.list(profileId).then(setPhotos).catch(() => {})
  }
  useEffect(() => {
    // Only platform gyms — "somewhere else" is free text, so no lookup needed.
    gymsApi.search({}).then(setGyms).catch(() => {})
  }, [])


  useEffect(() => {
    if (!profileId) return
    Promise.all([coachesApi.getById(profileId), specialtiesApi.listActive()]).then(([p, all]) => {
      setProfile(p)
      setAllSpecialties(all)
      setSelected(new Set(all.filter(s => p.specialtyNames.includes(s.name)).map(s => s.id)))
      if (p.pendingRejectionReason) setShowRejection(true)
      setBio(p.bio ?? '')
      setHistory(p.trainingHistory ?? [])
      setExperienceDescription(p.experienceDescription ?? '')
      setCity(p.city ?? '')
      setBlockJobOffers(p.blockJobOffers)
      setMinNoticeHours(p.minNoticeHours != null ? String(p.minNoticeHours) : '')
    })
    loadCerts()
    loadPhotos()
    coachesApi.getCancellationStatus(profileId).then(setCancellationStatus).catch(() => {})
    penaltyApi.listChargesForCoach(profileId).then(setPenaltyCharges).catch(() => {})
    penaltyApi.listCompensationForCoach(profileId).then(setCompensation).catch(() => {})
  }, [profileId])

  /** Cashes out a positive credit balance, leaving it at zero. */
  async function handleRedeemCredit() {
    if (!profileId) return
    setRedeeming(true)
    setError(null)
    try {
      const { balance } = await penaltyApi.redeemCoachCredit(profileId)
      setCancellationStatus(s => (s ? { ...s, creditBalance: balance } : s))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not redeem your credit.')
    } finally {
      setRedeeming(false)
    }
  }

  async function handleAcknowledgeRejection() {
    if (!profileId) return
    setShowRejection(false)
    const updated = await coachesApi.acknowledgeRejection(profileId)
    showToast('Dismissed')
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
        trainingHistory: history,
        experienceDescription: experienceDescription.trim() || null,
        city: city.trim() || null,
        blockJobOffers,
        minNoticeHours: minNoticeHours.trim() ? Number(minNoticeHours) : null,
      })
      showToast('Profile saved')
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
        trainingHistory: history,
        experienceDescription: experienceDescription.trim() || null,
        city: city.trim() || null,
        blockJobOffers: value,
        minNoticeHours: minNoticeHours.trim() ? Number(minNoticeHours) : null,
      })
      showToast('Profile saved')
      setProfile(updated)
      setBlockJobOffers(updated.blockJobOffers)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save this setting.')
    } finally {
      setSavingJobOffers(false)
    }
  }

  async function handleSaveSpecialties() {
    if (!profileId) return
    setSaving(true)
    setError(null)
    try {
      const updated = await coachesApi.updateSpecialties(profileId, Array.from(selected))
      showToast('Specialties saved')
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
      showToast('Certificate uploaded')
      setCertTitle('')
      if (certFileRef.current) certFileRef.current.value = ''
      setCertFileChosen(false)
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
      showToast('Certificate deleted')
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

  async function handleUploadProfilePhoto(file: File) {
    if (!profileId) return
    setUploadingProfilePhoto(true)
    setError(null)
    try {
      // Downscaled first — see lib/image.ts for why.
      const photoImage = await fileToScaledDataUrl(file)
      const updated = await coachesApi.updateProfile(profileId, {
        bio: bio.trim() || null,
        trainingHistory: history,
        experienceDescription: experienceDescription.trim() || null,
        city: city.trim() || null,
        blockJobOffers,
        minNoticeHours: minNoticeHours.trim() ? Number(minNoticeHours) : null,
        photoImage,
      })
      setProfile(updated)
      showToast('Photo updated')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not upload your photo.')
    } finally {
      setUploadingProfilePhoto(false)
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

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!profile) return (
    <div>
      <TopHeader title="Profile" showBack={false} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      {showRejection && profile.pendingRejectionReason && (
        <RejectionModal role="coach" reason={profile.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      <TopHeader title="Profile" showBack={false} />
      <div className="px-5 space-y-4 pb-6">
        <Card className="flex items-center gap-3">
          {/* The photo is what clients see on every search result, so it's
              edited here on the identity card rather than inside a form. */}
          <button
            type="button"
            onClick={() => profilePhotoRef.current?.click()}
            disabled={uploadingProfilePhoto}
            aria-label={profile.photoImage ? 'Change your photo' : 'Add a photo'}
            className="relative w-14 h-14 rounded-full overflow-hidden shrink-0
                       bg-surface-tint-2 flex items-center justify-center
                       text-xl font-bold text-brand"
          >
            {profile.photoImage
              ? <img src={profile.photoImage} alt="" className="w-full h-full object-cover" />
              : user?.fullName.charAt(0)}
            <span className="absolute inset-x-0 bottom-0 h-4 bg-black/50 flex items-center justify-center">
              {uploadingProfilePhoto
                ? <Spinner inline tone="light" />
                : <Camera className="w-3 h-3 text-white" />}
            </span>
          </button>
          <input
            ref={profilePhotoRef}
            type="file"
            accept="image/*"
            className="hidden"
            onChange={e => {
              const file = e.target.files?.[0]
              if (file) handleUploadProfilePhoto(file)
              e.target.value = ''
            }}
          />
          <div className="flex-1">
            <p className="font-semibold text-ink-900">{user?.fullName}</p>
            <p className="text-sm text-ink-500">{profile.city}</p>
          </div>
          <Badge tone={statusTone(profile.approvalStatus)}>{profile.approvalStatus}</Badge>
        </Card>

        {error && <ErrorBanner message={error} />}
        {/* Workout templates had a route but no way in from the coach's own
            pages — the only entry point was the plan screen for one booking. */}
        <Link to="/coach/templates" className="block">
          <Card padded={false} className="overflow-hidden">
            <div className="w-full flex items-center justify-between px-4 py-3.5">
              <span className="font-semibold text-ink-900">Workout templates</span>
              <ChevronRight className="w-4 h-4 text-ink-400" />
            </div>
          </Card>
        </Link>


        <CollapsibleSection title="My Credit">
          <div className="pt-3 space-y-4">
            {(() => {
              const balance = cancellationStatus?.creditBalance ?? 0
              const owed = balance < 0
              return (
                <Card className="flex flex-col items-center text-center py-8">
                  <div className={`w-14 h-14 rounded-full flex items-center justify-center mb-3 ${
                    owed ? 'bg-red-50' : 'bg-surface-tint-1'
                  }`}>
                    <WalletIcon active size={26} />
                  </div>
                  <p className="text-sm text-ink-500">{owed ? 'Amount Owed' : 'Available Balance'}</p>
                  <p className={`text-3xl font-bold mt-1 ${owed ? 'text-red-600' : 'text-brand'}`}>
                    EGP {balance.toFixed(2)}
                  </p>
                  {balance > 0 && (
                    <Button className="mt-4 px-8" loading={redeeming} onClick={handleRedeemCredit}>
                      {redeeming ? 'Redeeming…' : 'Redeem'}
                    </Button>
                  )}
                  {owed && (
                    <>
                      <p className="text-xs text-red-600 mt-3 max-w-[15rem]">
                        Publishing availability is paused until this is settled.
                      </p>
                      <Button className="mt-3 px-8"
                        onClick={() => navigate('/coach/penalty-pay', { state: { owed: balance } })}>
                        Pay now
                      </Button>
                    </>
                  )}
                  {cancellationStatus && cancellationStatus.cancellationStrikes > 0 && (
                    <p className={`text-xs mt-3 font-medium inline-flex items-center gap-1 ${
                      cancellationStatus.flaggedForReview ? 'text-red-600' : 'text-amber-600'
                    }`}>
                      <AlertTriangle className="w-3.5 h-3.5" />
                      {cancellationStatus.cancellationStrikes} cancellation strike{cancellationStatus.cancellationStrikes === 1 ? '' : 's'}
                      {cancellationStatus.flaggedForReview && ' · Flagged for admin review'}
                    </p>
                  )}
                </Card>
              )
            })()}

            <Card>
              <p className="text-sm text-ink-700">
                Cancelling a confirmed session always incurs a flat EGP 100 penalty, deducted from
                this balance regardless of notice given. If a cancellation was justified, you can
                appeal any charge below.
              </p>
            </Card>

            {user && (
              <PenaltyChargesList charges={compensation} userId={user.id} mode="earned"
                title="Compensation Received" />
            )}
            {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title="Cancellation Fees" />}
          </div>
        </CollapsibleSection>

        {/* Basic profile — bio, experience, city (shown on the client-facing profile) */}
        <CollapsibleSection title="Edit Profile">
          <div className="pt-3 space-y-3">
            <TextField label="City" value={city} onChange={e => setCity(e.target.value)}
              placeholder="Alexandria" />
            {/* Where you've trained — the source of truth for experience. */}
            <TrainingHistoryEditor
              history={history}
              gyms={gyms}
              onChange={setHistory}
            />

            {/* Read-only: typing a number here and listing three gyms elsewhere
                would give two different answers to the same question. */}
            <div>
              <span className="text-sm font-medium text-ink-700 mb-1.5 block">
                Years of experience
              </span>
              <div className="w-full h-12 px-4 rounded-xl border border-ink-200 bg-ink-100
                              flex items-center text-base text-ink-700">
                {derivedYears} year{derivedYears === 1 ? '' : 's'}
              </div>
              <p className="text-xs text-ink-500 mt-1.5">
                Worked out from the places above. Overlapping years count once.
              </p>
            </div>
            <TextArea label="Bio" value={bio} onChange={e => setBio(e.target.value)}
              placeholder="A short introduction clients will see on your profile" />
            <TextArea label="Experience" value={experienceDescription}
              onChange={e => setExperienceDescription(e.target.value)}
              placeholder="Describe your coaching background and experience" />
            <TextField label="Minimum booking notice (hours)" type="number" min={0} value={minNoticeHours}
              onChange={e => setMinNoticeHours(e.target.value)}
              placeholder="e.g. 24 — leave blank for no minimum" />
          </div>
          {/* Required, so the form can't be saved into a state where the
              derived experience figure has nothing behind it. */}
          <Button fullWidth loading={savingBasics} onClick={handleSaveBasics} className="mt-3"
            disabled={!historyValid}>
            {savingBasics ? 'Saving…' : 'Save Profile'}
          </Button>
        </CollapsibleSection>

        {/* Job offers toggle */}
        <CollapsibleSection title="Gym Job Offers">
          <p className="text-xs text-ink-500 mb-3 pt-3">
            Control whether gyms can send you an invitation to fill an open position.
          </p>
          <div className="flex gap-3">
            <button onClick={() => handleSetBlockJobOffers(false)} disabled={savingJobOffers}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                !blockJobOffers ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900'
              }`}>
              Open to offers
              <span className="block text-xs font-normal text-ink-500 mt-0.5">Gyms can invite you</span>
            </button>
            <button onClick={() => handleSetBlockJobOffers(true)} disabled={savingJobOffers}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                blockJobOffers ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900'
              }`}>
              Blocked
              <span className="block text-xs font-normal text-ink-500 mt-0.5">No new invitations</span>
            </button>
          </div>
        </CollapsibleSection>

        {/* Specialties */}
        <CollapsibleSection title="Specialties">
          <div className="flex flex-wrap gap-2 mb-3 pt-3">
            {allSpecialties.map(s => (
              <button
                key={s.id}
                onClick={() => toggle(s.id)}
                className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                  selected.has(s.id)
                    ? 'bg-brand-fill text-on-fill border-border-brand'
                    : 'border-ink-300 text-ink-700'
                }`}
              >
                {s.name}
              </button>
            ))}
          </div>
          {/* A coach with no specialty is unsearchable — they'd vanish from every
              filtered result and from the client recommendation feed. */}
          {selected.size === 0 && (
            <p className="text-xs text-red-600 mb-2">Pick at least one specialty.</p>
          )}
          <Button fullWidth loading={saving} disabled={selected.size === 0}
            onClick={handleSaveSpecialties}>
            {saving ? 'Saving…' : 'Save Specialties'}
          </Button>
        </CollapsibleSection>

        {/* Certifications */}
        <CollapsibleSection title="Certifications">
          {/* Existing certs */}
          {certs.length > 0 && (
            <div className="space-y-2 mb-4 pt-3">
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
                    {/* The document itself. Clients and gyms could already open
                        a coach's certificate; the coach could not open their
                        own, even though the same pdfData was already on this
                        response — so there was no way to check what had
                        actually been submitted, or why it was rejected. */}
                    {cert.pdfData && (
                      <button
                        onClick={() => setViewingCert(cert)}
                        className="text-xs text-brand font-semibold"
                      >
                        View
                      </button>
                    )}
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
          <div className={`space-y-2 ${certs.length > 0 ? 'pt-2 border-t border-ink-100' : 'pt-3'}`}>
            <p className="text-sm font-medium text-ink-700">Add a certification</p>
            <input
              type="text"
              placeholder="Title (e.g. NSCA-CPT, Level 3 PT)"
              value={certTitle}
              onChange={e => setCertTitle(e.target.value)}
              className="w-full h-11 px-4 rounded-xl border border-ink-300 text-sm outline-none focus:border-border-brand"
            />
            <input
              ref={certFileRef}
              type="file"
              accept=".pdf"
              className="text-sm text-ink-700"
              onChange={e => setCertFileChosen(!!e.target.files?.length)}
            />
            {/* Disabled until a file exists: pressing Upload with nothing
                selected used to return silently, which reads as a dead button. */}
            <Button
              fullWidth
              loading={uploading}
              disabled={!certFileChosen}
              onClick={handleUploadCert}
              className="h-10"
            >
              {uploading ? 'Uploading…' : 'Upload PDF'}
            </Button>
            {!certFileChosen && (
              <p className="text-xs text-ink-500">Choose a PDF to upload.</p>
            )}
          </div>
        </CollapsibleSection>

        {/* Portfolio — transformation photos */}
        <CollapsibleSection title="Portfolio">
          <p className="text-xs text-ink-500 mb-3 pt-3">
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
              className="w-full h-11 px-4 rounded-xl border border-ink-300 text-sm outline-none focus:border-border-brand"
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
                className="accent-brand-fill mt-0.5" />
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
        </CollapsibleSection>

        <ThemeToggle />

        <Button variant="ghost" fullWidth onClick={logout}>
          Sign Out
        </Button>
      </div>

      {viewingCert && (
        <CertModal cert={viewingCert} onClose={() => setViewingCert(null)} />
      )}
    </div>
  )
}

