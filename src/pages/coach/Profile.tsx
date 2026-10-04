import { useEffect, useRef, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import {
  Camera, Check, X, Clock, AlertTriangle, MapPin, Dumbbell, FileText,
  ShoppingCart, Wallet, BadgeCheck, Images, Star, BriefcaseBusiness, Info, ChevronRight,
  BicepsFlexed, Weight, Flower2, PersonStanding, Apple, Move, Baby, Laptop, Bandage, Flame, Target,
} from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { ThemeToggle } from '../../components/ThemeToggle'
import { LanguageToggle } from '../../components/LanguageToggle'
import { Button } from '../../components/Button'
import { Badge, StatusBadge } from '../../components/Badge'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { RejectionModal } from '../../components/RejectionModal'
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
import { MetricStrip, NavRow, SectionLabel } from '../../components/CoachUI'
import { LocationPicker } from '../../components/map/LocationPicker'
import { TrainingHistoryEditor } from '../../components/TrainingHistoryEditor'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { ApiError } from '../../api/client'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'
import type {
  CoachCancellationStatusResponse, CoachProfileResponse, PenaltyChargeResponse, PortfolioPhotoResponse, Specialty, TrainingHistoryEntry, GymResponse,
}  from '../../types'

/** The profile hub plus its sub-screens. Each sub-screen is a history entry
 *  (location.state.view), so the header Back, the phone's Back and a refresh
 *  agree — the pattern Availability and My Progress use. */
type View = 'hub' | 'credit' | 'edit' | 'location' | 'jobOffers' | 'specialties' | 'certs' | 'portfolio'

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
  const location = useLocation()
  const view: View = (location.state as { view?: View } | null)?.view ?? 'hub'
  const openView = (v: View) => navigate(location.pathname, { state: { view: v } })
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
   * the hub. `?section=certifications` is swapped for the certifications
   * sub-screen in place, so Back returns to the screen that sent the coach.
   */
  const [searchParams] = useSearchParams()
  /** Nutrition uploads go through the same review queue as training ones; only
   *  an approved nutrition certificate unlocks diet plans. */
  const [certKind, setCertKind] = useState<CertificationKind>(
    () => (searchParams.get('certKind') === 'NUTRITION' ? 'NUTRITION' : 'TRAINING'))
  const [certFileChosen, setCertFileChosen] = useState(false)
  /** Display only — the upload still reads the file from the input's ref. */
  const [certFileName, setCertFileName] = useState('')
  const [photoFileName, setPhotoFileName] = useState('')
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

  useEffect(() => {
    if (searchParams.get('section') === 'certifications') {
      navigate(location.pathname, { replace: true, state: { view: 'certs' } })
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

  /* Leaving a sub-screen discards what wasn't saved there — the unsaved-changes
     guard has already asked. Without this the profile would stay "dirty" and
     every later tap would ask again. */
  useEffect(() => {
    document.querySelector('.app-scroll')?.scrollTo(0, 0)
    setError(null)
    if (!profile) return
    // Edit Profile now leads on to Specialties etc., so each form is reset
    // whenever its own screen is left, not only on the way back to the hub.
    if (view !== 'edit') {
      setBio(profile.bio ?? '')
      setHistory(profile.trainingHistory ?? [])
      setExperienceDescription(profile.experienceDescription ?? '')
      setCity(profile.city ?? '')
      setMinNoticeHours(profile.minNoticeHours != null ? String(profile.minNoticeHours) : '')
    }
    if (view !== 'specialties') {
      setSelected(new Set(allSpecialties.filter(s => profile.specialtyNames.includes(s.name)).map(s => s.id)))
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [view])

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
      setCertFileName('')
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
      setPhotoFileName('')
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

  const balance = cancellationStatus?.creditBalance ?? 0
  const owed = balance < 0

  const titles: Record<View, string> = {
    hub: t('client.profile.title'),
    credit: t('client.profile.myCredit.title'),
    edit: t('coach.profile.editProfile'),
    location: t('location.sectionTitle'),
    jobOffers: t('coach.profile.jobOffers'),
    specialties: t('coachDetail.specialties'),
    certs: t('coachDetail.certifications'),
    portfolio: t('coachDetail.portfolio'),
  }

  const subtitles: Partial<Record<View, string>> = {
    hub: t('coachUi.profileSubtitle'),
    specialties: t('coachUi.specialties.subtitle'),
    certs: t('coachUi.certs.subtitle'),
    portfolio: t('coachUi.portfolio.subtitle'),
  }

  return (
    <div>
      {unsavedPrompt}
      {showRejection && profile.pendingRejectionReason && (
        <RejectionModal role="coach" reason={profile.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      {view === 'hub'
        ? <TopHeader title={titles.hub} subtitle={subtitles.hub} showBack={false} />
        : <TopHeader title={titles[view]} subtitle={subtitles[view]} backFallback="/coach/profile" />}

      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}

        {view === 'hub' && (
          <>
            {/* Identity. The photo is what clients see on every search result,
                so it's changed right here; the rest of the line opens Edit Profile. */}
            <div className="flex items-center gap-3.5 pb-1">
              <button
                type="button"
                onClick={() => profilePhotoRef.current?.click()}
                disabled={uploadingProfilePhoto}
                aria-label={t(profile.photoImage ? 'coach.profile.changePhoto' : 'coach.profile.addPhotoAria')}
                className="relative w-16 h-16 shrink-0"
              >
                <span className="w-16 h-16 rounded-full overflow-hidden bg-surface-tint-1 flex items-center justify-center
                                 text-2xl font-bold text-brand-strong">
                  {profile.photoImage
                    ? <img src={profile.photoImage} alt="" className="w-full h-full object-cover" />
                    : user?.fullName.charAt(0)}
                </span>
                <span className="absolute -bottom-0.5 -end-0.5 w-6 h-6 rounded-full bg-brand-fill text-on-fill
                                 border-2 border-[var(--color-bg)] flex items-center justify-center">
                  {uploadingProfilePhoto
                    ? <Spinner inline tone="light" />
                    : <Camera className="w-3 h-3" aria-hidden />}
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
              <button type="button" onClick={() => openView('edit')}
                aria-label={t('coach.profile.editProfile')}
                className="flex-1 min-w-0 flex items-center gap-2 text-start active:opacity-70">
                <span className="flex-1 min-w-0">
                  <span className="block text-h2 text-ink-900 break-words">{user?.fullName}</span>
                  {profile.city && (
                    <span className="text-sm text-ink-500 mt-1 inline-flex items-center gap-1">
                      <MapPin className="w-3.5 h-3.5 text-brand shrink-0" aria-hidden /> {profile.city}
                    </span>
                  )}
                </span>
                <StatusBadge status={profile.approvalStatus} />
                <ChevronRight className="w-4 h-4 text-ink-500 rtl-mirror shrink-0" aria-hidden />
              </button>
            </div>

            {/* How clients see you, in three figures (all already on the profile). */}
            <MetricStrip className="mt-5 py-4 border-y border-ink-100" items={[
              { label: t('client.coachDetail.ratingLabel'), value: profile.ratingCount > 0 ? (profile.averageRating ?? 0).toFixed(1) : '–' },
              { label: t('client.coachDetail.ratingsCount'), value: String(profile.ratingCount) },
              { label: t('client.coachDetail.yearsCoaching'), value: profile.experienceYears != null ? String(profile.experienceYears) : '–' },
            ]} />

            <section className="mt-5">
              <GroupLabel>{t('coachUi.section.coaching')}</GroupLabel>
              <NavRow to="/coach/templates" icon={<Dumbbell className="w-[22px] h-[22px]" />}
                label={t('coach.profile.workoutTemplates')} hint={t('coachUi.templatesHint')} />
              {/* Shown to every coach, not just the certified ones: each screen
                  explains where their nutrition certificate stands. */}
              <NavRow to="/coach/diet-plans" icon={<FileText className="w-[22px] h-[22px]" />}
                label={t('coach.profile.dietPlans')} hint={t('coachUi.dietHint')} />
              <NavRow to="/coach/grocery-lists" icon={<ShoppingCart className="w-[22px] h-[22px]" />}
                label={t('coach.profile.groceryLists')} hint={t('coachUi.groceryHint')} />
            </section>

            <section className="mt-5">
              <GroupLabel>{t('coachUi.section.accountOnly')}</GroupLabel>
              <NavRow onClick={() => openView('credit')} icon={<Wallet className="w-[22px] h-[22px]" />}
                label={t('client.profile.myCredit.title')} hint={t('coachUi.creditHint')} />
            </section>

            <section className="mt-5">
              <GroupLabel>{t('coachUi.section.app')}</GroupLabel>
              <div className="divide-y divide-ink-100">
                <LanguageToggle bare />
                <ThemeToggle bare />
              </div>
            </section>

            <Button variant="ghost" fullWidth onClick={logout} className="mt-6">
              {t('common.signOut')}
            </Button>
          </>
        )}

        {/* Saves on tap (handleSetBlockJobOffers sends the stored profile with
            only this flag changed), so there is no Save button here. */}
        {view === 'jobOffers' && (
          <>
            <p className="text-sm text-ink-500 mb-4">{t('coach.profile.jobOffersHint')}</p>
            <div role="radiogroup" aria-label={t('coach.profile.jobOffers')} className="flex gap-3">
              {([[false, 'openToOffers', 'openToOffersHint'], [true, 'blocked', 'blockedHint']] as const).map(([value, label, hint]) => {
                const on = blockJobOffers === value
                return (
                  <button key={label} type="button" role="radio" aria-checked={on}
                    onClick={() => handleSetBlockJobOffers(value)} disabled={savingJobOffers}
                    className={`flex-1 py-3.5 px-3 rounded-2xl border text-sm font-semibold text-center transition-colors disabled:opacity-60 ${
                      on ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-line text-ink-900'
                    }`}>
                    {t(`coach.profile.${label}`)}
                    <span className="block text-xs font-normal text-ink-500 mt-0.5">{t(`coach.profile.${hint}`)}</span>
                  </button>
                )
              })}
            </div>
          </>
        )}

        {view === 'credit' && (
          <>
            {/* The balance is the one thing on this screen; the policy and the
                charges below it are supporting detail. */}
            <div className={`rounded-3xl px-5 pt-5 pb-5 ${owed ? 'bg-red-50' : 'bg-surface-tint-1 dark:bg-ink-100'}`}>
              <div className="flex items-start justify-between gap-3">
                <p className={`text-sm font-semibold ${owed ? 'text-red-700' : 'text-ink-700'}`}>
                  {t(owed ? 'client.credit.amountOwed' : 'client.credit.availableBalance')}
                </p>
                <Wallet className={`w-6 h-6 shrink-0 ${owed ? 'text-red-600' : 'text-brand'}`} aria-hidden />
              </div>
              <p className={`text-[34px] leading-none font-bold tabular-nums mt-2 ${owed ? 'text-red-600' : 'text-ink-900'}`}>
                {fmt.egp(balance)}
              </p>
              {balance > 0 && (
                <Button fullWidth className="mt-5" loading={redeeming} onClick={handleRedeemCredit}>
                  {redeeming ? t('client.credit.redeeming') : t('client.credit.redeem')}
                </Button>
              )}
              {owed && (
                <>
                  <p className="text-xs text-red-700 mt-3">{t('coach.profile.availabilityPaused')}</p>
                  <Button fullWidth className="mt-4"
                    onClick={() => navigate('/coach/penalty-pay', { state: { owed: balance } })}>
                    {t('gym.profile.payNow')}
                  </Button>
                </>
              )}
              {cancellationStatus && cancellationStatus.cancellationStrikes > 0 && (
                <p className={`text-xs mt-3 font-semibold inline-flex items-center gap-1 ${
                  cancellationStatus.flaggedForReview ? 'text-red-600' : 'text-amber-700'
                }`}>
                  <AlertTriangle className="w-3.5 h-3.5" aria-hidden />
                  {t('coach.profile.strikes', { count: cancellationStatus.cancellationStrikes })}
                  {cancellationStatus.flaggedForReview && ` · ${t('coach.profile.flagged')}`}
                </p>
              )}
            </div>

            <section className="mt-7">
              <SectionLabel className="mb-2">{t('coachUi.cancellationPolicy')}</SectionLabel>
              <p className="flex gap-2.5 text-sm text-ink-700 leading-relaxed">
                <Info className="w-4 h-4 text-brand shrink-0 mt-0.5" aria-hidden />
                <span>{t('coach.profile.penaltyExplainer')}</span>
              </p>
            </section>

            <div className="mt-6 space-y-4">
              {user && (
                <PenaltyChargesList charges={compensation} userId={user.id} mode="earned"
                  title={t('gym.profile.compensationReceived')} />
              )}
              {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title={t('coach.profile.cancellationFees')} />}
            </div>
          </>
        )}

        {view === 'edit' && (
          <>
            <section>
              <SectionLabel className="mb-2">{t('coachUi.section.profile')}</SectionLabel>
              <TextField label={t('auth.field.city')} value={city} onChange={e => setCity(e.target.value)}
                placeholder={t('governorate.Alexandria')} />
            </section>

            <section className="mt-7">
              <SectionLabel className="mb-2">{t('coachUi.section.experience')}</SectionLabel>
              {/* Where you've trained — the source of truth for experience. */}
              <TrainingHistoryEditor
                history={history}
                gyms={gyms}
                onChange={setHistory}
              />
              {/* Read-only: typing a number here and listing three gyms elsewhere
                  would give two different answers to the same question. Shown
                  as a figure, not a field, so it doesn't invite typing. */}
              <div className="mt-4 flex items-baseline justify-between gap-3 py-3 border-y border-ink-100">
                <span className="text-sm font-medium text-ink-700">{t('coach.profile.yearsOfExperience')}</span>
                <span className="text-lg font-bold text-ink-900 tabular-nums">
                  {t('coachDetail.years', { count: derivedYears })}
                </span>
              </div>
              <p className="text-xs text-ink-500 mt-1.5">{t('coach.profile.yearsHint')}</p>
            </section>

            <section className="mt-7 space-y-3">
              <SectionLabel className="mb-2">{t('coachUi.section.about')}</SectionLabel>
              <TextArea label={t('auth.field.bio')} value={bio} onChange={e => setBio(e.target.value)}
                placeholder={t('coach.profile.bioPlaceholder')} />
              <TextArea label={t('coachDetail.experience')} value={experienceDescription}
                onChange={e => setExperienceDescription(e.target.value)}
                placeholder={t('coach.profile.experiencePlaceholder')} />
            </section>

            <section className="mt-7">
              <SectionLabel className="mb-2">{t('coachUi.section.booking')}</SectionLabel>
              <TextField label={t('coach.profile.minNotice')} type="number" min={0} value={minNoticeHours}
                onChange={e => setMinNoticeHours(e.target.value)}
                placeholder={t('coach.profile.minNoticePlaceholder')} />
            </section>

            {/* Required, so the form can't be saved into a state where the
                derived experience figure has nothing behind it. */}
            <Button fullWidth loading={savingBasics} onClick={handleSaveBasics} className="mt-7"
              disabled={!historyValid}>
              {savingBasics ? t('common.saving') : t('coach.profile.saveProfile')}
            </Button>

            {/* The rest of the profile clients and gyms see. Each saves on its
                own screen, so they sit below this form's Save, not inside it. */}
            <section className="mt-9">
              <SectionLabel className="mb-1">{t('coachUi.section.professional')}</SectionLabel>
              <NavRow onClick={() => openView('location')} icon={<MapPin className="w-[22px] h-[22px]" />}
                label={t('location.sectionTitle')} />
              <NavRow onClick={() => openView('jobOffers')} icon={<BriefcaseBusiness className="w-[22px] h-[22px]" />}
                label={t('coach.profile.jobOffers')} />
              <NavRow onClick={() => openView('specialties')} icon={<Star className="w-[22px] h-[22px]" />}
                label={t('coachDetail.specialties')} />
              <NavRow onClick={() => openView('certs')} icon={<BadgeCheck className="w-[22px] h-[22px]" />}
                label={t('coachDetail.certifications')} />
              <NavRow onClick={() => openView('portfolio')} icon={<Images className="w-[22px] h-[22px]" />}
                label={t('coachDetail.portfolio')} />
            </section>
          </>
        )}

        {/* Where the coach trains — what clients' distances and Explore's map
            pin are measured from. A gym-employed coach without their own pin
            is shown at their gym (server-side fallback, not a copy). */}
        {view === 'location' && profileId && (
          <LocationPicker
            latitude={profile.locationFromGym ? null : profile.latitude}
            longitude={profile.locationFromGym ? null : profile.longitude}
            hint={profile.locationFromGym && profile.affiliatedGymDisplay
              ? t('location.coachGymFallback', { gym: profile.affiliatedGymDisplay })
              : t('location.coachHint')}
            onSave={req => coachesApi.updateLocation(profileId, req).then(setProfile)}
          />
        )}

        {view === 'specialties' && (
          <>
            <h2 className="text-base font-bold text-ink-900">{t('coachUi.specialties.heading')}</h2>
            <p className="text-sm text-ink-500 mt-1 mb-4">{t('coachUi.specialties.body')}</p>
            <div className="grid grid-cols-2 gap-2.5 mb-4">
              {orderSpecialties(allSpecialties).map(s => {
                const on = selected.has(s.id)
                return (
                  <button
                    key={s.id}
                    type="button"
                    aria-pressed={on}
                    onClick={() => toggle(s.id)}
                    className={`min-h-[64px] flex items-center gap-2.5 px-2.5 py-2 rounded-2xl border text-start transition-colors ${
                      on
                        ? 'border-border-brand bg-surface-tint-1 text-brand'
                        : 'border-line bg-surface text-ink-900'
                    }`}
                  >
                    <span aria-hidden className={`w-10 h-10 shrink-0 rounded-xl flex items-center justify-center text-brand ${
                      on ? '' : 'bg-surface-tint-1'}`}>
                      <SpecialtyIcon name={s.name} />
                    </span>
                    <span className="text-sm font-medium leading-snug">{s.name}</span>
                  </button>
                )
              })}
            </div>
            {/* A coach with no specialty is unsearchable — they'd vanish from every
                filtered result and from the client recommendation feed. */}
            {selected.size === 0 && (
              <p className="text-sm text-red-600 mb-3">{t('coach.profile.pickSpecialty')}</p>
            )}
            <Button fullWidth loading={saving} disabled={selected.size === 0}
              onClick={handleSaveSpecialties}>
              {saving ? t('common.saving') : t('coach.profile.saveSpecialties')}
            </Button>
          </>
        )}

        {view === 'certs' && (
          <>
            <section>
              <h2 className="text-base font-bold text-ink-900">{t('coachUi.certs.yours')}</h2>
              <p className="text-sm text-ink-500 mt-1">{t('coachUi.certs.yoursHint')}</p>
              {certs.length === 0 ? (
                <p className="text-sm text-ink-500 py-4 border-b border-ink-100">{t('coachUi.certs.none')}</p>
              ) : (
                <ul className="mt-2 border-b border-ink-100">
                  {certs.map(cert => (
                    <li key={cert.id} className="flex items-start gap-3 py-4 border-t border-ink-100 first:border-0">
                      <span aria-hidden className="w-11 h-11 shrink-0 rounded-full bg-surface-tint-1 text-brand flex items-center justify-center">
                        <FileText className="w-5 h-5" />
                      </span>
                      <div className="flex-1 min-w-0">
                        <div className="flex items-start justify-between gap-2">
                          <p className="text-[15px] font-semibold text-ink-900 truncate">{cert.title}</p>
                          <Badge tone={certStatusTone(cert.status) as any}>
                            <CertStatusLabel status={cert.status} />
                          </Badge>
                        </div>
                        {/* Which qualification this is matters to the coach: only
                            the nutrition one unlocks diet plans, so an approved
                            training certificate must not read as both. */}
                        <p className="text-xs text-ink-500 mt-0.5">
                          {t(`coach.profile.certKind.${cert.kind ?? 'TRAINING'}`)}
                        </p>
                        {cert.status === 'REJECTED' && cert.rejectionReason && (
                          <p className="text-xs text-red-600 mt-0.5">{t('coach.profile.rejectedReason', { reason: cert.rejectionReason })}</p>
                        )}
                        <div className="flex items-center mt-2 text-sm font-semibold">
                          {/* The coach's own document, so they can check what was
                              submitted and why it was rejected. */}
                          {cert.pdfData && (
                            <>
                              <button onClick={() => setViewingCert(cert)} className="py-2 -my-2 text-brand">
                                {t('common.view')}
                              </button>
                              <span aria-hidden className="w-px h-4 bg-line mx-4" />
                            </>
                          )}
                          <button onClick={() => handleDeleteCert(cert.id)} className="py-2 -my-2 text-red-600">
                            {t('common.remove')}
                          </button>
                        </div>
                      </div>
                    </li>
                  ))}
                </ul>
              )}
            </section>

            <section className="mt-7 space-y-4">
              <div>
                <h2 className="text-base font-bold text-ink-900">{t('coach.profile.addCert')}</h2>
                <p className="text-sm text-ink-500 mt-1">{t('coachUi.certs.addHint')}</p>
              </div>
              <label className="block">
                <span className="text-sm font-medium text-ink-700 mb-1.5 block">{t('coachUi.certs.titleLabel')}</span>
                <input
                  type="text"
                  placeholder={t('coachUi.certs.titlePlaceholder')}
                  value={certTitle}
                  onChange={e => setCertTitle(e.target.value)}
                  className="w-full h-12 px-4 rounded-xl border border-line bg-surface text-base text-ink-900
                             placeholder:text-ink-500 outline-none focus:border-border-brand"
                />
              </label>
              {/* The kind is picked before the file, because it changes what the
                  admin is being asked to approve — and a nutrition certificate
                  filed as a training one silently never unlocks diet plans. */}
              <div>
                <span className="text-sm font-medium text-ink-700 mb-1.5 block">{t('coachUi.certs.typeLabel')}</span>
                <div role="radiogroup" aria-label={t('coachUi.certs.typeLabel')} className="flex gap-2">
                  {(['TRAINING', 'NUTRITION'] as CertificationKind[]).map(k => (
                    <button key={k} type="button" role="radio" aria-checked={certKind === k} onClick={() => setCertKind(k)}
                      className={`flex-1 min-h-[44px] px-2 rounded-full text-[13px] font-semibold border transition-colors ${
                        certKind === k
                          ? 'bg-brand-fill text-on-fill border-transparent'
                          : 'border-line text-ink-900'
                      }`}>
                      {t(`coach.profile.certKind.${k}`)}
                    </button>
                  ))}
                </div>
                {certKind === 'NUTRITION' && (
                  <p className="text-xs text-ink-500 mt-2">{t('coach.profile.nutritionCertHint')}</p>
                )}
              </div>
              <div>
                <span className="text-sm font-medium text-ink-700 mb-1.5 block">{t('coachUi.certs.pdfLabel')}</span>
                <FilePick inputRef={certFileRef} accept=".pdf" label={t('coach.profile.addCert')} fileName={certFileName}
                  onPick={f => { setCertFileChosen(!!f); setCertFileName(f?.name ?? '') }} />
              </div>
              {/* Disabled until a file exists: pressing Upload with nothing
                  selected used to return silently, which reads as a dead button. */}
              <Button fullWidth loading={uploading} disabled={!certFileChosen} onClick={handleUploadCert}>
                {uploading ? t('gym.profile.uploading') : t('coach.profile.uploadPdf')}
              </Button>
              {!certFileChosen && (
                <p className="text-sm text-ink-500">{t('coach.profile.choosePdf')}</p>
              )}
            </section>
          </>
        )}

        {view === 'portfolio' && (
          <>
            <p className="text-sm text-ink-500 pb-5 border-b border-ink-100">{t('coach.profile.portfolioHint')}</p>

            <section className="pt-5 space-y-4">
              <h2 className="text-base font-bold text-ink-900">{t('coach.profile.addPhoto')}</h2>
              <label className="block">
                <span className="text-sm font-medium text-ink-700 mb-1.5 block">{t('coach.profile.captionOptional')}</span>
                <input
                  type="text"
                  placeholder={t('coachUi.portfolio.captionPlaceholder')}
                  value={photoCaption}
                  onChange={e => setPhotoCaption(e.target.value)}
                  className="w-full h-12 px-4 rounded-xl border border-line bg-surface text-base text-ink-900
                             placeholder:text-ink-500 outline-none focus:border-border-brand"
                />
              </label>
              <FilePick inputRef={photoFileRef} accept="image/*" label={t('coach.profile.addPhoto')} fileName={photoFileName}
                bare onPick={f => setPhotoFileName(f?.name ?? '')} />
              <label className="flex items-start gap-3 text-sm text-ink-700">
                <input type="checkbox" checked={consentConfirmed}
                  onChange={e => setConsentConfirmed(e.target.checked)}
                  className="accent-brand-fill mt-0.5 w-5 h-5 shrink-0" />
                <span>{t('coach.profile.consentLabel')}</span>
              </label>
              <Button fullWidth disabled={uploadingPhoto || !consentConfirmed} onClick={handleUploadPhoto}>
                {uploadingPhoto ? t('gym.profile.uploading') : t('coach.profile.uploadPhoto')}
              </Button>
            </section>

            <section className="mt-7 pt-6 border-t border-ink-100">
              <h2 className="text-base font-bold text-ink-900">{t('coachUi.portfolio.yours')}</h2>
              <p className="text-sm text-ink-500 mt-1">{t('coachUi.portfolio.yoursHint')}</p>
              {photos.length === 0 ? (
                <div className="flex flex-col items-center text-center pt-8 pb-4">
                  <span aria-hidden className="w-20 h-20 rounded-full bg-surface-tint-1 text-brand flex items-center justify-center mb-4">
                    <Images className="w-8 h-8" strokeWidth={1.75} />
                  </span>
                  <p className="font-bold text-ink-900">{t('coachUi.portfolio.emptyTitle')}</p>
                  <p className="text-sm text-ink-500 mt-1 max-w-[16rem]">{t('coachUi.portfolio.emptyHint')}</p>
                </div>
              ) : (
                <div className="grid grid-cols-2 gap-2.5 mt-4">
                  {photos.map(photo => (
                    <figure key={photo.id} className="relative rounded-2xl overflow-hidden bg-ink-100">
                      <img src={photo.imageData} alt={photo.caption ?? t('coachDetail.portfolioPhoto')} loading="lazy" decoding="async" className="w-full h-36 object-cover" />
                      {photo.caption && (
                        <figcaption className="text-xs text-ink-700 px-2.5 py-1.5 truncate">{photo.caption}</figcaption>
                      )}
                      <button
                        onClick={() => handleDeletePhoto(photo.id)}
                        aria-label={t('common.remove')}
                        className="absolute top-1.5 end-1.5 bg-white/90 rounded-full w-8 h-8 flex items-center
                                   justify-center text-red-600"
                      >
                        <X className="w-4 h-4" />
                      </button>
                    </figure>
                  ))}
                </div>
              )}
            </section>
          </>
        )}
      </div>

      {viewingCert && (
        <CertModal cert={viewingCert} onClose={() => setViewingCert(null)} />
      )}
    </div>
  )
}

/** Sentence-case group heading on the profile hub (the reference's "Coaching tools"). */
function GroupLabel({ children }: { children: React.ReactNode }) {
  return <h2 className="text-[13px] font-semibold text-ink-700 mb-0.5">{children}</h2>
}

/**
 * A file input dressed as the reference's "Choose File · no file selected"
 * row. The real <input> is kept (visually hidden, still in the label), so the
 * refs the upload handlers read are unchanged. `bare` drops the outer box.
 */
function FilePick({ inputRef, accept, label, fileName, onPick, bare = false }: {
  inputRef: React.RefObject<HTMLInputElement>
  accept: string
  label: string
  fileName: string
  onPick: (file: File | null) => void
  bare?: boolean
}) {
  const { t } = useTranslation()
  return (
    <label className={`flex items-center gap-3 cursor-pointer ${bare ? '' : 'h-14 px-2 rounded-xl border border-line bg-surface'}`}>
      <input ref={inputRef} type="file" accept={accept} aria-label={label} className="sr-only"
        onChange={e => onPick(e.target.files?.[0] ?? null)} />
      <span className="h-10 px-4 rounded-xl bg-ink-100 text-sm font-semibold text-ink-900 inline-flex items-center shrink-0">
        {t('coachUi.chooseFile')}
      </span>
      <span className={`text-sm truncate ${fileName ? 'text-ink-900' : 'text-ink-500'}`}>
        {fileName || t('coachUi.noFile')}
      </span>
    </label>
  )
}

/** The reference's order; a specialty an admin adds later goes at the end. */
const SPECIALTY_ORDER = [
  'General Fitness', 'Strength & Conditioning', 'Weight Loss', 'Yoga', 'Pilates', 'Nutrition Coaching',
  'Mobility & Flexibility', 'Pre/Postnatal Training', 'Online Coaching', 'Rehabilitation Training',
  'CrossFit', 'Padel Conditioning',
]

function orderSpecialties<T extends { name: string }>(list: T[]): T[] {
  const rank = (n: string) => { const i = SPECIALTY_ORDER.indexOf(n); return i < 0 ? SPECIALTY_ORDER.length : i }
  return [...list].sort((a, b) => rank(a.name) - rank(b.name))
}

/** One icon per specialty name; anything unknown (admin-added) gets a target. */
function SpecialtyIcon({ name }: { name: string }) {
  const cls = 'w-5 h-5'
  switch (name) {
    case 'General Fitness': return <Dumbbell className={cls} />
    case 'Strength & Conditioning': return <BicepsFlexed className={cls} />
    case 'Weight Loss': return <Weight className={cls} />
    case 'Yoga': return <Flower2 className={cls} />
    case 'Pilates': return <PersonStanding className={cls} />
    case 'Nutrition Coaching': return <Apple className={cls} />
    case 'Mobility & Flexibility': return <Move className={cls} />
    case 'Pre/Postnatal Training': return <Baby className={cls} />
    case 'Online Coaching': return <Laptop className={cls} />
    case 'Rehabilitation Training': return <Bandage className={cls} />
    case 'CrossFit': return <Flame className={cls} />
    case 'Padel Conditioning': return <RacketIcon className={cls} />
    default: return <Target className={cls} />
  }
}

/** lucide has no racket; drawn on its 24px grid with its stroke settings. */
function RacketIcon({ className }: { className?: string }) {
  return (
    <svg viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth={2} strokeLinecap="round"
      strokeLinejoin="round" className={className} aria-hidden>
      <ellipse cx="14.5" cy="9.5" rx="6" ry="6.5" transform="rotate(45 14.5 9.5)" />
      <path d="M10.2 13.8 4 20" />
      <path d="M3 19l2 2" />
      <circle cx="13" cy="8" r="0.6" fill="currentColor" />
      <circle cx="16" cy="11" r="0.6" fill="currentColor" />
      <circle cx="16" cy="8" r="0.6" fill="currentColor" />
      <circle cx="13" cy="11" r="0.6" fill="currentColor" />
    </svg>
  )
}
