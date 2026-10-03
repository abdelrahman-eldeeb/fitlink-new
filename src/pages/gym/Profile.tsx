import { LocationPicker } from '../../components/map/LocationPicker'
import { useEffect, useRef, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router-dom'
import { Camera, Check, ChevronRight, Info, MapPin, Rotate3d, Wallet } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { ThemeToggle } from '../../components/ThemeToggle'
import { LanguageToggle } from '../../components/LanguageToggle'
import { Button } from '../../components/Button'
import { Card } from '../../components/Card'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { StatusBadge } from '../../components/Badge'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { RejectionModal } from '../../components/RejectionModal'
import { NavRow, SectionLabel } from '../../components/CoachUI'
import { PenaltyChargesList } from '../../components/PenaltyChargesList'
import { SkeletonList } from '../../components/Skeleton'
import { VenueImage } from '../../components/VenueImage'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { penaltyApi } from '../../api/penalty'
import { ApiError } from '../../api/client'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'
import { fileToScaledDataUrl, isImageFile } from '../../lib/image'
import type { GymResponse, PenaltyChargeResponse } from '../../types'

/** The profile hub plus its sub-screens. Each sub-screen is a history entry
 *  (location.state.view), so the header Back, the phone's Back and a refresh
 *  agree — the pattern the coach Profile uses. */
type View = 'hub' | 'credit' | 'details' | 'location'

const GOVERNORATES = [
  'Cairo','Alexandria','Giza','Qalyubia','Port Said','Suez','Ismailia',
  'Sharqia','Dakahlia','Damietta','Gharbia','Monufia','Kafr El Sheikh',
  'Beheira','Matrouh','North Sinai','South Sinai','Red Sea','New Valley',
  'Assiut','Minya','Beni Suef','Faiyum','Sohag','Qena','Aswan','Luxor',
]

export function GymProfile() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user, profileId, logout } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  const view: View = (location.state as { view?: View } | null)?.view ?? 'hub'
  const openView = (v: View) => navigate(location.pathname, { state: { view: v } })
  const [gym, setGym] = useState<GymResponse | null>(null)
  const { showToast } = useToast()
  const [businessName, setBusinessName] = useState('')
  const [buildingNumber, setBuildingNumber] = useState('')
  const [streetName, setStreetName] = useState('')
  const [area, setArea] = useState('')
  const [city, setCity] = useState('')
  const [governorate, setGovernorate] = useState('')
  const [googleMapsUrl, setGoogleMapsUrl] = useState('')
  const [bio, setBio] = useState('')
  const [uploadingCover, setUploadingCover] = useState(false)
  const coverFileRef = useRef<HTMLInputElement>(null)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)
  const [showRejection, setShowRejection] = useState(false)

  // US-62b — class-deactivation penalty ledger
  const [penaltyBalance, setPenaltyBalance] = useState<number | null>(null)
  const [penaltyCharges, setPenaltyCharges] = useState<PenaltyChargeResponse[]>([])
  const [compensation, setCompensation] = useState<PenaltyChargeResponse[]>([])
  const [redeeming, setRedeeming] = useState(false)

  useEffect(() => {
    if (!profileId) return
    gymsApi.getById(profileId).then((g) => {
      setGym(g)
      setBusinessName(g.businessName)
      setBuildingNumber(g.buildingNumber ?? '')
      setStreetName(g.streetName ?? '')
      setArea(g.area ?? '')
      setCity(g.city)
      setGovernorate(g.governorate ?? '')
      setGoogleMapsUrl(g.googleMapsUrl ?? '')
      setBio(g.bio ?? '')
      if (g.pendingRejectionReason) setShowRejection(true)
    })
    penaltyApi.getGymBalance(profileId).then(b => setPenaltyBalance(b.balance)).catch(() => {})
    penaltyApi.listChargesForGym(profileId).then(setPenaltyCharges).catch(() => {})
    penaltyApi.listCompensationForGym(profileId).then(setCompensation).catch(() => {})
  }, [profileId])

  /** Cashes out a positive credit balance, leaving it at zero. */
  async function handleRedeemCredit() {
    if (!profileId) return
    setRedeeming(true)
    setError(null)
    try {
      const { balance } = await penaltyApi.redeemGymCredit(profileId)
      setPenaltyBalance(balance)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('client.credit.redeemFailed'))
    } finally {
      setRedeeming(false)
    }
  }

  async function handleUploadCover(file: File) {
    if (!profileId) return
    // accept="image/*" is only a picker filter — "All Files" gets round it, and
    // a non-image would be stored verbatim as the cover. See lib/image.ts.
    if (!isImageFile(file)) {
      setError(t('gym.profile.coverMustBeImage'))
      return
    }
    setUploadingCover(true)
    setError(null)
    try {
      // Downscaled first — see lib/image.ts for why.
      const coverImage = await fileToScaledDataUrl(file)
      const updated = await gymsApi.updateGym(profileId, {
        businessName, buildingNumber, streetName, area, city, governorate,
        googleMapsUrl: googleMapsUrl || null,
        bio: bio || null,
        coverImage,
      })
      setGym(updated)
      showToast(t('gym.profile.coverUpdated'))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.coverFailed'))
    } finally {
      setUploadingCover(false)
    }
  }

  async function handleAcknowledgeRejection() {
    if (!profileId) return
    setShowRejection(false)
    await gymsApi.acknowledgeRejection(profileId)
    showToast(t('gym.profile.dismissed'))
  }

  async function handleSave(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSaving(true)
    setError(null)
    try {
      const updated = await gymsApi.updateGym(profileId, {
        businessName, buildingNumber, streetName, area, city, governorate,
        // Sent as typed, blanks included. `null` means "leave unchanged" to
        // updateGym, so the old `|| null` made clearing the bio or map link a
        // save that said "saved" and kept the old text (found 2026-09-17 by
        // the unsaved-changes guard, which saw the form and the gym differ).
        googleMapsUrl,
        bio,
      })
      showToast(t('gym.profile.saved'))
      setGym(updated)
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.saveFailed'))
    } finally {
      setSaving(false)
    }
  }

  /* Leaving a sub-screen discards what wasn't saved there — the unsaved-changes
     guard has already asked for the details form. Without this the details
     would stay "dirty" and every later tap would ask again. */
  useEffect(() => {
    document.querySelector('.app-scroll')?.scrollTo(0, 0)
    setError(null)
    if (!gym) return
    if (view !== 'details') {
      setBusinessName(gym.businessName)
      setBuildingNumber(gym.buildingNumber ?? '')
      setStreetName(gym.streetName ?? '')
      setArea(gym.area ?? '')
      setCity(gym.city)
      setGovernorate(gym.governorate ?? '')
      setGoogleMapsUrl(gym.googleMapsUrl ?? '')
      setBio(gym.bio ?? '')
    }
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [view])

  /* Unsaved = the details form differs from the gym as last loaded or saved
     (`gym` is replaced by the save's response). The price, coach-share and
     assignment controls save on their own buttons or taps. */
  const dirty = gym !== null && (
    businessName !== gym.businessName || buildingNumber !== (gym.buildingNumber ?? '')
    || streetName !== (gym.streetName ?? '') || area !== (gym.area ?? '') || city !== gym.city
    || governorate !== (gym.governorate ?? '') || googleMapsUrl !== (gym.googleMapsUrl ?? '')
    || bio !== (gym.bio ?? ''))
  const { prompt: unsavedPrompt } = useUnsavedChangesGuard(dirty)

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!gym) return (
    <div>
      <TopHeader title={t('gym.profile.title')} showBack={false} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  const balance = penaltyBalance ?? 0
  const owed = balance < 0

  const titles: Record<View, string> = {
    hub: t('gym.profile.title'),
    credit: t('client.profile.myCredit.title'),
    details: t('gym.profile.editDetails'),
    location: t('location.sectionTitle'),
  }

  return (
    <div>
      {unsavedPrompt}
      {showRejection && gym.pendingRejectionReason && (
        <RejectionModal role="gym" reason={gym.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      {view === 'hub'
        ? <TopHeader title={titles.hub} showBack={false} />
        : <TopHeader title={titles[view]} backFallback="/gym/profile" />}

      <div className="px-5 pb-8">
        {error && <div className="mb-4"><ErrorBanner message={error} /></div>}

        {view === 'hub' && (
          <>
            {/* Photo header: the cover is what clients see on every venue card, so
                it's edited where its effect is visible rather than buried in a form. */}
            <div className="relative">
              {/* An empty fallback: the avatar below already carries the initial. */}
              <VenueImage name={gym.businessName} image={gym.coverImage} aspect="16/9" fallbackIcon={<span />}>
                <div className="absolute inset-x-0 bottom-0 p-4 flex justify-between items-end gap-3">
                  {/* Like the coach and client profiles: the identity line opens
                      the details — name, address, bio and the map pin. */}
                  <button type="button" onClick={() => openView('details')}
                    aria-label={t('gym.profile.editDetails')}
                    className="min-w-0 flex-1 text-start active:opacity-80">
                    <span className="w-14 h-14 rounded-full bg-white/90 flex items-center justify-center
                                     text-2xl font-bold text-ink-700 mb-2" aria-hidden>
                      {gym.businessName.charAt(0).toUpperCase()}
                    </span>
                    <span className="flex items-center gap-1.5 min-w-0">
                      <span className="font-bold text-white text-lg leading-tight truncate">{gym.businessName}</span>
                      <ChevronRight className="w-5 h-5 text-white shrink-0 rtl-mirror" aria-hidden />
                    </span>
                    <span className="block text-xs text-white/80 mt-0.5 truncate">
                      {t('gym.profile.managedBy', { name: user?.fullName })}
                    </span>
                  </button>
                  <StatusBadge status={gym.approvalStatus} />
                </div>
              </VenueImage>

              <input
                ref={coverFileRef}
                type="file"
                accept="image/*"
                className="hidden"
                onChange={e => {
                  const file = e.target.files?.[0]
                  if (file) handleUploadCover(file)
                  e.target.value = ''
                }}
              />
              <button
                type="button"
                onClick={() => coverFileRef.current?.click()}
                disabled={uploadingCover}
                aria-label={t(gym.coverImage ? 'gym.profile.changeCoverAria' : 'gym.profile.addCoverAria')}
                className="absolute top-3 end-3 h-11 px-4 rounded-pill bg-black/55 backdrop-blur-sm
                           text-white text-xs font-semibold inline-flex items-center gap-1.5
                           transition-colors hover:bg-black/70 disabled:opacity-70"
              >
                {uploadingCover
                  ? <Spinner inline tone="light" />
                  : <Camera className="w-4 h-4" />}
                {uploadingCover ? t('gym.profile.uploading') : t(gym.coverImage ? 'gym.profile.changeCover' : 'gym.profile.addCover')}
              </button>
            </div>

            {/* Card rows with tinted icon tiles, as the owner's drafts and the
                card-style Language / Dark mode rows draw them. Coach packages,
                assignments, payout and the in-person price moved to Coaches
                (owner, 2026-10-03); the tour is the venue's, so it stays. */}
            <div className="mt-4 space-y-3">
              <Card className="py-0">
                <NavRow tile to="/gym/tour" icon={<Rotate3d className="w-5 h-5" />}
                  label={t('gym.profile.tour')} hint={t('gym.profile.tourHint')} />
              </Card>
              <Card className="py-0">
                <NavRow tile onClick={() => openView('credit')} icon={<Wallet className="w-5 h-5" />}
                  label={t('client.profile.myCredit.title')}
                  value={<span className={owed ? 'text-red-600' : undefined}>{fmt.egp(balance)}</span>} />
              </Card>
              <LanguageToggle />
              <ThemeToggle />
            </div>

            <Button variant="ghost" fullWidth onClick={logout} className="mt-6">
              {t('common.signOut')}
            </Button>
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
                {fmt.egp(Math.abs(balance))}
              </p>
              {balance > 0 && (
                <Button fullWidth className="mt-5" loading={redeeming} onClick={handleRedeemCredit}>
                  {redeeming ? t('client.credit.redeeming') : t('client.credit.redeem')}
                </Button>
              )}
              {owed && (
                <>
                  <p className="text-xs text-red-700 mt-3">{t('gym.profile.schedulingPaused')}</p>
                  <Button fullWidth className="mt-4"
                    onClick={() => navigate('/gym/penalty-pay', { state: { owed: balance } })}>
                    {t('gym.profile.payNow')}
                  </Button>
                </>
              )}
            </div>

            <section className="mt-7">
              <SectionLabel className="mb-2">{t('coachUi.cancellationPolicy')}</SectionLabel>
              <p className="flex gap-2.5 text-sm text-ink-700 leading-relaxed">
                <Info className="w-4 h-4 text-brand shrink-0 mt-0.5" aria-hidden />
                <span>{t('gym.profile.penaltyExplainer')}</span>
              </p>
            </section>

            <div className="mt-6 space-y-4">
              {user && (
                <PenaltyChargesList charges={compensation} userId={user.id} mode="earned"
                  title={t('gym.profile.compensationReceived')} />
              )}
              {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title={t('gym.revenue.deactivationPenalties')} />}
            </div>
          </>
        )}

        {view === 'details' && (
          <>
          <form onSubmit={handleSave} className="space-y-3">
            <TextField label={t('auth.field.businessName')} required value={businessName} onChange={(e) => setBusinessName(e.target.value)} />
            <TextField label={t('auth.field.buildingNumber')} required value={buildingNumber} onChange={(e) => setBuildingNumber(e.target.value)} />
            <TextField label={t('auth.field.streetName')} required value={streetName} onChange={(e) => setStreetName(e.target.value)} />
            <TextField label={t('auth.field.area')} required value={area} onChange={(e) => setArea(e.target.value)} />
            <TextField label={t('auth.field.city')} required value={city} onChange={(e) => setCity(e.target.value)} />
            <SelectField label={t('auth.field.governorate')} required value={governorate} onChange={(e) => setGovernorate(e.target.value)}>
              <option value="">{t('auth.field.selectGovernorate')}</option>
              {/* value stays the English name the backend stores. */}
              {GOVERNORATES.map(g => (
                <option key={g} value={g}>{t(`governorate.${g}`, { defaultValue: g })}</option>
              ))}
            </SelectField>
            <TextField
              label={t('auth.field.googleMapsLink')}
              value={googleMapsUrl}
              onChange={(e) => setGoogleMapsUrl(e.target.value)}
              placeholder="https://maps.google.com/…"
            />
            <TextArea
              label={t('auth.field.bio')}
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              placeholder={t('gym.profile.bioPlaceholder')}
            />
            <Button type="submit" fullWidth loading={saving}>
              {saved
                ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> {t('gym.profile.savedLabel')}</span>
                : saving ? t('common.saving') : t('coach.plan.saveChanges')}
            </Button>
          </form>

          {/* The map pin is profile too, but saves on its own screen — so it
              sits below this form's Save, as the coach's Edit Profile does. */}
          <Card className="py-0 mt-6">
            <NavRow tile onClick={() => openView('location')} icon={<MapPin className="w-5 h-5" />}
              label={t('location.sectionTitle')}
              value={gym.latitude == null ? t('client.editProfile.notSet') : undefined} />
          </Card>
          </>
        )}

        {/* The gym's fixed location — what clients' distances and Explore's
            map pins are measured from. Its own save, apart from the form. */}
        {view === 'location' && profileId && (
          <LocationPicker
            latitude={gym.latitude}
            longitude={gym.longitude}
            hint={t('location.gymHint')}
            onSave={req => gymsApi.updateLocation(profileId, req).then(setGym)}
          />
        )}

      </div>
    </div>
  )
}
