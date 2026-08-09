import { useEffect, useState } from 'react'
import {
  Calendar, CreditCard, Banknote, Check, Wallet, MapPin,
  User, Star, ClipboardList, CalendarDays, Shuffle, View,
} from 'lucide-react'
import { useParams, useNavigate, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { StarRating } from '../../components/StarRating'
import { PromoCodeField } from '../../components/PromoCodeField'
import { useToast } from '../../components/Toast'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import { ratingsApi } from '../../api/ratings'
import { membershipsApi } from '../../api/memberships'
import { packagesApi } from '../../api/packages'
import { bookingsApi } from '../../api/bookings'
import { waitlistApi } from '../../api/waitlist'
import { ApiError } from '../../api/client'
import { ErrorModal } from '../../components/ErrorModal'
import { isUnpaidFeeError, UNPAID_FEE_MODAL } from '../../lib/blockingErrors'
import type {
  ClassScheduleResponse, GymResponse, GymRatingResponse, MembershipTierResponse,
  CoachProfileResponse, CoachPackageResponse, CoachRatingResponse, PackageRatingResponse,
  AvailabilitySlotResponse, ClientMembershipResponse, ClientPackageResponse, GymAreaResponse,
} from '../../types'

type PayMethod = 'VISA' | 'CASH'
type Panel = 'PROFILE' | 'REVIEWS' | 'MEMBERSHIPS' | 'CLASSES' | 'BOOK' | 'TOUR'

/** Guards the ?panel= deep link so an unknown value opens nothing rather than
 *  putting the page into a state that renders no content. */
const PANEL_KEYS: Panel[] = ['PROFILE', 'REVIEWS', 'MEMBERSHIPS', 'CLASSES', 'BOOK', 'TOUR']
type CoachChoice = number | 'RANDOM'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

function InfoRow({ label, value }: { label: string; value: string | null | undefined }) {
  if (!value) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-right max-w-[65%]">{value}</span>
    </div>
  )
}

export function ClientGymDetail() {
  const { gymId } = useParams()
  const navigate  = useNavigate()
  const { profileId } = useAuth()

  const [gym,     setGym]     = useState<GymResponse | null>(null)
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [reviews, setReviews] = useState<GymRatingResponse[]>([])
  const [tiers,   setTiers]   = useState<MembershipTierResponse[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [gymPackages, setGymPackages] = useState<CoachPackageResponse[]>([])
  const [coachReviews, setCoachReviews] = useState<CoachRatingResponse[]>([])
  const [packageReviews, setPackageReviews] = useState<PackageRatingResponse[]>([])
  const [ownedMemberships, setOwnedMemberships] = useState<ClientMembershipResponse[]>([])
  const [ownedPackages, setOwnedPackages] = useState<ClientPackageResponse[]>([])
  const [tourAreas, setTourAreas] = useState<GymAreaResponse[]>([])
  const [error,   setError]   = useState<string | null>(null)
  // Blocked by something fixed on another screen — gets a modal, not a banner.
  const [feeBlocked, setFeeBlocked] = useState(false)
  const { showToast } = useToast()
  /* Deep-linkable: Home's "Book a class" sends members straight here with
     ?panel=classes, so they land on the timetable rather than on a profile they
     then have to navigate out of. */
  const [searchParams] = useSearchParams()
  const [activePanel, setActivePanel] = useState<Panel | null>(() => {
    const requested = searchParams.get('panel')?.toUpperCase()
    return requested && PANEL_KEYS.includes(requested as Panel) ? (requested as Panel) : null
  })

  // Payment method modal state
  const [payModal,   setPayModal]   = useState<ClassScheduleResponse | null>(null)
  const [payMethod,  setPayMethod]  = useState<PayMethod>('VISA')
  const [registering, setRegistering] = useState<number | null>(null)

  // Membership/package purchase modal state
  const [buyingTier, setBuyingTier] = useState<MembershipTierResponse | null>(null)
  const [buyingPackage, setBuyingPackage] = useState<CoachPackageResponse | null>(null)
  const [purchasePayMethod, setPurchasePayMethod] = useState<'VISA' | 'CASH'>('VISA')
  const [purchasing, setPurchasing] = useState(false)
  const [purchaseError, setPurchaseError] = useState<string | null>(null)
  const [purchasePromo, setPurchasePromo] = useState<{ code: string; discountAmount: number; finalAmount: number } | null>(null)
  const [membershipCoach, setMembershipCoach] = useState<CoachChoice>('RANDOM')

  // Book a Session state — gym-context sessions are always in-person. Slots
  // from every affiliated coach are always merged and shown anonymously;
  // the client picks Random vs. a specific coach on the Confirm Booking
  // page instead, after they've already picked a date/time.
  const [bookSlots, setBookSlots] = useState<{ slot: AvailabilitySlotResponse; coachId: number }[]>([])
  const [selectedDate, setSelectedDate] = useState<string | null>(null)

  // US-43a — classes the client has already joined the waitlist for, so the
  // button reflects it immediately without re-fetching the class list.
  const [waitlistedClassIds, setWaitlistedClassIds] = useState<Set<number>>(new Set())
  const [joiningWaitlistId, setJoiningWaitlistId] = useState<number | null>(null)


  async function loadClasses() {
    if (!gymId) return
    const list = await schedulesApi.listUpcoming(Number(gymId)).catch(() => [])
    const now = new Date()
    setClasses(list.filter(c =>
      c.isActive !== false && new Date(`${c.classDate}T${String(c.startTime).slice(0,5)}`) > now
    ))
  }

  useEffect(() => {
    if (!gymId) return
    const id = Number(gymId)
    gymsApi.getById(id).then(setGym)
    loadClasses()
    ratingsApi.listGymRatings(id).then(setReviews).catch(() => {})
    membershipsApi.listForGym(id).then(list => setTiers(list.filter(t => t.isActive))).catch(() => {})
    gymsApi.listAffiliatedCoaches(id).then(setCoaches).catch(() => {})
    packagesApi.listGymUsePackages(id).then(setGymPackages).catch(() => {})
    gymsApi.listAreas(id).then(setTourAreas).catch(() => {})
    if (profileId) membershipsApi.listForClient(profileId).then(setOwnedMemberships).catch(() => {})
    if (profileId) packagesApi.listForClient(profileId).then(setOwnedPackages).catch(() => {})
  }, [gymId, profileId])

  // Once we know the affiliated coaches, pull their session + package reviews too
  useEffect(() => {
    if (coaches.length === 0) return
    Promise.all(coaches.map(c => ratingsApi.listCoachRatings(c.id).catch(() => [] as CoachRatingResponse[])))
      .then(lists => setCoachReviews(lists.flat()))
    Promise.all(coaches.map(c => ratingsApi.listPackageRatingsForCoach(c.id).catch(() => [] as PackageRatingResponse[])))
      .then(lists => setPackageReviews(lists.flat()))
  }, [coaches])

  // Book a Session — always merge every affiliated coach's open slots; the
  // Random-vs-specific-coach choice happens later, on the Confirm Booking page.
  useEffect(() => {
    if (activePanel !== 'BOOK') return
    Promise.all(coaches.map(c =>
      bookingsApi.listOpenSlots(c.id).then(slots => slots.map(slot => ({ slot, coachId: c.id })))
    )).then(lists => {
      const merged = lists.flat()
      setBookSlots(merged)
      const dates = [...new Set(merged.map(s => String(s.slot.slotDate)))].sort()
      setSelectedDate(dates[0] ?? null)
    })
  }, [activePanel, coaches])

  async function handlePurchaseMembership() {
    if (!buyingTier || !profileId) return
    setPurchasing(true); setPurchaseError(null)
    try {
      await membershipsApi.purchase({
        clientProfileId: profileId,
        membershipTierId: buyingTier.id,
        promoCode: purchasePromo?.code ?? null,
        paymentMethod: purchasePayMethod,
      })
      setBuyingTier(null)
      setPurchasePromo(null)
      setPurchasePayMethod('VISA')
      showToast('Membership purchased')
    } catch (err) {
      setPurchaseError(err instanceof ApiError ? err.message : 'Could not complete purchase.')
    } finally {
      setPurchasing(false)
    }
  }

  async function handlePurchasePackage() {
    if (!buyingPackage || !profileId) return
    setPurchasing(true); setPurchaseError(null)
    try {
      await packagesApi.purchase({
        clientProfileId: profileId,
        coachPackageId: buyingPackage.id,
        promoCode: purchasePromo?.code ?? null,
        randomCoach: membershipCoach === 'RANDOM',
        paymentMethod: purchasePayMethod,
      })
      setBuyingPackage(null)
      setPurchasePromo(null)
      setPurchasePayMethod('VISA')
      showToast('Package purchased')
    } catch (err) {
      setPurchaseError(err instanceof ApiError ? err.message : 'Could not complete purchase.')
    } finally {
      setPurchasing(false)
    }
  }

  function onRegisterClick(c: ClassScheduleResponse) {
    const price = c.priceEgp != null ? parseFloat(String(c.priceEgp)) : 0
    if (price > 0) {
      setPayModal(c)
      setPayMethod('VISA')
    } else {
      registerDirect(c.id)
    }
  }

  async function registerDirect(classScheduleId: number) {
    if (!profileId) return
    setRegistering(classScheduleId)
    setError(null)
    try {
      await schedulesApi.register(classScheduleId, { clientProfileId: profileId })
      showToast('Registered successfully')
      await loadClasses()
    } catch (err) {
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : 'Could not register.')
    } finally {
      setRegistering(null)
    }
  }

  async function handleJoinClassWaitlist(classScheduleId: number) {
    if (!profileId) return
    setJoiningWaitlistId(classScheduleId)
    setError(null)
    try {
      await waitlistApi.joinClassWaitlist(classScheduleId, profileId)
      setWaitlistedClassIds(prev => new Set(prev).add(classScheduleId))
      showToast("You're on the waitlist")
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not join the waitlist.')
    } finally {
      setJoiningWaitlistId(null)
    }
  }

  async function handlePayModalConfirm() {
    if (!payModal || !profileId || !gym) return
    const c = payModal
    setPayModal(null)

    if (payMethod === 'CASH') {
      await registerDirect(c.id)
    } else {
      navigate(`/client/class-pay/${c.id}`, {
        state: {
          className:  c.className,
          gymId:      gym.id,
          gymName:    gym.businessName,
          classDate:  c.classDate,
          startTime:  String(c.startTime).slice(0, 5),
          endTime:    String(c.endTime).slice(0, 5),
          priceEgp:   parseFloat(String(c.priceEgp ?? 0)),
        },
      })
    }
  }

  function handleBookSlot(slot: AvailabilitySlotResponse, coachId: number) {
    navigate(`/client/coach/${coachId}/confirm`, {
      state: {
        slot, sessionType: 'INDIVIDUAL', sessionLabel: 'Individual (In Person)',
        requireCoachChoice: true,
        coachName: coaches.find(c => c.id === coachId)?.fullName ?? `Coach #${coachId}`,
      },
    })
  }

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!gym) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  // The backend allows one live purchase per gym — a membership OR a package
  // with any of its coaches — so both Buy buttons reflect that same rule.
  // A PENDING cash purchase counts; a REJECTED one doesn't.
  const now = new Date()
  const hasActiveMembershipAtGym = ownedMemberships.some(m =>
    m.gymId === gym.id
    && m.paymentConfirmationStatus !== 'REJECTED'
    && new Date(m.expiresAt) > now)

  const gymCoachIds = new Set(coaches.map(c => c.id))
  const hasActivePackageAtGym = ownedPackages.some(p =>
    gymCoachIds.has(p.coachProfileId)
    && p.paymentConfirmationStatus !== 'REJECTED'
    && (p.expiresAt == null || new Date(p.expiresAt) > now)
    && (p.sessionsRemaining == null || p.sessionsRemaining > 0))

  const hasActivePurchaseAtGym = hasActiveMembershipAtGym || hasActivePackageAtGym

  const membershipFilteredPackages = membershipCoach === 'RANDOM'
    ? gymPackages
    : gymPackages.filter(p => p.coachProfileId === membershipCoach)

  const slotsByDate = bookSlots.reduce<Record<string, typeof bookSlots>>((acc, s) => {
    const d = String(s.slot.slotDate)
    ;(acc[d] = acc[d] ?? []).push(s)
    return acc
  }, {})
  const availableDates = Object.keys(slotsByDate).sort()
  const slotsForDate = selectedDate ? (slotsByDate[selectedDate] ?? []) : []

  // Combines class, session, and package reviews — all three count toward
  // this gym's rating aggregate (see backend RatingAggregateService).
  const writtenReviews = [
    ...reviews.map(r => ({ key: `class-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
    ...coachReviews.map(r => ({ key: `session-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
    ...packageReviews.map(r => ({ key: `package-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
  ]
    .filter(r => r.reviewText && r.reviewText.trim().length > 0)
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())

  const PANELS: { key: Panel; label: string; icon: React.ReactNode }[] = [
    { key: 'PROFILE',     label: 'Profile',       icon: <User className="w-4 h-4" /> },
    ...(tourAreas.length > 0 ? [{ key: 'TOUR' as Panel, label: '360° Tour', icon: <View className="w-4 h-4" /> }] : []),
    { key: 'REVIEWS',     label: 'Reviews',       icon: <Star className="w-4 h-4" /> },
    { key: 'MEMBERSHIPS', label: 'Memberships',   icon: <Wallet className="w-4 h-4" /> },
    { key: 'CLASSES',     label: 'Classes',       icon: <ClipboardList className="w-4 h-4" /> },
    { key: 'BOOK',        label: 'Book a Session', icon: <CalendarDays className="w-4 h-4" /> },
  ]

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle={gym.city} />
      <div className="px-5 pb-6 space-y-4">

        {error && <ErrorBanner message={error} />}

        {gym.ratingCount > 0 && (
          <div className="flex items-center gap-1.5">
            <StarRating value={gym.averageRating ?? 0} size={16} />
            <span className="text-sm text-ink-500">
              {gym.averageRating?.toFixed(1)} ({gym.ratingCount} review{gym.ratingCount !== 1 ? 's' : ''})
            </span>
          </div>
        )}

        <div className="grid grid-cols-2 gap-2">
          {PANELS.map(p => (
            <button key={p.key} onClick={() => setActivePanel(activePanel === p.key ? null : p.key)}
              className={`flex items-center justify-center gap-2 py-3 rounded-card border-2
                          text-sm font-semibold transition-colors ${
                activePanel === p.key ? 'border-teal-600 bg-teal-50 text-teal-700' : 'border-ink-200 text-ink-700'
              }`}>
              {p.icon} {p.label}
            </button>
          ))}
        </div>

        {activePanel === 'PROFILE' && (
          <div className="space-y-3">
            <CollapsibleSection title="About">
              <div className="space-y-2 text-sm pt-3">
                {gym.bio && (
                  <p className="text-sm text-ink-700 leading-relaxed pb-2 border-b border-ink-100">
                    {gym.bio}
                  </p>
                )}
                {/* Everything the gym fills in under Edit details shows here —
                    the address used to collapse to one legacy line, hiding the
                    building/street/area/governorate they'd actually entered. */}
                <InfoRow label="Building"    value={gym.buildingNumber} />
                <InfoRow label="Street"      value={gym.streetName} />
                <InfoRow label="Area"        value={gym.area} />
                {!gym.buildingNumber && !gym.streetName && !gym.area && (
                  <InfoRow label="Address" value={gym.address} />
                )}
                <InfoRow label="City"        value={gym.city} />
                <InfoRow label="Governorate" value={gym.governorate} />
                {gym.googleMapsUrl && (
                  <a href={gym.googleMapsUrl} target="_blank" rel="noreferrer"
                    className="text-sm font-semibold text-teal-700 inline-flex items-center gap-1.5 pt-2">
                    <MapPin className="w-4 h-4" /> View on Google Maps
                  </a>
                )}
              </div>
            </CollapsibleSection>
          </div>
        )}

        {activePanel === 'TOUR' && (
          <Card>
            <p className="font-semibold text-ink-900 mb-1">360° Tour</p>
            <p className="text-sm text-ink-500 mb-3">
              {tourAreas.length} area{tourAreas.length !== 1 ? 's' : ''} to explore — walk through {gym.businessName} before you visit.
            </p>
            <Button fullWidth onClick={() => navigate(`/client/gym/${gym.id}/tour`)}>
              Start 360° Tour
            </Button>
          </Card>
        )}

        {activePanel === 'REVIEWS' && (
          <Card>
            <p className="font-semibold text-ink-900 mb-3">Reviews</p>
            {writtenReviews.length === 0 ? (
              <p className="text-sm text-ink-500">No written reviews yet.</p>
            ) : (
              <div className="space-y-3">
                {writtenReviews.map(r => (
                  <div key={r.key} className="border-b border-ink-100 last:border-0 pb-3 last:pb-0">
                    <div className="flex items-center justify-between mb-1">
                      <p className="text-sm font-medium text-ink-900">{r.clientFullName}</p>
                      <StarRating value={r.stars} size={14} />
                    </div>
                    <p className="text-sm text-ink-700">{r.reviewText}</p>
                  </div>
                ))}
              </div>
            )}
          </Card>
        )}

        {activePanel === 'MEMBERSHIPS' && (
          <div className="space-y-4">
            {tiers.length > 0 && (
              <div>
                <p className="font-semibold text-ink-900 mb-2">Membership Tiers</p>
                <div className="space-y-2">
                  {tiers.map(t => (
                    <Card key={t.id}>
                      <div className="flex justify-between items-center gap-3">
                        <div>
                          <p className="font-semibold text-ink-900">{t.name}</p>
                          <p className="text-xs text-ink-500">{t.durationDays} days access</p>
                          <p className="text-sm font-semibold text-teal-700 mt-1">{formatEGP(t.price)}</p>
                        </div>
                        <Button className="h-11 px-5" disabled={hasActivePurchaseAtGym}
                          onClick={() => setBuyingTier(t)}>
                          {hasActiveMembershipAtGym ? 'Active'
                            : hasActivePurchaseAtGym ? 'Unavailable' : 'Buy'}
                        </Button>
                      </div>
                    </Card>
                  ))}
                </div>
              </div>
            )}

            {coaches.length > 0 && (
              <div>
                <p className="font-semibold text-ink-900 mb-2">Coach Packages</p>
                <div className="flex gap-2 overflow-x-auto pb-2 mb-3 -mx-1 px-1">
                  <button onClick={() => setMembershipCoach('RANDOM')}
                    className={`flex-shrink-0 flex items-center gap-1 px-3 py-2 rounded-pill text-xs font-semibold border ${
                      membershipCoach === 'RANDOM' ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-200 text-ink-700'
                    }`}>
                    <Shuffle className="w-3.5 h-3.5" /> Random
                  </button>
                  {coaches.map(c => (
                    <button key={c.id} onClick={() => setMembershipCoach(c.id)}
                      className={`flex-shrink-0 px-3 py-2 rounded-pill text-xs font-semibold border ${
                        membershipCoach === c.id ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-200 text-ink-700'
                      }`}>
                      {c.fullName}
                    </button>
                  ))}
                </div>

                {membershipFilteredPackages.length === 0 ? (
                  <EmptyState icon={<ClipboardList className="w-6 h-6 text-teal-600" />} title="No packages available" />
                ) : (
                  <div className="space-y-2">
                    {membershipFilteredPackages.map(p => (
                      <Card key={p.id}>
                        <div className="flex justify-between items-center gap-3">
                          <div>
                            <p className="font-semibold text-ink-900">{p.name}</p>
                            <p className="text-xs text-ink-500">
                              {p.packageType === 'SESSION_COUNT' ? `${p.sessionCount} sessions` : `${p.durationDays} days access`}
                              {' · '}{formatEGP(p.price)}
                            </p>
                          </div>
                          <Button className="h-11 px-5" disabled={hasActivePurchaseAtGym}
                            onClick={() => setBuyingPackage(p)}>
                            {hasActivePackageAtGym ? 'Active'
                              : hasActivePurchaseAtGym ? 'Unavailable' : 'Buy'}
                          </Button>
                        </div>
                      </Card>
                    ))}
                  </div>
                )}
              </div>
            )}

            {tiers.length === 0 && coaches.length === 0 && (
              <EmptyState icon={<Wallet className="w-6 h-6 text-teal-600" />} title="Nothing available yet" />
            )}
          </div>
        )}

        {activePanel === 'CLASSES' && (
          <div>
            {classes.length === 0 ? (
              <EmptyState icon={<Calendar className="w-6 h-6 text-teal-600" />} title="No upcoming classes" />
            ) : (
              <div className="space-y-3">
                {classes.map(c => {
                  const price = c.priceEgp != null ? parseFloat(String(c.priceEgp)) : 0
                  const isFull = c.availableSlots <= 0
                  return (
                    <Card key={c.id}>
                      <div className="flex justify-between items-start mb-1">
                        <p className="font-semibold text-ink-900">{c.className}</p>
                        <span className="text-xs font-semibold text-ink-500">
                          {c.availableSlots}/{c.totalSlots} open
                        </span>
                      </div>
                      <p className="text-sm text-ink-500">
                        {new Date(c.classDate).toLocaleDateString(undefined, {
                          weekday: 'short', month: 'short', day: 'numeric',
                        })}
                        {' · '}{String(c.startTime).slice(0, 5)} – {String(c.endTime).slice(0, 5)}
                      </p>
                      {price > 0 && (
                        <p className="text-sm font-semibold text-teal-700 mt-1">
                          EGP {price.toFixed(2)}
                        </p>
                      )}
                      {isFull ? (
                        <Button
                          fullWidth
                          variant="outline"
                          className="mt-3 h-10"
                          disabled={waitlistedClassIds.has(c.id) || joiningWaitlistId === c.id}
                          onClick={() => handleJoinClassWaitlist(c.id)}
                        >
                          {waitlistedClassIds.has(c.id)
                            ? 'On Waitlist'
                            : joiningWaitlistId === c.id ? 'Joining…' : 'Join Waitlist'}
                        </Button>
                      ) : (
                        <Button
                          fullWidth
                          className="mt-3 h-10"
                          disabled={registering === c.id}
                          onClick={() => onRegisterClick(c)}
                        >
                          {registering === c.id
                            ? 'Registering…'
                            : price > 0 ? `Register — EGP ${price.toFixed(2)}` : 'Register (Free)'}
                        </Button>
                      )}
                    </Card>
                  )
                })}
              </div>
            )}
          </div>
        )}

        {activePanel === 'BOOK' && (
          <div>
            {coaches.length === 0 ? (
              <EmptyState icon={<CalendarDays className="w-6 h-6 text-teal-600" />} title="No coaches available for booking" />
            ) : (
              <>
                {availableDates.length === 0 ? (
                  <p className="text-sm text-ink-500">No open slots at the moment.</p>
                ) : (
                  <>
                    <div className="flex gap-2 overflow-x-auto pb-2 mb-3 -mx-1 px-1">
                      {availableDates.map(d => {
                        const label = new Date(d).toLocaleDateString(undefined, {
                          weekday: 'short', month: 'short', day: 'numeric',
                        })
                        const isSelected = d === selectedDate
                        return (
                          <button key={d} onClick={() => setSelectedDate(d)}
                            className={`flex-shrink-0 px-4 py-2 rounded-pill text-sm font-semibold
                                        border transition-colors ${
                              isSelected ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-200 text-ink-700 bg-white'
                            }`}>
                            {label}
                          </button>
                        )
                      })}
                    </div>

                    <div className="space-y-2">
                      {slotsForDate.map(({ slot, coachId }) => (
                        <Card key={slot.id} className="flex justify-between items-center">
                          <p className="text-sm font-medium text-ink-900">
                            {String(slot.startTime).slice(0, 5)} – {String(slot.endTime).slice(0, 5)}
                          </p>
                          <Button className="h-11 px-4 text-sm"
                            onClick={() => handleBookSlot(slot, coachId)}>
                            Book
                          </Button>
                        </Card>
                      ))}
                    </div>
                  </>
                )}
              </>
            )}
          </div>
        )}
      </div>

      {/* Payment method modal for paid classes */}
      {payModal && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">How would you like to pay?</p>
            <p className="text-sm text-ink-500 text-center mb-4">
              {payModal.className} ·{' '}
              EGP {parseFloat(String(payModal.priceEgp ?? 0)).toFixed(2)}
            </p>

            <div className="flex gap-3 mb-4">
              {(['VISA','CASH'] as PayMethod[]).map(m => (
                <button key={m} onClick={() => setPayMethod(m)}
                  className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                              transition-colors ${
                    payMethod === m ? 'border-teal-600 bg-teal-50' : 'border-ink-200'
                  }`}>
                  {m === 'VISA'
                    ? <CreditCard className="w-5 h-5 text-teal-600" />
                    : <Banknote className="w-5 h-5 text-teal-600" />}
                  <span className={`text-sm font-semibold ${
                    payMethod === m ? 'text-teal-700' : 'text-ink-900'
                  }`}>{m === 'VISA' ? 'Visa' : 'Cash'}</span>
                  <span className="text-xs text-ink-500">
                    {m === 'VISA' ? 'Pay online now' : 'Pay at the gym'}
                  </span>
                </button>
              ))}
            </div>

            <Button fullWidth onClick={handlePayModalConfirm}>
              {payMethod === 'CASH' ? 'Book (Pay by Cash)' : 'Continue to Payment'}
            </Button>
            <button
              className="w-full text-xs text-ink-500 py-2 mt-1"
              onClick={() => setPayModal(null)}>
              Cancel
            </button>
          </div>
        </div>
      )}

      {/* Membership purchase modal */}
      {buyingTier && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">Buy this membership?</p>
            <p className="text-sm text-ink-500 mb-3">
              {buyingTier.name} · {buyingTier.durationDays} days access
            </p>
            {purchasePromo ? (
              <div className="mb-4">
                <p className="text-sm text-ink-400 line-through">{formatEGP(buyingTier.price)}</p>
                <p className="text-2xl font-bold text-teal-700">{formatEGP(purchasePromo.finalAmount)}</p>
              </div>
            ) : (
              <p className="text-2xl font-bold text-teal-700 mb-4">{formatEGP(buyingTier.price)}</p>
            )}
            <div className="mb-4">
              <PromoCodeField
                gymId={gym.id}
                amount={Number(buyingTier.price)}
                onApplied={(codeVal, discountAmount, finalAmount) => setPurchasePromo({ code: codeVal, discountAmount, finalAmount })}
                onCleared={() => setPurchasePromo(null)}
              />
            </div>
            <div className="mb-4">
              <p className="text-xs font-medium text-ink-600 mb-2">Payment method</p>
              <div className="flex gap-2">
                {(['VISA', 'CASH'] as const).map(m => (
                  <button key={m} type="button" onClick={() => setPurchasePayMethod(m)}
                    className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                      purchasePayMethod === m
                        ? 'bg-teal-600 text-white border-teal-600'
                        : 'border-ink-300 text-ink-700'
                    }`}>
                    {m === 'VISA' ? 'Visa' : 'Cash'}
                  </button>
                ))}
              </div>
              <p className="text-xs text-ink-500 mt-1.5">
                {purchasePayMethod === 'VISA'
                  ? 'Processed securely via Paymob.'
                  : 'Activates now — settle the amount at the gym in person.'}
              </p>
            </div>
            {purchaseError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {purchaseError}
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => { setBuyingTier(null); setPurchasePromo(null) }}>Cancel</Button>
              <Button fullWidth loading={purchasing} onClick={handlePurchaseMembership}>
                {purchasing ? 'Processing…' : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> Confirm
                  </span>
                )}
              </Button>
            </div>
          </div>
        </div>
      )}

      {/* Coach package purchase modal */}
      {buyingPackage && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">Buy this package?</p>
            <p className="text-sm text-ink-500 mb-3">
              {buyingPackage.name} ·{' '}
              {buyingPackage.packageType === 'SESSION_COUNT'
                ? `${buyingPackage.sessionCount} sessions`
                : `${buyingPackage.durationDays} days access`}
              {membershipCoach === 'RANDOM' && ' · Coach assigned by gym'}
            </p>
            {purchasePromo ? (
              <div className="mb-4">
                <p className="text-sm text-ink-400 line-through">{formatEGP(buyingPackage.price)}</p>
                <p className="text-2xl font-bold text-teal-700">{formatEGP(purchasePromo.finalAmount)}</p>
              </div>
            ) : (
              <p className="text-2xl font-bold text-teal-700 mb-4">{formatEGP(buyingPackage.price)}</p>
            )}
            <div className="mb-4">
              <PromoCodeField
                coachProfileId={buyingPackage.coachProfileId}
                amount={Number(buyingPackage.price)}
                onApplied={(codeVal, discountAmount, finalAmount) => setPurchasePromo({ code: codeVal, discountAmount, finalAmount })}
                onCleared={() => setPurchasePromo(null)}
              />
            </div>
            <div className="mb-4">
              <p className="text-xs font-medium text-ink-600 mb-2">Payment method</p>
              <div className="flex gap-2">
                {(['VISA', 'CASH'] as const).map(m => (
                  <button key={m} type="button" onClick={() => setPurchasePayMethod(m)}
                    className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                      purchasePayMethod === m
                        ? 'bg-teal-600 text-white border-teal-600'
                        : 'border-ink-300 text-ink-700'
                    }`}>
                    {m === 'VISA' ? 'Visa' : 'Cash'}
                  </button>
                ))}
              </div>
              <p className="text-xs text-ink-500 mt-1.5">
                {purchasePayMethod === 'VISA'
                  ? 'Processed securely via Paymob.'
                  : 'Activates now — settle the amount at the gym in person.'}
              </p>
            </div>
            {purchaseError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {purchaseError}
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => { setBuyingPackage(null); setPurchasePromo(null) }}>Cancel</Button>
              <Button fullWidth loading={purchasing} onClick={handlePurchasePackage}>
                {purchasing ? 'Processing…' : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> Confirm
                  </span>
                )}
              </Button>
            </div>
          </div>
        </div>
      )}


      <ErrorModal
        open={feeBlocked}
        title={UNPAID_FEE_MODAL.title}
        message={UNPAID_FEE_MODAL.message}
        fix={UNPAID_FEE_MODAL.fix}
        onDismiss={() => setFeeBlocked(false)}
      />
    </div>
  )
}
