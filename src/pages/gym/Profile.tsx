import { useEffect, useRef, useState } from 'react'
import { Link } from 'react-router-dom'
import { Camera, Check, ChevronRight, ClipboardList, Shuffle, View } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { Badge, statusTone } from '../../components/Badge'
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
import { fileToScaledDataUrl } from '../../lib/image'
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
        <div className="w-9 h-9 rounded-xl bg-teal-50 flex items-center justify-center flex-shrink-0">
          {icon}
        </div>
        <div className="min-w-0 flex-1">
          <p className="text-sm font-semibold text-ink-900">{label}</p>
          <p className="text-xs text-ink-500 truncate">{description}</p>
        </div>
        <ChevronRight className="w-4 h-4 text-ink-400 flex-shrink-0" />
      </Card>
    </Link>
  )
}

/** The stored value is the gym's cut; the gym edits the coach's side of it. */
function coachShareOf(coach: CoachProfileResponse) {
  return coach.gymRevenueSharePercentage == null
    ? '' : String(100 - coach.gymRevenueSharePercentage)
}

function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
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
  const { user, profileId, logout } = useAuth()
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
  const [payingOff, setPayingOff] = useState(false)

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
      setError(err instanceof ApiError ? err.message : 'Could not save the payout split.')
    } finally {
      setSavingShare(false)
    }
  }

  /** Settles a negative balance. Debt blocks scheduling classes, so this is
   *  the way back rather than a convenience. */
  async function handlePayOff() {
    if (!profileId) return
    setPayingOff(true)
    setError(null)
    try {
      const { balance } = await penaltyApi.payOffGym(profileId)
      setPenaltyBalance(balance)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not settle your balance.')
    } finally {
      setPayingOff(false)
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
      setError(err instanceof ApiError ? err.message : 'Could not redeem your credit.')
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
      setError(err instanceof ApiError ? err.message : 'Could not save pricing.')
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
      showToast('Profile saved')
      setGym(updated)
      setAutoAssignCoaches(updated.autoAssignCoaches)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save this setting.')
    } finally {
      setSavingAssignMode(false)
    }
  }

  async function handleUploadCover(file: File) {
    if (!profileId) return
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
      showToast('Cover photo updated')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not upload the cover photo.')
    } finally {
      setUploadingCover(false)
    }
  }

  async function handleAcknowledgeRejection() {
    if (!profileId) return
    setShowRejection(false)
    await gymsApi.acknowledgeRejection(profileId)
    showToast('Dismissed')
  }

  async function handleSave(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSaving(true)
    setError(null)
    try {
      const updated = await gymsApi.updateGym(profileId, {
        businessName, buildingNumber, streetName, area, city, governorate,
        googleMapsUrl: googleMapsUrl || null,
        bio: bio || null,
      })
      showToast('Profile saved')
      setGym(updated)
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save profile.')
    } finally {
      setSaving(false)
    }
  }

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!gym) return (
    <div>
      <TopHeader title="Gym Profile" showBack={false} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      {showRejection && gym.pendingRejectionReason && (
        <RejectionModal role="gym" reason={gym.pendingRejectionReason} onAcknowledge={handleAcknowledgeRejection} />
      )}
      <TopHeader title="Gym Profile" showBack={false} />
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
                  Managed by {user?.fullName}
                </p>
              </div>
              <Badge tone={statusTone(gym.approvalStatus)}>{gym.approvalStatus}</Badge>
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
            aria-label={gym.coverImage ? 'Change cover photo' : 'Add cover photo'}
            className="absolute top-3 right-3 h-11 px-4 rounded-pill bg-black/55 backdrop-blur-sm
                       text-white text-xs font-semibold inline-flex items-center gap-1.5
                       transition-colors hover:bg-black/70 disabled:opacity-70"
          >
            {uploadingCover
              ? <Spinner inline tone="light" />
              : <Camera className="w-4 h-4" />}
            {uploadingCover ? 'Uploading…' : gym.coverImage ? 'Change cover' : 'Add cover'}
          </button>
        </div>

        {error && <ErrorBanner message={error} />}

        {/* Setup rather than daily numbers, so these sit with the gym's own
            details instead of competing with the dashboard's four metrics. */}
        <CollapsibleSection title="Manage">
          <div className="pt-3 space-y-2">
            <SetupLink to="/gym/packages" label="Coach packages"
              description="Session bundles clients can buy from your coaches"
              icon={<ClipboardList className="w-[18px] h-[18px] text-teal-600" />} />
            <SetupLink to="/gym/pending-assignments" label="Random assignments"
              description="Bookings waiting for you to pick the coach"
              icon={<Shuffle className="w-[18px] h-[18px] text-teal-600" />} />
            <SetupLink to="/gym/tour" label="360° tour"
              description="Panorama photos shown on your venue page"
              icon={<View className="w-[18px] h-[18px] text-teal-600" />} />
          </div>
        </CollapsibleSection>

        <CollapsibleSection title="My Credit">
          <div className="pt-3 space-y-4">
            {(() => {
              const balance = penaltyBalance ?? 0
              const owed = balance < 0
              return (
                <Card className="flex flex-col items-center text-center py-8">
                  <div className={`w-14 h-14 rounded-full flex items-center justify-center mb-3 ${
                    owed ? 'bg-red-50' : 'bg-teal-50'
                  }`}>
                    <WalletIcon active size={26} />
                  </div>
                  <p className="text-sm text-ink-500">{owed ? 'Amount Owed' : 'Available Balance'}</p>
                  <p className={`text-3xl font-bold mt-1 ${owed ? 'text-red-600' : 'text-teal-700'}`}>
                    {formatEGP(Math.abs(balance))}
                  </p>
                  {balance > 0 && (
                    <Button className="mt-4 px-8" loading={redeeming} onClick={handleRedeemCredit}>
                      {redeeming ? 'Redeeming…' : 'Redeem'}
                    </Button>
                  )}
                  {owed && (
                    <>
                      <p className="text-xs text-red-600 mt-3 max-w-[15rem]">
                        Scheduling classes is paused until this is settled.
                      </p>
                      <Button className="mt-3 px-8" loading={payingOff} onClick={handlePayOff}>
                        {payingOff ? 'Paying…' : 'Pay now'}
                      </Button>
                    </>
                  )}
                </Card>
              )
            })()}

            <Card>
              <p className="text-sm text-ink-700">
                Deactivating a scheduled class within 2 hours of its start time incurs a flat EGP 100
                penalty, deducted from this balance. If a deactivation was justified, you can appeal
                any charge below.
              </p>
            </Card>

            {user && (
              <PenaltyChargesList charges={compensation} userId={user.id} mode="earned"
                title="Compensation Received" />
            )}
            {user && <PenaltyChargesList charges={penaltyCharges} userId={user.id} title="Deactivation Penalties" />}
          </div>
        </CollapsibleSection>

        <CollapsibleSection title="Edit details">
          <form onSubmit={handleSave} className="space-y-3 pt-3">
            <TextField label="Business name" required value={businessName} onChange={(e) => setBusinessName(e.target.value)} />
            <TextField label="Building number" required value={buildingNumber} onChange={(e) => setBuildingNumber(e.target.value)} />
            <TextField label="Street name" required value={streetName} onChange={(e) => setStreetName(e.target.value)} />
            <TextField label="Area / District" required value={area} onChange={(e) => setArea(e.target.value)} />
            <TextField label="City" required value={city} onChange={(e) => setCity(e.target.value)} />
            <SelectField label="Governorate" required value={governorate} onChange={(e) => setGovernorate(e.target.value)}>
              <option value="">Select…</option>
              {GOVERNORATES.map(g => <option key={g} value={g}>{g}</option>)}
            </SelectField>
            <TextField
              label="Google Maps link (optional)"
              value={googleMapsUrl}
              onChange={(e) => setGoogleMapsUrl(e.target.value)}
              placeholder="https://maps.google.com/…"
            />
            <TextArea
              label="Bio"
              value={bio}
              onChange={(e) => setBio(e.target.value)}
              placeholder="A brief introduction clients will see on your gym's profile"
            />
            <Button type="submit" fullWidth loading={saving}>
              {saved
                ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
                : saving ? 'Saving…' : 'Save Changes'}
            </Button>
          </form>
        </CollapsibleSection>

        <CollapsibleSection title="Coach Assignment">
          <p className="text-xs text-ink-500 mb-3 pt-3">
            How should sessions and classes get a coach when a client doesn't pick one,
            or when you don't assign one at class creation?
          </p>
          <div className="flex gap-3">
            <button onClick={() => handleSetAutoAssign(true)} disabled={savingAssignMode}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                autoAssignCoaches ? 'border-teal-600 bg-teal-50 text-teal-700' : 'border-ink-200 text-ink-900'
              }`}>
              Auto-assign
              <span className="block text-xs font-normal text-ink-500 mt-0.5">Random, instantly</span>
            </button>
            <button onClick={() => handleSetAutoAssign(false)} disabled={savingAssignMode}
              className={`flex-1 py-3 rounded-card border-2 text-sm font-semibold transition-colors ${
                !autoAssignCoaches ? 'border-teal-600 bg-teal-50 text-teal-700' : 'border-ink-200 text-ink-900'
              }`}>
              Manual
              <span className="block text-xs font-normal text-ink-500 mt-0.5">I'll choose</span>
            </button>
          </div>
        </CollapsibleSection>

        {individualSessionType && (
          <CollapsibleSection title="Individual Session Pricing">
            <p className="text-xs text-ink-500 mb-3 pt-3">
              This is the in-person price for all of your affiliated coaches — they can still
              set their own price for online sessions.
            </p>
            <div className="flex items-center gap-3">
              <span className="text-xs text-ink-400">EGP</span>
              <input type="number" min="0" step="0.01"
                value={individualPrice}
                onChange={(e) => setIndividualPrice(e.target.value)}
                placeholder="0.00"
                className="flex-1 h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-teal-500" />
            </div>
            <Button fullWidth className="mt-3" disabled={savingPrice || !individualPrice}
              onClick={handleSaveIndividualPrice}>
              {priceSaved
                ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
                : savingPrice ? 'Saving…' : 'Save Pricing'}
            </Button>
          </CollapsibleSection>
        )}

        <CollapsibleSection title="Coach Session Payout">
          <p className="text-xs text-ink-500 mb-3 pt-3">
            Pick one of your coaches and set what they keep of each session price.
            Your gym keeps the rest. This applies to every session they're paid for,
            including online sessions they price themselves.
          </p>

          {coaches.length === 0 ? (
            <p className="text-sm text-ink-500">
              No affiliated coaches yet — hire a coach first and they'll appear here.
            </p>
          ) : (
            <div className="space-y-3">
              <SelectField label="Coach" value={shareCoachId}
                onChange={e => handleSelectShareCoach(e.target.value)}>
                <option value="">Select a coach…</option>
                {coaches.map(c => (
                  <option key={c.id} value={c.id}>
                    {c.fullName}
                    {c.gymRevenueSharePercentage != null
                      && ` — keeps ${100 - c.gymRevenueSharePercentage}%`}
                  </option>
                ))}
              </SelectField>

              {shareCoachId && (
                <>
                  <div>
                    <label className="text-xs font-medium text-ink-700 mb-1 block">
                      Coach keeps
                    </label>
                    <div className="flex items-center gap-3">
                      <input type="number" min="0" max="100" step="1"
                        value={coachShare}
                        onChange={e => { setCoachShare(e.target.value); setShareSaved(false) }}
                        placeholder="e.g. 60"
                        className="flex-1 h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-teal-500" />
                      <span className="text-xs text-ink-400">% per session</span>
                    </div>
                  </div>

                  {/* Grounds the percentage in the gym's own in-person price */}
                  {coachShare !== '' && Number(coachShare) >= 0 && Number(coachShare) <= 100
                    && individualPrice !== '' && (
                    <p className="text-xs text-ink-500">
                      On an {formatEGP(parseFloat(individualPrice))} individual session, the coach
                      gets {formatEGP(parseFloat(individualPrice) * Number(coachShare) / 100)} and
                      your gym keeps {formatEGP(parseFloat(individualPrice) * (100 - Number(coachShare)) / 100)}.
                    </p>
                  )}

                  <Button fullWidth disabled={
                    savingShare || coachShare === ''
                    || Number(coachShare) < 0 || Number(coachShare) > 100
                  } onClick={handleSaveCoachShare}>
                    {shareSaved
                      ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
                      : savingShare ? 'Saving…' : 'Save Split'}
                  </Button>
                </>
              )}
            </div>
          )}
        </CollapsibleSection>

        <Button variant="ghost" fullWidth onClick={logout}>Sign Out</Button>
      </div>
    </div>
  )
}
