import { useEffect, useRef, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { Camera, Check, X, Clock, AlertTriangle, ChevronRight } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { ThemeToggle } from '../../components/ThemeToggle'
import { LanguageToggle } from '../../components/LanguageToggle'
import { ActiveSessions } from '../../components/ActiveSessions'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, StatusBadge } from '../../components/Badge'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { RejectionModal } from '../../components/RejectionModal'
import { WalletIcon } from '../../components/Icons'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { specialtiesApi } from '../../api/specialties'
import { gymsApi } from '../../api/gyms'
import { fileToScaledDataUrl, isImageFile } from '../../lib/image'
import { mergedYears } from '../../lib/experience'
import { certificationsApi, CertificationResponse, CertificationKind } from '../../api/certifications'
import { CertModal } from '../../components/CertModal'
import { portfolioApi } from '../../api/portfolio'
import { penaltyApi } from '../../api/penalty'
import { PenaltyChargesList } from '../../components/PenaltyChargesList'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { LocationPicker } from '../../components/map/LocationPicker'
import { TrainingHistoryEditor } from '../../components/TrainingHistoryEditor'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { ApiError } from '../../api/client'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'
import type {
  CoachCancellationStatusResponse, CoachProfileResponse, PenaltyChargeResponse, PortfolioPhotoResponse, Specialty, TrainingHistoryEntry, GymResponse,
}  from '../../types'

const certStatusTone = (s: string) =>
  s === 'APPROVED' ? 'teal' : s === 'REJECTED' ? 'red' : 'amber'

function CertStatusLabel({ status }: { status: string }) {
  const { t } = useTranslation()
  if (status === 'APPROVED') return <span className="inline-flex items-center gap-1"><Check className="w-3.5 h-3.5" /> {t('coach.profile.certApproved')}</span>
  if (status === 'REJECTED') return <span className="inline-flex items-center gap-1"><X className="w-3.5 h-3.5" /> {t('coach.profile.certRejected')}</span>
  return <span className="inline-flex items-center gap-1"><Clock className="w-3.5 h-3.5" /> {t('coach.profile.certPending')}</span>
}

export function CoachProfile() {
  const { t } = useTranslation()
  const fmt = useFormat()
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
  /**
   * Both seeded from the query string, so "Upload a nutrition certification"
   * on the locked Diet plans screen lands on the upload itself rather than at
   * the top of a long profile with the form collapsed several sections down.
   * CollapsibleSection scrolls itself into view when it's driven from outside,
   * so arriving with it already open is the whole redirect.
   */
  const [searchParams] = useSearchParams()
  const [certsOpen, setCertsOpen] = useState(
    () => searchParams.get('section') === 'certifications')
  /** Nutrition uploads go through the same review queue as training ones; only
   *  an approved nutrition certificate unlocks diet plans. */
  const [certKind, setCertKind] = useState<CertificationKind>(
    () => (searchParams.get('certKind') === 'NUTRITION' ? 'NUTRITION' : 'TRAINING'))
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
      setError(err instanceof ApiError ? err.message : t('client.credit.redeemFailed'))
    } finally {
      setRedeeming(false)
    }
  }

  async function handleAcknowledgeRejection() {
    if (!profileId) return
    setShowRejection(false)
    const updated = await coachesApi.acknowledgeRejection(profileId)
    showToast(t('gym.profile.dismissed'))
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
      showToast(t('gym.profile.saved'))
      setProfile(updated)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.saveFailed'))
    } finally {
      setSavingBasics(false)
    }
  }

  /** The profile PUT writes every field it is sent, so this sends back what is
   *  stored with only the toggle changed. It used to send the form's state:
   *  empty until the profile loaded, so a tap in that moment cleared bio, city
   *  and notice and replaced training history with nothing — and afterwards it
   *  quietly saved any edits the coach hadn't chosen to save. */
  async function handleSetBlockJobOffers(value: boolean) {
    if (!profileId || !profile) return
    setSavingJobOffers(true)
    setError(null)
    try {
      const updated = await coachesApi.updateProfile(profileId, {
        bio: profile.bio,
        experienceDescription: profile.experienceDescription,
        city: profile.city,
        blockJobOffers: value,
        minNoticeHours: profile.minNoticeHours,
        // trainingHistory omitted: the server leaves the stored list alone.
      })
      showToast(t('gym.profile.saved'))
      setProfile(updated)
      setBlockJobOffers(updated.blockJobOffers)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.settingFailed'))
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
      showToast(t('coach.profile.specialtiesSaved'))
      setProfile(updated)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.profile.specialtiesFailed'))
    } finally {
      setSaving(false)
    }
  }

  /* Unsaved = the basics form or the specialty picks differ from the profile as
     last loaded or saved (`profile` is replaced by every save's response). The
     job-offers toggle saves on tap, and certificate / photo uploads are their
     own actions, so none of those count. */
  const savedSpecialtyIds = profile
    ? allSpecialties.filter(s => profile.specialtyNames.includes(s.name)).map(s => s.id).sort((a, b) => a - b)
    : []
  const dirty = profile !== null && (
    bio.trim() !== (profile.bio ?? '').trim()
    || experienceDescription.trim() !== (profile.experienceDescription ?? '').trim()
    || city.trim() !== (profile.city ?? '').trim()
    || minNoticeHours.trim() !== (profile.minNoticeHours != null ? String(profile.minNoticeHours) : '')
    || JSON.stringify(history) !== JSON.stringify(profile.trainingHistory ?? [])
    || JSON.stringify([...selected].sort((a, b) => a - b)) !== JSON.stringify(savedSpecialtyIds))
  const { prompt: unsavedPrompt } = useUnsavedChangesGuard(dirty)

  async function handleUploadCert() {
    if (!profileId || !certFileRef.current?.files?.[0]) return
    const file = certFileRef.current.files[0]
    setUploading(true)
    setError(null)
    try {
      // The whole data URL, MIME type included — as sign-up sends it. The
      // server has required a `data:` URL since StoredDocumentPolicy
      // (2026-09-01); stripping the prefix got every upload from this screen
      // refused as "must be an inline data URL" (found 2026-09-17).
      const dataUrl = await new Promise<string>((res, rej) => {
        const r = new FileReader()
        r.onload = () => res(r.result as string)
        r.onerror = rej
        r.readAsDataURL(file)
      })
      await certificationsApi.add(profileId, certTitle || file.name, dataUrl, certKind)
      showToast(t('coach.profile.certUploaded'))
      setCertTitle('')
      setCertKind('TRAINING')
      if (certFileRef.current) certFileRef.current.value = ''
      setCertFileChosen(false)
      loadCerts()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.profile.certUploadFailed'))
    } finally {
      setUploading(false)
    }
  }

  async function handleDeleteCert(certId: number) {
    if (!profileId) return
    try {
      await certificationsApi.delete(profileId, certId)
      showToast(t('coach.profile.certDeleted'))
      loadCerts()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.profile.certDeleteFailed'))
    }
  }

  async function handleUploadPhoto() {
    if (!profileId || !photoFileRef.current?.files?.[0]) return
    if (!consentConfirmed) {
      setError(t('coach.profile.needConsent'))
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
      setError(err instanceof ApiError ? err.message : t('coach.profile.photoUploadFailed'))
    } finally {
      setUploadingPhoto(false)
    }
  }

  async function handleUploadProfilePhoto(file: File) {
    if (!profileId) return
    // Same hole the gym cover had — see lib/image.ts.
    if (!isImageFile(file)) {
      setError(t('coach.profile.photoMustBeImage'))
      return
    }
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
      showToast(t('coach.profile.photoUpdated'))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.profile.photoUploadFailed'))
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
      setError(err instanceof ApiError ? err.message : t('coach.profile.photoDeleteFailed'))
    }
  }

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!profile) return (
    <div>
      <TopHeader title={t('client.profile.title')} showBack={false} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      {unsavedPrompt}
      {showRejection && profile.pendingRejectionReason && (
        <RejectionModal role="coach" reason={profile.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      <TopHeader title={t('client.profile.title')} showBack={false} />
      <div className="px-5 space-y-4 pb-6">
        <Card className="flex items-center gap-3">
          {/* The photo is what clients see on every search result, so it's
              edited here on the identity card rather than inside a form. */}
          <button
            type="button"
            onClick={() => profilePhotoRef.current?.click()}
            disabled={uploadingProfilePhoto}
            aria-label={t(profile.photoImage ? 'coach.profile.changePhoto' : 'coach.profile.addPhotoAria')}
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
          <StatusBadge status={profile.approvalStatus} />
        </Card>

        {error && <ErrorBanner message={error} />}
        {/* Workout templates had a route but no way in from the coach's own
            pages — the only entry point was the plan screen for one booking. */}
        <Link to="/coach/messages" className="block">
          <Card padded={false} className="overflow-hidden">
            <div className="w-full flex items-center justify-between px-4 py-3.5">
              <span className="font-semibold text-ink-900">{t('messages.title')}</span>
              <ChevronRight className="w-4 h-4 text-ink-400 rtl-mirror" />
            </div>
          </Card>
        </Link>

        <Link to="/coach/templates" className="block">
          <Card padded={false} className="overflow-hidden">
            <div className="w-full flex items-center justify-between px-4 py-3.5">
              <span className="font-semibold text-ink-900">{t('coach.profile.workoutTemplates')}</span>
              <ChevronRight className="w-4 h-4 text-ink-400 rtl-mirror" />
            </div>
          </Card>
        </Link>

        {/* Shown to every coach, not just the certified ones: the screen itself
            explains where their nutrition certificate stands, which is exactly
            what a coach who hasn't been approved yet needs to see. */}
        <Link to="/coach/diet-plans" className="block">
          <Card padded={false} className="overflow-hidden">
            <div className="w-full flex items-center justify-between px-4 py-3.5">
              <span className="font-semibold text-ink-900">{t('coach.profile.dietPlans')}</span>
              <ChevronRight className="w-4 h-4 text-ink-400 rtl-mirror" />
            </div>
          </Card>
        </Link>

        {/* Same door policy as diet plans: every coach sees it, and the screen
            itself explains where their nutrition certificate stands. */}
        <Link to="/coach/grocery-lists" className="block">
          <Card padded={false} className="overflow-hidden">
            <div className="w-full flex items-center justify-between px-4 py-3.5">
              <span className="font-semibold text-ink-900">{t('coach.profile.groceryLists')}</span>
              <ChevronRight className="w-4 h-4 text-ink-400 rtl-mirror" />
            </div>
          </Card>
        </Link>


        <CollapsibleSection title={t('client.profile.myCredit.title')}>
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
                  <p className="text-sm text-ink-500">{t(owed ? 'client.credit.amountOwed' : 'client.credit.availableBalance')}</p>
                  <p className={`text-3xl font-bold mt-1 ${owed ? 'text-red-600' : 'text-brand'}`}>
                    {fmt.egp(balance)}
                  </p>
                  {balance > 0 && (
                    <Button className="mt-4 px-8" loading={redeeming} onClick={handleRedeemCredit}>
                      {redeeming ? t('client.credit.redeeming') : t('client.credit.redeem')}
                    </Button>
                  )}
                  {owed && (
                    <>
                      <p className="text-xs text-red-600 mt-3 max-w-[15rem]">
                        {t('coach.profile.availabilityPaused')}
                      </p>
                      <Button className="mt-3 px-8"
                        onClick={() => navigate('/coach/penalty-pay', { state: { owed: balance } })}>
                        {t('gym.profile.payNow')}
                      </Button>
                    </>
                  )}
                  {cancellationStatus && cancellationStatus.cancellationStrikes > 0 && (
                    <p className={`text-xs mt-3 font-medium inline-flex items-center gap-1 ${
                      cancellationStatus.flaggedForReview ? 'text-red-600' : 'text-amber-600'
                    }`}>
                      <AlertTriangle className="w-3.5 h-3.5" />
                      {t('coach.profile.strikes', { count: cancellationStatus.cancellationStrikes })}
                      {cancellationStatus.flaggedForReview && ` · ${t('coach.profile.flagged')}`}
                    </p>
                  )}
                </Card>
              )
            })()}

            <Card>
              <p className="text-sm text-ink-700">
                {t('coach.profile.penaltyExplainer')}
              </p>
            </Card>

            {user && (
              <PenaltyChargesList charges={compensation} userId={user.id} mode="earned"
                title={t('gym.profile.compensationReceived')} />
            )}
            {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title={t('coach.profile.cancellationFees')} />}
          </div>
        </CollapsibleSection>

        {/* Basic profile — bio, experience, city (shown on the client-facing profile) */}
        <CollapsibleSection title={t('coach.profile.editProfile')}>
          <div className="pt-3 space-y-3">
            <TextField label={t('auth.field.city')} value={city} onChange={e => setCity(e.target.value)}
              placeholder={t('governorate.Alexandria')} />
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
                {t('coach.profile.yearsOfExperience')}
              </span>
              <div className="w-full h-12 px-4 rounded-xl border border-ink-200 bg-ink-100
                              flex items-center text-base text-ink-700">
                {t('coachDetail.years', { count: derivedYears })}
              </div>
              <p className="text-xs text-ink-500 mt-1.5">
                {t('coach.profile.yearsHint')}
              </p>
            </div>
            <TextArea label={t('auth.field.bio')} value={bio} onChange={e => setBio(e.target.value)}
              placeholder={t('coach.profile.bioPlaceholder')} />
            <TextArea label={t('coachDetail.experience')} value={experienceDescription}
              onChange={e => setExperienceDescription(e.target.value)}
              placeholder={t('coach.profile.experiencePlaceholder')} />
            <TextField label={t('coach.profile.minNotice')} type="number" min={0} value={minNoticeHours}
              onChange={e => setMinNoticeHours(e.target.value)}
              placeholder={t('coach.profile.minNoticePlaceholder')} />
          </div>
          {/* Required, so the form can't be saved into a state where the
              derived experience figure has nothing behind it. */}
          <Button fullWidth loading={savingBasics} onClick={handleSaveBasics} className="mt-3"
            disabled={!historyValid}>
            {savingBasics ? t('common.saving') : t('coach.profile.saveProfile')}
          </Button>
        </CollapsibleSection>

        {/* Where the coach trains — what clients' distances and Explore's map
            pin are measured from. A gym-employed coach without their own pin
            is shown at their gym (server-side fallback, not a copy). */}
        {profile && profileId && (
          <CollapsibleSection title={t('location.sectionTitle')}>
            <div className="pt-3">
              <LocationPicker
                latitude={profile.locationFromGym ? null : profile.latitude}
                longitude={profile.locationFromGym ? null : profile.longitude}
                hint={profile.locationFromGym && profile.affiliatedGymDisplay
                  ? t('location.coachGymFallback', { gym: profile.affiliatedGymDisplay })
                  : t('location.coachHint')}
                onSave={req => coachesApi.updateLocation(profileId, req).then(setProfile)}
              />
            </div>
          </CollapsibleSection>
        )}

        {/* Job offers toggle */}
        <CollapsibleSection title={t('coach.profile.jobOffers')}>
          <p className="text-xs text-ink-500 mb-3 pt-3">
            {t('coach.profile.jobOffersHint')}
          </p>
          <div className="flex gap-3">
            <button onClick={() => handleSetBlockJobOffers(false)} disabled={savingJobOffers || !profile}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                !blockJobOffers ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900'
              }`}>
              {t('coach.profile.openToOffers')}
              <span className="block text-xs font-normal text-ink-500 mt-0.5">{t('coach.profile.openToOffersHint')}</span>
            </button>
            <button onClick={() => handleSetBlockJobOffers(true)} disabled={savingJobOffers || !profile}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                blockJobOffers ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900'
              }`}>
              {t('coach.profile.blocked')}
              <span className="block text-xs font-normal text-ink-500 mt-0.5">{t('coach.profile.blockedHint')}</span>
            </button>
          </div>
        </CollapsibleSection>

        {/* Specialties */}
        <CollapsibleSection title={t('coachDetail.specialties')}>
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
            <p className="text-xs text-red-600 mb-2">{t('coach.profile.pickSpecialty')}</p>
          )}
          <Button fullWidth loading={saving} disabled={selected.size === 0}
            onClick={handleSaveSpecialties}>
            {saving ? t('common.saving') : t('coach.profile.saveSpecialties')}
          </Button>
        </CollapsibleSection>

        {/* Certifications */}
        <CollapsibleSection title={t('coachDetail.certifications')}
          open={certsOpen} onOpenChange={setCertsOpen}>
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
                    {/* Which qualification this is matters to the coach: only
                        the nutrition one unlocks diet plans, so an approved
                        training certificate must not read as both. */}
                    <p className="text-xs text-ink-500 mt-0.5">
                      {t(`coach.profile.certKind.${cert.kind ?? 'TRAINING'}`)}
                    </p>
                    {cert.status === 'REJECTED' && cert.rejectionReason && (
                      <p className="text-xs text-red-600 mt-0.5">{t('coach.profile.rejectedReason', { reason: cert.rejectionReason })}</p>
                    )}
                  </div>
                  <div className="flex items-center gap-2 ms-2">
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
                        className="py-2 -my-2 text-xs text-brand font-semibold"
                      >
                        {t('common.view')}
                      </button>
                    )}
                    <button
                      onClick={() => handleDeleteCert(cert.id)}
                      className="py-2 -my-2 text-xs text-red-600 font-semibold"
                    >
                      {t('common.remove')}
                    </button>
                  </div>
                </div>
              ))}
            </div>
          )}

          {/* Upload new */}
          <div className={`space-y-2 ${certs.length > 0 ? 'pt-2 border-t border-ink-100' : 'pt-3'}`}>
            <p className="text-sm font-medium text-ink-700">{t('coach.profile.addCert')}</p>
            <input
              type="text"
              placeholder={t('coach.profile.certTitlePlaceholder')}
              aria-label={t('coach.profile.certTitlePlaceholder')}
              value={certTitle}
              onChange={e => setCertTitle(e.target.value)}
              className="w-full h-11 px-4 rounded-xl border border-ink-300 text-sm outline-none focus:border-border-brand"
            />
            {/* The kind is picked before the file, because it changes what the
                admin is being asked to approve — and a nutrition certificate
                filed as a training one silently never unlocks diet plans. */}
            <div className="flex gap-2">
              {(['TRAINING', 'NUTRITION'] as CertificationKind[]).map(k => (
                <button key={k} type="button" onClick={() => setCertKind(k)}
                  className={`flex-1 h-10 rounded-pill text-xs font-medium border transition-colors ${
                    certKind === k
                      ? 'bg-brand-fill text-on-fill border-border-brand'
                      : 'border-ink-200 text-ink-600'
                  }`}>
                  {t(`coach.profile.certKind.${k}`)}
                </button>
              ))}
            </div>
            {certKind === 'NUTRITION' && (
              <p className="text-xs text-ink-500">{t('coach.profile.nutritionCertHint')}</p>
            )}
            <input
              ref={certFileRef}
              type="file"
              accept=".pdf"
              aria-label={t('coach.profile.addCert')}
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
              {uploading ? t('gym.profile.uploading') : t('coach.profile.uploadPdf')}
            </Button>
            {!certFileChosen && (
              <p className="text-xs text-ink-500">{t('coach.profile.choosePdf')}</p>
            )}
          </div>
        </CollapsibleSection>

        {/* Portfolio — transformation photos */}
        <CollapsibleSection title={t('coachDetail.portfolio')}>
          <p className="text-xs text-ink-500 mb-3 pt-3">
            {t('coach.profile.portfolioHint')}
          </p>

          {photos.length > 0 && (
            <div className="grid grid-cols-2 gap-2 mb-4">
              {photos.map(photo => (
                <div key={photo.id} className="relative rounded-xl overflow-hidden border border-ink-100">
                  <img src={photo.imageData} alt={photo.caption ?? t('coachDetail.portfolioPhoto')} loading="lazy" decoding="async" className="w-full h-32 object-cover" />
                  {photo.caption && (
                    <p className="text-[11px] text-ink-600 px-2 py-1 truncate">{photo.caption}</p>
                  )}
                  <button
                    onClick={() => handleDeletePhoto(photo.id)}
                    className="absolute top-1 end-1 bg-white/90 rounded-full w-6 h-6 flex items-center
                               justify-center text-red-600 text-xs font-bold"
                  >
                    <X className="w-3.5 h-3.5" />
                  </button>
                </div>
              ))}
            </div>
          )}

          <div className="space-y-2 pt-2 border-t border-ink-100">
            <p className="text-sm font-medium text-ink-700">{t('coach.profile.addPhoto')}</p>
            <input
              type="text"
              placeholder={t('coach.profile.captionOptional')}
              aria-label={t('coach.profile.captionOptional')}
              value={photoCaption}
              onChange={e => setPhotoCaption(e.target.value)}
              className="w-full h-11 px-4 rounded-xl border border-ink-300 text-sm outline-none focus:border-border-brand"
            />
            <input
              ref={photoFileRef}
              type="file"
              accept="image/*"
              aria-label={t('coach.profile.addPhoto')}
              className="text-sm text-ink-700"
            />
            <label className="flex items-start gap-2 text-xs text-ink-700 pt-1">
              <input type="checkbox" checked={consentConfirmed}
                onChange={e => setConsentConfirmed(e.target.checked)}
                className="accent-brand-fill mt-0.5" />
              <span>{t('coach.profile.consentLabel')}</span>
            </label>
            <Button
              fullWidth
              disabled={uploadingPhoto || !consentConfirmed}
              onClick={handleUploadPhoto}
              className="h-10"
            >
              {uploadingPhoto ? t('gym.profile.uploading') : t('coach.profile.uploadPhoto')}
            </Button>
          </div>
        </CollapsibleSection>

        <LanguageToggle />
        <ThemeToggle />
        <ActiveSessions />

        <Button variant="ghost" fullWidth onClick={logout}>
          {t('common.signOut')}
        </Button>
      </div>

      {viewingCert && (
        <CertModal cert={viewingCert} onClose={() => setViewingCert(null)} />
      )}
    </div>
  )
}

