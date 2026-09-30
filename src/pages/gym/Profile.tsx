import { LocationPicker } from '../../components/map/LocationPicker'
import { useEffect, useRef, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Link, useNavigate } from 'react-router-dom'
import { Camera, Check, ChevronRight, ClipboardList, Shuffle, View } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { ThemeToggle } from '../../components/ThemeToggle'
import { LanguageToggle } from '../../components/LanguageToggle'
import { ActiveSessions } from '../../components/ActiveSessions'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { StatusBadge } from '../../components/Badge'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { RejectionModal } from '../../components/RejectionModal'
import { WalletIcon } from '../../components/Icons'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { PenaltyChargesList } from '../../components/PenaltyChargesList'
import { SkeletonList } from '../../components/Skeleton'
import { VenueImage } from '../../components/VenueImage'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { sessionTypesApi } from '../../api/sessionTypes'
import { penaltyApi } from '../../api/penalty'
import { ApiError } from '../../api/client'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'
import { fileToScaledDataUrl, isImageFile } from '../../lib/image'
import type {
  CoachProfileResponse, GymResponse, SessionTypeResponse, PenaltyChargeResponse,
} from '../../types'

function SetupLink({
  to, label, description, icon,
}: {
  to: string
  label: string
  description: string
  icon: React.ReactNode
}) {
  return (
    <Link to={to}>
      <Card className="flex items-center gap-3 py-3 hover:shadow-card-md transition-shadow">
        <div className="w-9 h-9 rounded-xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
          {icon}
        </div>
        <div className="min-w-0 flex-1">
          <p className="text-sm font-semibold text-ink-900">{label}</p>
          <p className="text-xs text-ink-500 truncate">{description}</p>
        </div>
        <ChevronRight className="w-4 h-4 text-ink-400 flex-shrink-0 rtl-mirror" />
      </Card>
    </Link>
  )
}

/** The stored value is the gym's cut; the gym edits the coach's side of it. */
function coachShareOf(coach: CoachProfileResponse) {
  return coach.gymRevenueSharePercentage == null
    ? '' : String(100 - coach.gymRevenueSharePercentage)
}

function isIndividualSessionType(name: string) {
  return name.toLowerCase().includes('individual')
}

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
  const [autoAssignCoaches, setAutoAssignCoaches] = useState(true)
  const [savingAssignMode, setSavingAssignMode] = useState(false)

  // Individual-session pricing — gym-affiliated coaches don't set this
  // themselves; the gym sets one blanket in-person price for all of them.
  const [individualSessionType, setIndividualSessionType] = useState<SessionTypeResponse | null>(null)
  const [individualPrice, setIndividualPrice] = useState('')
  const [savingPrice, setSavingPrice] = useState(false)
  const [priceSaved, setPriceSaved] = useState(false)

  // Per-coach revenue split — pick a coach from the dropdown, set what they
  // keep of each session price. Stored server-side as the gym's inverse cut.
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [shareCoachId, setShareCoachId] = useState('')
  const [coachShare, setCoachShare] = useState('')
  const [savingShare, setSavingShare] = useState(false)
  const [shareSaved, setShareSaved] = useState(false)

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
      setAutoAssignCoaches(g.autoAssignCoaches)
      if (g.pendingRejectionReason) setShowRejection(true)
    })
    Promise.all([
      sessionTypesApi.listActive('COACH'),
      sessionTypesApi.getGymPricing(profileId).catch(() => []),
    ]).then(([types, pricing]) => {
      const individual = types.find(t => isIndividualSessionType(t.name)) ?? null
      setIndividualSessionType(individual)
      if (individual) {
        const existing = pricing.find(p => p.sessionTypeId === individual.id)
        setIndividualPrice(existing ? String(existing.priceEgp) : '')
      }
    })
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches).catch(() => {})
    penaltyApi.getGymBalance(profileId).then(b => setPenaltyBalance(b.balance)).catch(() => {})
    penaltyApi.listChargesForGym(profileId).then(setPenaltyCharges).catch(() => {})
    penaltyApi.listCompensationForGym(profileId).then(setCompensation).catch(() => {})
  }, [profileId])

  /** Selecting a coach loads that coach's current split into the editor. */
  function handleSelectShareCoach(value: string) {
    setShareCoachId(value)
    setShareSaved(false)
    const coach = coaches.find(c => String(c.id) === value)
    setCoachShare(coach ? coachShareOf(coach) : '')
  }

  async function handleSaveCoachShare() {
    if (!profileId || !shareCoachId) return
    setSavingShare(true)
    setError(null)
    try {
      const updated = await gymsApi.setCoachSessionShare(
        profileId, Number(shareCoachId), Number(coachShare),
      )
      setCoaches(prev => prev.map(c => (c.id === updated.id ? updated : c)))
      setShareSaved(true)
      setTimeout(() => setShareSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.splitFailed'))
    } finally {
      setSavingShare(false)
    }
  }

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

  async function handleSaveIndividualPrice() {
    if (!profileId || !individualSessionType) return
    setSavingPrice(true)
    setError(null)
    try {
      await sessionTypesApi.saveGymPricing(profileId, [
        { sessionTypeId: individualSessionType.id, priceEgp: parseFloat(individualPrice) },
      ])
      setPriceSaved(true)
      setTimeout(() => setPriceSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.availability.pricingSaveFailed'))
    } finally {
      setSavingPrice(false)
    }
  }

  async function handleSetAutoAssign(value: boolean) {
    if (!profileId) return
    setSavingAssignMode(true)
    setError(null)
    try {
      const updated = await gymsApi.updateGym(profileId, {
        businessName, buildingNumber, streetName, area, city, governorate,
        googleMapsUrl: googleMapsUrl || null,
        bio: bio || null,
        autoAssignCoaches: value,
      })
      showToast(t('gym.profile.saved'))
      setGym(updated)
      setAutoAssignCoaches(updated.autoAssignCoaches)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.settingFailed'))
    } finally {
      setSavingAssignMode(false)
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

  return (
    <div>
      {unsavedPrompt}
      {showRejection && gym.pendingRejectionReason && (
        <RejectionModal role="gym" reason={gym.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      <TopHeader title={t('gym.profile.title')} showBack={false} />
      <div className="px-5 space-y-4">
        {/* Photo header: the cover is what clients see on every venue card, so
            it's edited where its effect is visible rather than buried in a form. */}
        <div className="relative">
          <VenueImage name={gym.businessName} image={gym.coverImage} aspect="16/9">
            <div className="absolute inset-x-0 bottom-0 p-4 flex justify-between items-end gap-3">
              <div className="min-w-0">
                <p className="font-bold text-white text-lg leading-tight truncate">
                  {gym.businessName}
                </p>
                <p className="text-xs text-white/80 mt-0.5 truncate">
                  {t('gym.profile.managedBy', { name: user?.fullName })}
                </p>
              </div>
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

        {error && <ErrorBanner message={error} />}

        {/* Setup rather than daily numbers, so these sit with the gym's own
            details instead of competing with the dashboard's four metrics. */}
        <CollapsibleSection title={t('gym.profile.manage')}>
          <div className="pt-3 space-y-2">
            <SetupLink to="/gym/packages" label={t('gym.profile.coachPackages')}
              description={t('gym.profile.coachPackagesHint')}
              icon={<ClipboardList className="w-[18px] h-[18px] text-brand" />} />
            <SetupLink to="/gym/pending-assignments" label={t('gym.profile.randomAssignments')}
              description={t('gym.profile.randomAssignmentsHint')}
              icon={<Shuffle className="w-[18px] h-[18px] text-brand" />} />
            <SetupLink to="/gym/tour" label={t('gym.profile.tour')}
              description={t('gym.profile.tourHint')}
              icon={<View className="w-[18px] h-[18px] text-brand" />} />
          </div>
        </CollapsibleSection>

        <CollapsibleSection title={t('client.profile.myCredit.title')}>
          <div className="pt-3 space-y-4">
            {(() => {
              const balance = penaltyBalance ?? 0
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
                    {fmt.egp(Math.abs(balance))}
                  </p>
                  {balance > 0 && (
                    <Button className="mt-4 px-8" loading={redeeming} onClick={handleRedeemCredit}>
                      {redeeming ? t('client.credit.redeeming') : t('client.credit.redeem')}
                    </Button>
                  )}
                  {owed && (
                    <>
                      <p className="text-xs text-red-600 mt-3 max-w-[15rem]">
                        {t('gym.profile.schedulingPaused')}
                      </p>
                      <Button className="mt-3 px-8"
                        onClick={() => navigate('/gym/penalty-pay', { state: { owed: balance } })}>
                        {t('gym.profile.payNow')}
                      </Button>
                    </>
                  )}
                </Card>
              )
            })()}

            <Card>
              <p className="text-sm text-ink-700">
                {t('gym.profile.penaltyExplainer')}
              </p>
            </Card>

            {user && (
              <PenaltyChargesList charges={compensation} userId={user.id} mode="earned"
                title={t('gym.profile.compensationReceived')} />
            )}
            {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title={t('gym.revenue.deactivationPenalties')} />}
          </div>
        </CollapsibleSection>

        <CollapsibleSection title={t('gym.profile.editDetails')}>
          <form onSubmit={handleSave} className="space-y-3 pt-3">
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
        </CollapsibleSection>

        {/* The gym's fixed location — what clients' distances and Explore's
            map pins are measured from. Its own save, apart from the form. */}
        {gym && profileId && (
          <CollapsibleSection title={t('location.sectionTitle')}>
            <div className="pt-3">
              <LocationPicker
                latitude={gym.latitude}
                longitude={gym.longitude}
                hint={t('location.gymHint')}
                onSave={req => gymsApi.updateLocation(profileId, req).then(setGym)}
              />
            </div>
          </CollapsibleSection>
        )}

        <CollapsibleSection title={t('gym.profile.coachAssignment')}>
          <p className="text-xs text-ink-500 mb-3 pt-3">
            {t('gym.profile.coachAssignmentHint')}
          </p>
          <div className="flex gap-3">
            <button onClick={() => handleSetAutoAssign(true)} disabled={savingAssignMode}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                autoAssignCoaches ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900'
              }`}>
              {t('gym.profile.autoAssign')}
              <span className="block text-xs font-normal text-ink-500 mt-0.5">{t('gym.profile.autoAssignHint')}</span>
            </button>
            <button onClick={() => handleSetAutoAssign(false)} disabled={savingAssignMode}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                !autoAssignCoaches ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-900'
              }`}>
              {t('gym.profile.manual')}
              <span className="block text-xs font-normal text-ink-500 mt-0.5">{t('gym.profile.manualHint')}</span>
            </button>
          </div>
        </CollapsibleSection>

        {individualSessionType && (
          <CollapsibleSection title={t('gym.profile.individualPricing')}>
            <p className="text-xs text-ink-500 mb-3 pt-3">
              {t('gym.profile.individualPricingHint')}
            </p>
            <div className="flex items-center gap-3">
              <span className="text-xs text-ink-400">{t('coach.availability.currencyPrefix')}</span>
              <input type="number" min="0" step="0.01"
                value={individualPrice}
                onChange={(e) => setIndividualPrice(e.target.value)}
                placeholder="0.00"
                className="flex-1 h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
            </div>
            <Button fullWidth className="mt-3" disabled={savingPrice || !individualPrice}
              onClick={handleSaveIndividualPrice}>
              {priceSaved
                ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> {t('gym.profile.savedLabel')}</span>
                : savingPrice ? t('common.saving') : t('coach.availability.savePricing')}
            </Button>
          </CollapsibleSection>
        )}

        <CollapsibleSection title={t('gym.profile.payout')}>
          <p className="text-xs text-ink-500 mb-3 pt-3">
            {t('gym.profile.payoutHint')}
          </p>

          {coaches.length === 0 ? (
            <p className="text-sm text-ink-500">
              {t('gym.profile.noCoachesYet')}
            </p>
          ) : (
            <div className="space-y-3">
              <SelectField label={t('gym.assignments.coach')} value={shareCoachId}
                onChange={e => handleSelectShareCoach(e.target.value)}>
                <option value="">{t('gym.profile.selectCoach')}</option>
                {coaches.map(c => (
                  <option key={c.id} value={c.id}>
                    {c.fullName}
                    {c.gymRevenueSharePercentage != null
                      && ` — ${t('gym.profile.keepsPercent', { percent: 100 - c.gymRevenueSharePercentage })}`}
                  </option>
                ))}
              </SelectField>

              {shareCoachId && (
                <>
                  <div>
                    <label className="text-xs font-medium text-ink-700 mb-1 block">
                      {t('gym.profile.coachKeeps')}
                    </label>
                    <div className="flex items-center gap-3">
                      <input type="number" min="0" max="100" step="1"
                        value={coachShare}
                        onChange={e => { setCoachShare(e.target.value); setShareSaved(false) }}
                        placeholder={t('gym.profile.percentPlaceholder')}
                        className="flex-1 h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand" />
                      <span className="text-xs text-ink-400">{t('gym.profile.perSession')}</span>
                    </div>
                  </div>

                  {/* Grounds the percentage in the gym's own in-person price */}
                  {coachShare !== '' && Number(coachShare) >= 0 && Number(coachShare) <= 100
                    && individualPrice !== '' && (
                    <p className="text-xs text-ink-500">
                      {t('gym.profile.splitExample', {
                        total: fmt.egp(parseFloat(individualPrice)),
                        coach: fmt.egp(parseFloat(individualPrice) * Number(coachShare) / 100),
                        gym: fmt.egp(parseFloat(individualPrice) * (100 - Number(coachShare)) / 100),
                      })}
                    </p>
                  )}

                  <Button fullWidth disabled={
                    savingShare || coachShare === ''
                    || Number(coachShare) < 0 || Number(coachShare) > 100
                  } onClick={handleSaveCoachShare}>
                    {shareSaved
                      ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> {t('gym.profile.savedLabel')}</span>
                      : savingShare ? t('common.saving') : t('gym.profile.saveSplit')}
                  </Button>
                </>
              )}
            </div>
          )}
        </CollapsibleSection>

        <LanguageToggle />
        <ThemeToggle />
        <ActiveSessions />

        <Button variant="ghost" fullWidth onClick={logout}>{t('common.signOut')}</Button>
      </div>
    </div>
  )
}
