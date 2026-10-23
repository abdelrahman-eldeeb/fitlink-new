import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import {
  Calendar, CreditCard, Banknote, Check, Wallet, MapPin,
  User, Star, ClipboardList, CalendarDays, Shuffle, View,
} from 'lucide-react'
import { useParams, useNavigate, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { MetricStrip, PhotoHero } from '../../components/CoachUI'
import { Dialog } from '../../components/Dialog'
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
import { OutstandingDebtModal } from '../../components/OutstandingDebtModal'
import { isUnpaidFeeError } from '../../lib/blockingErrors'
import { useIdempotencyKey } from '../../hooks/useIdempotencyKey'
import { TokenCheckoutSummary } from '../../components/TokenCheckoutSummary'
import { tokenShortfall, type TokenShortfall } from '../../lib/tokenErrors'
import { safeExternalUrl } from '../../lib/safeUrl'
import type {
  ClassScheduleResponse, GymResponse, GymRatingResponse, MembershipTierResponse,
  CoachProfileResponse, CoachPackageResponse, CoachRatingResponse, PackageRatingResponse,
  AvailabilitySlotResponse, ClientMembershipResponse, ClientPackageResponse, } from '../../types'

type PayMethod = 'VISA' | 'TOKENS'
type Panel = 'PROFILE' | 'REVIEWS' | 'MEMBERSHIPS' | 'CLASSES' | 'BOOK' | 'TOUR'

/** Guards the ?panel= deep link so an unknown value opens nothing rather than
 *  putting the page into a state that renders no content. */
const PANEL_KEYS: Panel[] = ['PROFILE', 'REVIEWS', 'MEMBERSHIPS', 'CLASSES', 'BOOK', 'TOUR']
type CoachChoice = number | 'RANDOM'

function InfoRow({ label, value }: { label: string; value: string | null | undefined }) {
  if (!value) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-end max-w-[65%]">{value}</span>
    </div>
  )
}

export function ClientGymDetail() {
  const { t } = useTranslation()
  const idempotency = useIdempotencyKey()
  const fmt = useFormat()
  const { gymId } = useParams()
  const navigate  = useNavigate()
  const { profileId } = useAuth()

  const [gym,     setGym]     = useState<GymResponse | null>(null)
  // A suspended or unapproved gym answers a client 404 (Discoverability).
  const [unavailable, setUnavailable] = useState(false)
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [reviews, setReviews] = useState<GymRatingResponse[]>([])
  const [tiers,   setTiers]   = useState<MembershipTierResponse[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [gymPackages, setGymPackages] = useState<CoachPackageResponse[]>([])
  const [coachReviews, setCoachReviews] = useState<CoachRatingResponse[]>([])
  const [packageReviews, setPackageReviews] = useState<PackageRatingResponse[]>([])
  const [ownedMemberships, setOwnedMemberships] = useState<ClientMembershipResponse[]>([])
  const [ownedPackages, setOwnedPackages] = useState<ClientPackageResponse[]>([])
  const [hasTour, setHasTour] = useState(false)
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
  const [registering, setRegistering] = useState<number | null>(null)

  // Membership/package purchase modal state
  const [buyingTier, setBuyingTier] = useState<MembershipTierResponse | null>(null)
  const [buyingPackage, setBuyingPackage] = useState<CoachPackageResponse | null>(null)
  const [purchasePayMethod, setPurchasePayMethod] = useState<PayMethod>('VISA')
  // Tokens: whether the balance covers the price, and the server's shortfall
  // when it refused a purchase for it.
  const [tokensAffordable, setTokensAffordable] = useState(false)
  const [purchaseShortfall, setPurchaseShortfall] = useState<TokenShortfall | null>(null)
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
    setUnavailable(false)
    gymsApi.getById(id).then(setGym)
      .catch((err: unknown) => { if (err instanceof ApiError && err.status === 404) setUnavailable(true) })
    loadClasses()
    ratingsApi.listGymRatings(id).then(setReviews).catch(() => {})
    membershipsApi.listForGym(id).then(list => setTiers(list.filter(t => t.isActive))).catch(() => {})
    gymsApi.listAffiliatedCoaches(id).then(setCoaches).catch(() => {})
    packagesApi.listGymUsePackages(id).then(setGymPackages).catch(() => {})
    // 404 = no published tour: the tour entry simply isn't shown.
    gymsApi.getTour(id).then(tour => setHasTour(tour.areas.length > 0)).catch(() => setHasTour(false))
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
      }, idempotency.next())
      setBuyingTier(null)
      setPurchasePromo(null)
      setPurchasePayMethod('VISA')
      showToast(t('client.gymDetail.membershipPurchased'))
    } catch (err) {
      // The attempt is over; the next one is a new attempt. Without this a
      // retry that changes anything — card to Tokens, a promo code added —
      // would reuse a key whose body no longer matches.
      idempotency.reset()
      // Owing money blocks every purchase: close the sheet, show the way to pay.
      if (isUnpaidFeeError(err)) { setBuyingTier(null); setFeeBlocked(true); return }
      const short = tokenShortfall(err)
      if (short) { setPurchaseShortfall(short); return }
      setPurchaseError(err instanceof ApiError ? err.message : t('client.coachDetail.purchaseFailed'))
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
      }, idempotency.next())
      setBuyingPackage(null)
      setPurchasePromo(null)
      setPurchasePayMethod('VISA')
      showToast(t('client.gymDetail.packagePurchased'))
    } catch (err) {
      // The attempt is over; the next one is a new attempt. Without this a
      // retry that changes anything — card to Tokens, a promo code added —
      // would reuse a key whose body no longer matches.
      idempotency.reset()
      if (isUnpaidFeeError(err)) { setBuyingPackage(null); setFeeBlocked(true); return }
      const short = tokenShortfall(err)
      if (short) { setPurchaseShortfall(short); return }
      setPurchaseError(err instanceof ApiError ? err.message : t('client.coachDetail.purchaseFailed'))
    } finally {
      setPurchasing(false)
    }
  }

  function onRegisterClick(c: ClassScheduleResponse) {
    const price = c.priceEgp != null ? parseFloat(String(c.priceEgp)) : 0
    // A free class with no membership in play has nothing to confirm — one tap
    // and they're in. Everything else goes to the class's own Confirm screen,
    // which owns the payment choice the way ConfirmBooking does for a session.
    if (price <= 0 && !classMembership) {
      registerDirect(c.id)
      return
    }
    // gymId rides along because ClassScheduleResponse doesn't carry it, and the
    // confirm screen needs it for the promo field and the membership lookup.
    if (gym) navigate(`/client/class-pay/${c.id}`, { state: { gymId: gym.id } })
  }

  async function registerDirect(
    classScheduleId: number,
    paid: { paymentMethod?: PayMethod; clientMembershipId?: number } = {},
  ) {
    if (!profileId) return
    setRegistering(classScheduleId)
    setError(null)
    try {
      await schedulesApi.register(classScheduleId, {
        clientProfileId: profileId,
        paymentMethod: paid.paymentMethod ?? null,
        clientMembershipId: paid.clientMembershipId ?? null,
      }, idempotency.next())
      showToast(t('client.gymDetail.registered'))
      await loadClasses()
    } catch (err) {
      // The attempt is over; the next one is a new attempt. Without this a
      // retry that changes anything — card to Tokens, a promo code added —
      // would reuse a key whose body no longer matches.
      idempotency.reset()
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : t('client.gymDetail.registerFailed'))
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
      showToast(t('client.gymDetail.onWaitlist'))
    } catch (err) {
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : t('client.coachDetail.waitlistFailed'))
    } finally {
      setJoiningWaitlistId(null)
    }
  }

  function handleBookSlot(slot: AvailabilitySlotResponse, coachId: number) {
    navigate(`/client/coach/${coachId}/confirm`, {
      state: {
        slot, sessionType: 'INDIVIDUAL', sessionLabel: t('sessionType.INDIVIDUAL'),
        requireCoachChoice: true,
        coachName: coaches.find(c => c.id === coachId)?.fullName ?? `Coach #${coachId}`,
      },
    })
  }

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (unavailable) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1">
        <EmptyState icon={<MapPin className="w-6 h-6 text-brand" />} title={t('client.unavailable.gym')} />
      </div>
    </div>
  )
  if (!gym) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  // The backend allows one live purchase per gym — a membership OR a package
  // with any of its coaches — so both Buy buttons reflect that same rule.
  // A REJECTED (historical cash) purchase doesn't count.
  const now = new Date()
  const hasActiveMembershipAtGym = ownedMemberships.some(m =>
    m.gymId === gym.id
    && m.paymentConfirmationStatus !== 'REJECTED'
    && new Date(m.expiresAt) > now)

  // Classes are only free on a confirmed, unexpired tier that includes them —
  // a historical unconfirmed cash membership was never paid for.
  const classMembership = ownedMemberships.find(m =>
    m.gymId === gym.id
    && m.includesClasses
    && m.paymentConfirmationStatus === 'CONFIRMED'
    && new Date(m.expiresAt) > now) ?? null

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
    { key: 'PROFILE',     label: t('client.profile.title'),      icon: <User className="w-4 h-4" /> },
    ...(hasTour ? [{ key: 'TOUR' as Panel, label: t('gym.tour.title'), icon: <View className="w-4 h-4" /> }] : []),
    { key: 'REVIEWS',     label: t('coachDetail.reviews'),           icon: <Star className="w-4 h-4" /> },
    { key: 'MEMBERSHIPS', label: t('gym.home.memberships'),          icon: <Wallet className="w-4 h-4" /> },
    { key: 'CLASSES',     label: t('nav.classes'),                   icon: <ClipboardList className="w-4 h-4" /> },
    { key: 'BOOK',        label: t('client.coachDetail.bookSession'), icon: <CalendarDays className="w-4 h-4" /> },
  ]

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle={gym.city} />
      <div className="px-5 pb-6 space-y-4">

        {error && <ErrorBanner message={error} />}

        {/* The place first: its cover full width with name, area and rating
            on it, then the facts and the gym's own words. */}
        <div className="-mx-5">
          <PhotoHero image={gym.coverImage} aspect="4 / 3">
            <p className="text-display text-white">{gym.businessName}</p>
            <p className="text-body text-white/85 mt-1 truncate">{[gym.area, gym.city].filter(Boolean).join(' · ')}</p>
            {gym.ratingCount > 0 && (
              <p className="mt-2 inline-flex items-center gap-1.5 text-sm font-semibold text-white">
                <Star className="w-4 h-4 text-rating fill-current" aria-hidden />
                <bdi className="tabular-nums">{gym.averageRating?.toFixed(1)}</bdi>
                <span className="font-normal text-white/75">({t('client.gymDetail.reviewCount', { count: gym.ratingCount })})</span>
              </p>
            )}
          </PhotoHero>
        </div>

        <MetricStrip className="pt-1" items={[
          { label: t('client.coachDetail.ratingLabel'), value: gym.ratingCount > 0 ? (gym.averageRating ?? 0).toFixed(1) : '–' },
          { label: t('client.coachDetail.ratingsCount'), value: String(gym.ratingCount) },
          { label: t('client.gymDetail.plansCount'), value: String(tiers.length) },
        ]} />

        {gym.bio && (
          <section className="pt-2">
            <h2 className="text-h2 text-ink-900">{t('client.coachDetail.about')}</h2>
            <p className="text-body text-ink-700 mt-2 whitespace-pre-line" dir="auto">{gym.bio}</p>
          </section>
        )}

        <div className="grid grid-cols-2 gap-2 pt-2">
          {PANELS.map(p => {
            const on = activePanel === p.key
            const primary = p.key === 'BOOK'
            return (
              <button key={p.key} onClick={() => setActivePanel(activePanel === p.key ? null : p.key)}
                aria-pressed={on}
                className={`flex items-center justify-center gap-2 h-12 rounded-pill text-sm font-semibold
                            transition-colors active:scale-[0.98] ${
                  primary ? `bg-brand-fill text-on-fill ${on ? 'ring-2 ring-offset-2 ring-border-brand ring-offset-surface' : ''}`
                    : on ? 'bg-surface-tint-1 text-brand' : 'bg-ink-100 text-ink-700'
                }`}>
                {p.icon} {p.label}
              </button>
            )
          })}
        </div>

        {activePanel === 'PROFILE' && (
          <div className="space-y-3">
            <CollapsibleSection title={t('coach.clientDetail.about')}>
              <div className="space-y-2 text-sm pt-3">
                {/* Everything the gym fills in under Edit details shows here —
                    the address used to collapse to one legacy line, hiding the
                    building/street/area/governorate they'd actually entered. */}
                <InfoRow label={t('gym.detail.building')}    value={gym.buildingNumber} />
                <InfoRow label={t('gym.detail.street')}      value={gym.streetName} />
                <InfoRow label={t('gym.detail.area')}        value={gym.area} />
                {!gym.buildingNumber && !gym.streetName && !gym.area && (
                  <InfoRow label={t('auth.register.gym.address')} value={gym.address} />
                )}
                <InfoRow label={t('auth.field.city')}        value={gym.city} />
                <InfoRow label={t('auth.field.governorate')} value={t(`governorate.${gym.governorate}`, { defaultValue: gym.governorate })} />
                {safeExternalUrl(gym.googleMapsUrl) && (
                  <a href={safeExternalUrl(gym.googleMapsUrl) ?? undefined} target="_blank" rel="noreferrer"
                    className="text-sm font-semibold text-brand inline-flex items-center gap-1.5 pt-2">
                    <MapPin className="w-4 h-4" /> {t('gym.detail.viewOnMaps')}
                  </a>
                )}
              </div>
            </CollapsibleSection>
          </div>
        )}

        {activePanel === 'TOUR' && (
          <Card>
            <p className="font-semibold text-ink-900 mb-1">{t('client.gymTour.cardTitle')}</p>
            <p className="text-sm text-ink-500 mb-3">
              {t('client.gymTour.cardClient', { gym: gym.businessName })}
            </p>
            <Button fullWidth onClick={() => navigate(`/client/gym/${gym.id}/tour`)}>
              {t('client.gymTour.start')}
            </Button>
          </Card>
        )}

        {activePanel === 'REVIEWS' && (
          <section className="pt-2 fl-fade-in">
            <h2 className="text-h2 text-ink-900 mb-1">{t('coachDetail.reviews')}</h2>
            {writtenReviews.length === 0 ? (
              <p className="text-sm text-ink-500 mt-2">{t('coachDetail.noReviews')}</p>
            ) : (
              <ul className="divide-y divide-ink-100">
                {writtenReviews.map(r => (
                  <li key={r.key} className="py-4">
                    <div className="flex items-center justify-between gap-3 mb-1.5">
                      <p className="text-h3 text-ink-900 truncate">{r.clientFullName}</p>
                      <StarRating value={r.stars} size={14} />
                    </div>
                    <p className="text-body text-ink-700" dir="auto">{r.reviewText}</p>
                    <p className="text-caption text-ink-500 mt-1.5">{fmt.date(r.createdAt, { day: 'numeric', month: 'short', year: 'numeric' })}</p>
                  </li>
                ))}
              </ul>
            )}
          </section>
        )}

        {activePanel === 'MEMBERSHIPS' && (
          <div className="space-y-4">
            {tiers.length > 0 && (
              <div>
                <h2 className="text-h2 text-ink-900 mb-3">{t('client.gymDetail.membershipTiers')}</h2>
                <div className="space-y-2">
                  {/* `tier`, not `t` — the loop variable used to shadow the translator. */}
                  {tiers.map(tier => (
                    <Card key={tier.id}>
                      <div className="flex justify-between items-center gap-3">
                        <div>
                          <p className="text-h3 text-ink-900">{tier.name}</p>
                          <p className="text-xs text-ink-500">
                            {t('client.packagePay.daysAccess', { count: tier.durationDays })}
                            {' · '}{t(tier.includesClasses ? 'gym.memberships.classesIncluded' : 'gym.memberships.sessionsOnly')}
                          </p>
                          <p className="text-num-m text-ink-900 mt-1.5 tabular-nums"><bdi>{fmt.egp(tier.price)}</bdi></p>
                        </div>
                        <Button className="h-11 px-5" disabled={hasActivePurchaseAtGym}
                          onClick={() => setBuyingTier(tier)}>
                          {t(hasActiveMembershipAtGym ? 'client.packages.active'
                            : hasActivePurchaseAtGym ? 'client.gymDetail.unavailable' : 'client.coachDetail.buy')}
                        </Button>
                      </div>
                    </Card>
                  ))}
                </div>
              </div>
            )}

            {coaches.length > 0 && (
              <div>
                <h2 className="text-h2 text-ink-900 mb-3">{t('gym.profile.coachPackages')}</h2>
                <div className="flex gap-2 overflow-x-auto pb-2 mb-3 -mx-1 px-1">
                  <button onClick={() => setMembershipCoach('RANDOM')}
                    className={`flex-shrink-0 flex items-center gap-1 px-3 py-2 rounded-pill text-xs font-semibold border ${
                      membershipCoach === 'RANDOM' ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-line text-ink-700'
                    }`}>
                    <Shuffle className="w-3.5 h-3.5" /> {t('client.gymDetail.random')}
                  </button>
                  {coaches.map(c => (
                    <button key={c.id} onClick={() => setMembershipCoach(c.id)}
                      className={`flex-shrink-0 px-3 py-2 rounded-pill text-xs font-semibold border ${
                        membershipCoach === c.id ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-line text-ink-700'
                      }`}>
                      {c.fullName}
                    </button>
                  ))}
                </div>

                {membershipFilteredPackages.length === 0 ? (
                  <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title={t('client.coachDetail.noPackages')} />
                ) : (
                  <div className="space-y-2">
                    {membershipFilteredPackages.map(p => (
                      <Card key={p.id}>
                        <div className="flex justify-between items-center gap-3">
                          <div>
                            <p className="font-semibold text-ink-900">{p.name}</p>
                            <p className="text-xs text-ink-500">
                              {p.packageType === 'SESSION_COUNT'
                                ? t('client.packagePay.sessionCount', { count: p.sessionCount ?? 0 })
                                : t('client.packagePay.daysAccess', { count: p.durationDays ?? 0 })}
                              {' · '}{fmt.egp(p.price)}
                            </p>
                          </div>
                          <Button className="h-11 px-5" disabled={hasActivePurchaseAtGym}
                            onClick={() => setBuyingPackage(p)}>
                            {t(hasActivePackageAtGym ? 'client.packages.active'
                              : hasActivePurchaseAtGym ? 'client.gymDetail.unavailable' : 'client.coachDetail.buy')}
                          </Button>
                        </div>
                      </Card>
                    ))}
                  </div>
                )}
              </div>
            )}

            {tiers.length === 0 && coaches.length === 0 && (
              <EmptyState icon={<Wallet className="w-6 h-6 text-brand" />} title={t('client.gymDetail.nothingAvailable')} />
            )}
          </div>
        )}

        {activePanel === 'CLASSES' && (
          <div>
            {classes.length === 0 ? (
              <EmptyState icon={<Calendar className="w-6 h-6 text-brand" />} title={t('coach.myClasses.empty.upcoming')} />
            ) : (
              <div className="space-y-3">
                {classes.map(c => {
                  const price = c.priceEgp != null ? parseFloat(String(c.priceEgp)) : 0
                  // A class whose coach is being replaced takes no
                  // registrations, only waitlist sign-ups (owner, 2026-09-20).
                  const isFull = c.availableSlots <= 0 || c.needsNewCoach === true
                  return (
                    <Card key={c.id}>
                      <div className="flex justify-between items-start mb-1">
                        <p className="font-semibold text-ink-900">{c.className}</p>
                        <span className="text-xs font-semibold text-ink-500">
                          {t('gym.classes.slotsOpen', { available: c.availableSlots, total: c.totalSlots })}
                        </span>
                      </div>
                      <p className="text-sm text-ink-500">
                        {fmt.date(c.classDate, {
                          weekday: 'short', month: 'short', day: 'numeric',
                        })}
                        {' · '}{String(c.startTime).slice(0, 5)} – {String(c.endTime).slice(0, 5)}
                      </p>
                      {price > 0 && (
                        <p className="text-sm font-semibold text-brand mt-1 tabular-nums">
                          {fmt.egp(price)}
                        </p>
                      )}
                      {c.needsNewCoach && (
                        <p className="text-xs font-medium text-amber-700 bg-amber-50 rounded-lg px-2 py-1 mt-2">
                          {t('client.classPay.coachBeingReplacedShort')}
                        </p>
                      )}
                      {/* A class the client already attended is not offered
                          again — no register, pay or waitlist button (owner,
                          2026-09-19; the server refuses it anyway). */}
                      {c.attendedByMe ? (
                        <p className="mt-3 text-sm font-medium text-brand">
                          {t('client.classAttended.note')}
                        </p>
                      ) : isFull ? (
                        <Button
                          fullWidth
                          variant="outline"
                          className="mt-3 h-10"
                          disabled={waitlistedClassIds.has(c.id) || joiningWaitlistId === c.id}
                          onClick={() => handleJoinClassWaitlist(c.id)}
                        >
                          {waitlistedClassIds.has(c.id)
                            ? t('client.coachDetail.onWaitlist')
                            : joiningWaitlistId === c.id ? t('client.coachDetail.joining') : t('client.coachDetail.joinWaitlist')}
                        </Button>
                      ) : (
                        <Button
                          fullWidth
                          className="mt-3 h-10"
                          disabled={registering === c.id}
                          onClick={() => onRegisterClick(c)}
                        >
                          {registering === c.id
                            ? t('client.classPay.registering')
                            : price > 0 ? t('client.gymDetail.registerFor', { amount: fmt.egp(price) }) : t('client.gymDetail.registerFree')}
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
              <EmptyState icon={<CalendarDays className="w-6 h-6 text-brand" />} title={t('client.gymDetail.noCoachesForBooking')} />
            ) : (
              <>
                {availableDates.length === 0 ? (
                  <p className="text-sm text-ink-500">{t('client.coachDetail.noSlots')}</p>
                ) : (
                  <>
                    <div className="flex gap-2 overflow-x-auto pb-2 mb-3 -mx-1 px-1">
                      {availableDates.map(d => {
                        const label = fmt.date(d, {
                          weekday: 'short', month: 'short', day: 'numeric',
                        })
                        const isSelected = d === selectedDate
                        return (
                          <button key={d} onClick={() => setSelectedDate(d)}
                            className={`flex-shrink-0 px-4 py-2 rounded-pill text-sm font-semibold
                                        border transition-colors ${
                              isSelected ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-line text-ink-700 bg-surface'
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
                            {t('client.coachDetail.book')}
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

      {/* Membership purchase modal */}
      {buyingTier && (
        <Dialog label={t('client.gymDetail.buyMembership')}
          onClose={purchasing ? undefined : () => { setBuyingTier(null); setPurchasePromo(null); setPurchaseShortfall(null) }}
          className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-panel w-full max-w-sm p-6 shadow-card-md fl-pop">
            <p className="font-bold text-ink-900 mb-1">{t('client.gymDetail.buyMembership')}</p>
            <p className="text-sm text-ink-500 mb-3">
              {buyingTier.name} · {t('client.packagePay.daysAccess', { count: buyingTier.durationDays })}
            </p>
            {purchasePromo ? (
              <div className="mb-4">
                <p className="text-sm text-ink-500 line-through tabular-nums">{fmt.egp(buyingTier.price)}</p>
                <p className="text-num-l text-ink-900 tabular-nums">{fmt.egp(purchasePromo.finalAmount)}</p>
              </div>
            ) : (
              <p className="text-num-l text-ink-900 tabular-nums mb-4 tabular-nums">{fmt.egp(buyingTier.price)}</p>
            )}
            <div className="mb-4">
              <PromoCodeField
                gymId={gym.id}
                amount={Number(buyingTier.price)}
                onApplied={(codeVal, discountAmount, finalAmount) => { setPurchasePromo({ code: codeVal, discountAmount, finalAmount }); setPurchaseShortfall(null) }}
                onCleared={() => { setPurchasePromo(null); setPurchaseShortfall(null) }}
              />
            </div>
            <div className="mb-4">
              <p className="text-xs font-medium text-ink-700 mb-2">{t('payment.method')}</p>
              <PurchaseMethod method={purchasePayMethod}
                onChange={m => { setPurchasePayMethod(m); setPurchaseShortfall(null) }}
                amountEgp={Number(purchasePromo?.finalAmount ?? buyingTier.price)}
                shortfall={purchaseShortfall} onAffordableChange={setTokensAffordable} />
            </div>
            {purchaseError && (
              <div className="bg-red-50 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {purchaseError}
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => { setBuyingTier(null); setPurchasePromo(null); setPurchaseShortfall(null) }}>{t('common.cancel')}</Button>
              <Button fullWidth loading={purchasing}
                disabled={purchasePayMethod === 'TOKENS' && !tokensAffordable} onClick={handlePurchaseMembership}>
                {purchasing ? t('payment.processing') : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> {t('common.confirm')}
                  </span>
                )}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {/* Coach package purchase modal */}
      {buyingPackage && (
        <Dialog label={t('client.coachDetail.buyPackage')}
          onClose={purchasing ? undefined : () => { setBuyingPackage(null); setPurchasePromo(null); setPurchaseShortfall(null) }}
          className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-panel w-full max-w-sm p-6 shadow-card-md fl-pop">
            <p className="font-bold text-ink-900 mb-1">{t('client.coachDetail.buyPackage')}</p>
            <p className="text-sm text-ink-500 mb-3">
              {buyingPackage.name} ·{' '}
              {buyingPackage.packageType === 'SESSION_COUNT'
                ? t('client.packagePay.sessionCount', { count: buyingPackage.sessionCount ?? 0 })
                : t('client.packagePay.daysAccess', { count: buyingPackage.durationDays ?? 0 })}
              {membershipCoach === 'RANDOM' && ` · ${t('client.gymDetail.coachAssignedByGym')}`}
            </p>
            {purchasePromo ? (
              <div className="mb-4">
                <p className="text-sm text-ink-500 line-through tabular-nums">{fmt.egp(buyingPackage.price)}</p>
                <p className="text-num-l text-ink-900 tabular-nums">{fmt.egp(purchasePromo.finalAmount)}</p>
              </div>
            ) : (
              <p className="text-num-l text-ink-900 tabular-nums mb-4 tabular-nums">{fmt.egp(buyingPackage.price)}</p>
            )}
            <div className="mb-4">
              <PromoCodeField
                coachProfileId={buyingPackage.coachProfileId}
                amount={Number(buyingPackage.price)}
                onApplied={(codeVal, discountAmount, finalAmount) => { setPurchasePromo({ code: codeVal, discountAmount, finalAmount }); setPurchaseShortfall(null) }}
                onCleared={() => { setPurchasePromo(null); setPurchaseShortfall(null) }}
              />
            </div>
            <div className="mb-4">
              <p className="text-xs font-medium text-ink-700 mb-2">{t('payment.method')}</p>
              <PurchaseMethod method={purchasePayMethod}
                onChange={m => { setPurchasePayMethod(m); setPurchaseShortfall(null) }}
                amountEgp={Number(purchasePromo?.finalAmount ?? buyingPackage.price)}
                shortfall={purchaseShortfall} onAffordableChange={setTokensAffordable} />
            </div>
            {purchaseError && (
              <div className="bg-red-50 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {purchaseError}
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => { setBuyingPackage(null); setPurchasePromo(null); setPurchaseShortfall(null) }}>{t('common.cancel')}</Button>
              <Button fullWidth loading={purchasing}
                disabled={purchasePayMethod === 'TOKENS' && !tokensAffordable} onClick={handlePurchasePackage}>
                {purchasing ? t('payment.processing') : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> {t('common.confirm')}
                  </span>
                )}
              </Button>
            </div>
          </div>
        </Dialog>
      )}


      <OutstandingDebtModal open={feeBlocked} onDismiss={() => setFeeBlocked(false)} />
    </div>
  )
}

/** Card or Tokens for a membership or package bought from the gym's page, and —
 *  for Tokens — what they will cost against the balance. */
function PurchaseMethod({ method, onChange, amountEgp, shortfall, onAffordableChange }: {
  method: PayMethod
  onChange: (m: PayMethod) => void
  amountEgp: number
  shortfall: TokenShortfall | null
  onAffordableChange: (affordable: boolean) => void
}) {
  const { t } = useTranslation()
  return (
    <>
      <div className="flex gap-2">
        {(['VISA', 'TOKENS'] as const).map(m => (
          <button key={m} type="button" onClick={() => onChange(m)} aria-pressed={method === m}
            className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
              method === m
                ? 'bg-brand-fill text-on-fill border-border-brand'
                : 'border-ink-300 text-ink-700'
            }`}>
            {t(m === 'VISA' ? 'payment.visa' : 'tokens.method')}
          </button>
        ))}
      </div>
      {method === 'VISA' ? (
        <p className="text-xs text-ink-500 mt-1.5">{t('payment.viaPaymobDot')}</p>
      ) : (
        <TokenCheckoutSummary amountEgp={amountEgp} shortfall={shortfall} onAffordableChange={onAffordableChange} />
      )}
    </>
  )
}
