import { useEffect, useState } from 'react'
import { Image, FileText, ClipboardList, Check, CreditCard, Banknote, User, Star, CalendarDays } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { Button } from '../../components/Button'
import { StarRating } from '../../components/StarRating'
import { VerifiedBadge } from '../../components/VerifiedBadge'
import { PromoCodeField } from '../../components/PromoCodeField'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { SectionBody } from '../../components/SectionBody'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { coachesApi } from '../../api/coaches'
import { bookingsApi } from '../../api/bookings'
import { certificationsApi, CertificationResponse } from '../../api/certifications'
import { ratingsApi } from '../../api/ratings'
import { packagesApi } from '../../api/packages'
import { portfolioApi } from '../../api/portfolio'
import { waitlistApi } from '../../api/waitlist'
import { ApiError } from '../../api/client'
import type {
  CoachProfileResponse, AvailabilitySlotResponse, CoachRatingResponse,
  CoachPackageResponse, ClientPackageResponse, PackageRatingResponse, PortfolioPhotoResponse,
} from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

type Panel = 'PROFILE' | 'REVIEWS' | 'PACKAGES' | 'BOOK'
type PackagePayMethod = 'VISA' | 'CASH'

// ── Document viewer modal ─────────────────────────────────────────────────────

function CertModal({ cert, onClose }: { cert: CertificationResponse; onClose: () => void }) {
  const isImage = cert?.pdfData?.startsWith('data:image/') ?? false

  return (
    <div className="fixed inset-0 z-50 flex flex-col bg-white">
      {/* Header with back button */}
      <div className="flex items-center gap-3 px-4 py-3 border-b border-ink-100 flex-shrink-0">
        <button
          onClick={onClose}
          className="flex items-center gap-1 text-sm font-semibold text-teal-600"
        >
          ← Back
        </button>
        <p className="text-sm font-semibold text-ink-900 truncate">{cert.title}</p>
      </div>

      {/* Document */}
      <div className="flex-1 overflow-auto bg-ink-50 flex items-start justify-center">
        {isImage && cert.pdfData ? (
          <img src={cert.pdfData} alt={cert.title} className="max-w-full h-auto" />
        ) : cert.pdfData ? (
          <iframe src={cert.pdfData} title={cert.title}
            className="w-full h-full border-none" style={{ minHeight: '80vh' }} />
        ) : (
          <p className="text-sm text-ink-500 mt-8">Document not available.</p>
        )}
      </div>
    </div>
  )
}

// ── Section helpers ───────────────────────────────────────────────────────────

function InfoRow({ label, value }: { label: string; value: string | number | null | undefined }) {
  if (!value && value !== 0) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-right max-w-[65%]">{String(value)}</span>
    </div>
  )
}

// ── Page ──────────────────────────────────────────────────────────────────────

export function ClientCoachDetail() {
  const { coachProfileId } = useParams()
  const navigate           = useNavigate()
  const { profileId }      = useAuth()

  const [ownedPackages, setOwnedPackages] = useState<ClientPackageResponse[]>([])
  const [viewingCert, setViewingCert] = useState<CertificationResponse | null>(null)
  const [selectedDate, setSelectedDate] = useState<string | null>(null)
  const [activePanel, setActivePanel] = useState<Panel | null>(null)

  // Package purchase modal state
  const [buyingPackage, setBuyingPackage] = useState<CoachPackageResponse | null>(null)
  const [packagePayMethod, setPackagePayMethod] = useState<PackagePayMethod>('VISA')
  const [purchasing, setPurchasing] = useState(false)
  const [purchaseError, setPurchaseError] = useState<string | null>(null)
  const [purchaseToast, setPurchaseToast] = useState<string | null>(null)
  const [packagePromo, setPackagePromo] = useState<{ code: string; discountAmount: number; finalAmount: number } | null>(null)

  // Session-type modal state
  const [bookingSlot, setBookingSlot]             = useState<AvailabilitySlotResponse | null>(null)
  const [hasCompletedSession, setHasCompletedSession] = useState(false)
  const [sameDayError, setSameDayError]           = useState<string | null>(null)

  // US-43a — waitlisting a booked slot
  const [waitlistedSlotIds, setWaitlistedSlotIds] = useState<Set<number>>(new Set())
  const [joiningSlotWaitlistId, setJoiningSlotWaitlistId] = useState<number | null>(null)

  function loadOwnedPackages() {
    if (profileId) packagesApi.listForClient(profileId).then(setOwnedPackages).catch(() => {})
  }

  /* Eight endpoints used to sit behind a single Promise.all, so the coach's
     name, photo and rating — everything the visitor came for — waited on the
     slot calendar, the portfolio, both review lists and the package catalogue.
     Each region now loads on its own. */
  const coachSection = useSection(
    () => (coachProfileId ? coachesApi.getById(Number(coachProfileId)) : null),
    [coachProfileId], null as CoachProfileResponse | null, 'Could not load this coach.',
  )
  const slotsSection = useSection(
    () => (coachProfileId ? bookingsApi.listUpcomingSlots(Number(coachProfileId)) : null),
    [coachProfileId], [] as AvailabilitySlotResponse[], 'Could not load open slots.',
  )
  const certsSection = useSection(
    () => (coachProfileId ? certificationsApi.listApproved(Number(coachProfileId)) : null),
    [coachProfileId], [] as CertificationResponse[], 'Could not load certifications.',
  )
  const photosSection = useSection(
    () => (coachProfileId ? portfolioApi.list(Number(coachProfileId)) : null),
    [coachProfileId], [] as PortfolioPhotoResponse[], 'Could not load the portfolio.',
  )
  const packagesSection = useSection(
    () => (coachProfileId
      ? packagesApi.listForCoach(Number(coachProfileId)).then(pkgs => pkgs.filter(p => p.isActive))
      : null),
    [coachProfileId], [] as CoachPackageResponse[], 'Could not load packages.',
  )
  // Session and package ratings merge into one list, so they share a section.
  const reviewsSection = useSection(
    () => {
      if (!coachProfileId) return null
      const id = Number(coachProfileId)
      return Promise.all([
        ratingsApi.listCoachRatings(id),
        ratingsApi.listPackageRatingsForCoach(id),
      ]).then(([session, pkg]) => ({ session, pkg }))
    },
    [coachProfileId],
    { session: [] as CoachRatingResponse[], pkg: [] as PackageRatingResponse[] },
    'Could not load reviews.',
  )

  const coach = coachSection.data
  const slots = slotsSection.data
  const certs = certsSection.data
  const photos = photosSection.data
  const packages = packagesSection.data
  const reviews = reviewsSection.data.session
  const packageReviews = reviewsSection.data.pkg

  useEffect(() => {
    // Whether this client has trained with the coach before gates the inquiry
    // and review affordances — its own small fetch, not a page blocker.
    if (!coachProfileId || !profileId) return
    const id = Number(coachProfileId)
    bookingsApi.listForClient(profileId)
      .then(bs => setHasCompletedSession(
        bs.some(b => b.coachProfileId === id && b.status === 'COMPLETED')))
      .catch(() => {})
    loadOwnedPackages()
  }, [coachProfileId, profileId])

  useEffect(() => {
    // First day with an open slot, once the calendar lands.
    const dates = [...new Set(slots.map(sl => String(sl.slotDate)))].sort()
    if (dates.length > 0) setSelectedDate(prev => prev ?? dates[0])
  }, [slots])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (coachSection.loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-4"><Skeleton className="h-5 w-40 rounded-full" /><SkeletonList rows={3} /></div>
    </div>
  )
  if (coachSection.error) return (
    <div>
      <TopHeader title="" showBack />
      <ErrorBanner message={coachSection.error} onRetry={coachSection.reload} />
    </div>
  )
  if (!coach)  return null

  const id = Number(coachProfileId)

  const SESSION_TYPES = [
    { value: 'INDIVIDUAL',           label: 'Individual',           desc: '1-on-1 in-person session',     assessment: false },
    { value: 'ONLINE',               label: 'Online',               desc: 'Remote coaching session',       assessment: false },
    { value: 'ASSESSMENT_IN_PERSON', label: 'Assessment (In Person)', desc: 'Initial in-person fitness assessment', assessment: true },
    { value: 'ASSESSMENT_ONLINE',    label: 'Assessment (Online)',  desc: 'Initial online fitness assessment',  assessment: true },
  ]

  function handleBookSlot(slot: AvailabilitySlotResponse) {
    setSameDayError(null)
    // Same-day check: does this client already have a booking on this date with this coach?
    const slotDate = String(slot.slotDate)
    const alreadyBookedToday = (slots as any).__clientBookings?.some(
      (b: any) => b.coachProfileId === id
        && b.status !== 'CANCELLED'
        && new Date(b.scheduledStart).toISOString().slice(0, 10) === slotDate
    )
    if (alreadyBookedToday) {
      setSameDayError('You already have a session with this coach on this day.')
      return
    }
    setBookingSlot(slot)
  }

  async function handleJoinSlotWaitlist(slot: AvailabilitySlotResponse) {
    if (!profileId) return
    setJoiningSlotWaitlistId(slot.id)
    try {
      await waitlistApi.joinSlotWaitlist(slot.id, profileId)
      setWaitlistedSlotIds(prev => new Set(prev).add(slot.id))
    } catch (err) {
      setSameDayError(err instanceof ApiError ? err.message : 'Could not join the waitlist.')
    } finally {
      setJoiningSlotWaitlistId(null)
    }
  }

  function handleSelectSessionType(type: string, label: string) {
    const slot = bookingSlot!
    setBookingSlot(null)
    navigate(`/client/coach/${id}/confirm`, { state: { slot, sessionType: type, sessionLabel: label } })
  }

  async function handlePurchasePackageCash() {
    if (!buyingPackage || !profileId) return
    setPurchasing(true); setPurchaseError(null)
    try {
      await packagesApi.purchase({
        clientProfileId: profileId,
        coachPackageId: buyingPackage.id,
        promoCode: packagePromo?.code ?? null,
      })
      setBuyingPackage(null)
      setPackagePromo(null)
      loadOwnedPackages()
      setPurchaseToast('Package purchased! View it under My Packages.')
      setTimeout(() => setPurchaseToast(null), 3000)
    } catch (err) {
      setPurchaseError(err instanceof ApiError ? err.message : 'Could not complete purchase.')
    } finally {
      setPurchasing(false)
    }
  }

  function handlePackagePayConfirm() {
    if (!buyingPackage) return
    if (packagePayMethod === 'CASH') {
      handlePurchasePackageCash()
    } else {
      // Visa — same procedure as session/class bookings: navigate to a
      // dedicated payment page, the purchase only completes there.
      const pkg = buyingPackage
      setBuyingPackage(null)
      setPackagePromo(null)
      navigate(`/client/package-pay/${id}/${pkg.id}`)
    }
  }

  // Group slots by date for the date-picker UI — slots that fall inside the
  // coach's minimum notice window are hidden rather than shown then rejected.
  const noticeCutoff = coach.minNoticeHours != null
    ? new Date(Date.now() + coach.minNoticeHours * 60 * 60 * 1000)
    : null
  const slotsByDate = slots
    .filter(s => !noticeCutoff || new Date(`${s.slotDate}T${s.startTime}`) >= noticeCutoff)
    .reduce<Record<string, AvailabilitySlotResponse[]>>((acc, s) => {
      const d = String(s.slotDate)
      ;(acc[d] = acc[d] ?? []).push(s)
      return acc
    }, {})

  const availableDates = Object.keys(slotsByDate).sort()

  const slotsForDate = selectedDate ? (slotsByDate[selectedDate] ?? []) : []

  const now = new Date()
  // Owning ANY active package with a coach blocks buying ANY of that coach's
  // packages — not just the exact one already held.
  const hasActivePackageWithCoach = ownedPackages.some(p =>
    p.coachProfileId === id
    && (p.expiresAt == null || new Date(p.expiresAt) > now)
    && (p.sessionsRemaining == null || p.sessionsRemaining > 0))

  // Combines session and package reviews — both count toward this coach's
  // rating aggregate, so both should be visible here too.
  const writtenReviews = [
    ...reviews.map(r => ({ key: `session-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
    ...packageReviews.map(r => ({ key: `package-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
  ]
    .filter(r => r.reviewText && r.reviewText.trim().length > 0)
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())

  const PANELS: { key: Panel; label: string; icon: React.ReactNode }[] = [
    { key: 'PROFILE',  label: 'Profile',        icon: <User className="w-4 h-4" /> },
    { key: 'REVIEWS',  label: 'Reviews',        icon: <Star className="w-4 h-4" /> },
    { key: 'PACKAGES', label: 'Packages',       icon: <ClipboardList className="w-4 h-4" /> },
    { key: 'BOOK',     label: 'Book a Session', icon: <CalendarDays className="w-4 h-4" /> },
  ]

  return (
    <>
      {viewingCert && (
        <CertModal cert={viewingCert} onClose={() => setViewingCert(null)} />
      )}

      {purchaseToast && (
        <div className="fixed top-3 left-1/2 -translate-x-1/2 z-[60] bg-teal-50 border border-teal-100
                        text-teal-700 text-sm rounded-xl px-4 py-3 shadow-lg max-w-[90%]">
          {purchaseToast}
        </div>
      )}

      {buyingPackage && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">Buy this package?</p>
            <p className="text-sm text-ink-500 mb-3">
              {buyingPackage.name} ·{' '}
              {buyingPackage.packageType === 'SESSION_COUNT'
                ? `${buyingPackage.sessionCount} sessions`
                : `${buyingPackage.durationDays} days access`}
            </p>
            {packagePromo ? (
              <div className="mb-4">
                <p className="text-sm text-ink-400 line-through">{formatEGP(buyingPackage.price)}</p>
                <p className="text-2xl font-bold text-teal-700">{formatEGP(packagePromo.finalAmount)}</p>
              </div>
            ) : (
              <p className="text-2xl font-bold text-teal-700 mb-4">{formatEGP(buyingPackage.price)}</p>
            )}

            <p className="text-xs font-medium text-ink-600 mb-2">Payment method</p>
            <div className="flex gap-3 mb-4">
              {(['VISA', 'CASH'] as PackagePayMethod[]).map(m => (
                <button key={m} onClick={() => setPackagePayMethod(m)}
                  className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                              transition-colors ${
                    packagePayMethod === m ? 'border-teal-600 bg-teal-50' : 'border-ink-200'
                  }`}>
                  {m === 'VISA'
                    ? <CreditCard className="w-5 h-5 text-teal-600" />
                    : <Banknote className="w-5 h-5 text-teal-600" />}
                  <span className={`text-sm font-semibold ${
                    packagePayMethod === m ? 'text-teal-700' : 'text-ink-900'
                  }`}>{m === 'VISA' ? 'Visa' : 'Cash'}</span>
                </button>
              ))}
            </div>

            <div className="mb-4">
              <PromoCodeField
                coachProfileId={id}
                amount={Number(buyingPackage.price)}
                onApplied={(codeVal, discountAmount, finalAmount) => setPackagePromo({ code: codeVal, discountAmount, finalAmount })}
                onCleared={() => setPackagePromo(null)}
              />
            </div>
            {purchaseError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {purchaseError}
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => { setBuyingPackage(null); setPackagePromo(null) }}>Cancel</Button>
              <Button fullWidth loading={purchasing} onClick={handlePackagePayConfirm}>
                {purchasing ? 'Processing…' : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> {packagePayMethod === 'CASH' ? 'Confirm' : 'Continue to Payment'}
                  </span>
                )}
              </Button>
            </div>
          </div>
        </div>
      )}

      {/* Session type selection modal */}
      {bookingSlot && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <div className="flex items-center gap-3 mb-4">
              <button onClick={() => setBookingSlot(null)}
                className="text-sm font-semibold text-teal-600">
                ← Back
              </button>
              <p className="font-bold text-ink-900">Choose session type</p>
            </div>
            <p className="text-sm text-ink-500 mb-4">
              {new Date(bookingSlot.slotDate).toLocaleDateString(undefined, {
                weekday: 'short', month: 'short', day: 'numeric',
              })}
              {' · '}{String(bookingSlot.startTime).slice(0,5)} – {String(bookingSlot.endTime).slice(0,5)}
            </p>
            <p className="text-xs text-ink-500 mb-3">
              This is an{' '}
              <span className="font-semibold">
                {bookingSlot.deliveryMode === 'ONLINE' ? 'online' : 'in-person'}
              </span>{' '}
              slot, so only {bookingSlot.deliveryMode === 'ONLINE' ? 'online' : 'in-person'}{' '}
              session types are available.
            </p>
            <div className="space-y-2">
              {/* A slot's delivery mode decides what can be booked into it: an
                  in-person slot is a room and a time, and can't host an online
                  session. Filtering here matches the server-side rule. */}
              {SESSION_TYPES
                .filter(t => (bookingSlot.deliveryMode === 'ONLINE')
                  ? t.value.includes('ONLINE')
                  : !t.value.includes('ONLINE'))
                .map(t => {
                const disabled = t.assessment && hasCompletedSession
                return (
                  <button key={t.value} disabled={disabled}
                    onClick={() => handleSelectSessionType(t.value, t.label)}
                    className={`w-full flex items-start gap-3 p-3 rounded-xl border-2 text-left
                                transition-colors ${
                      disabled
                        ? 'border-ink-100 bg-ink-50 opacity-50 cursor-not-allowed'
                        : 'border-ink-200 hover:border-teal-500 hover:bg-teal-50'
                    }`}>
                    <div className="flex-1">
                      <p className={`text-sm font-semibold ${disabled ? 'text-ink-400' : 'text-ink-900'}`}>
                        {t.label}
                      </p>
                      <p className="text-xs text-ink-500">{t.desc}</p>
                      {disabled && (
                        <p className="text-xs text-amber-600 mt-0.5">
                          Only available for first-time clients
                        </p>
                      )}
                    </div>
                    {!disabled && <span className="text-teal-600 text-sm mt-0.5">→</span>}
                  </button>
                )
              })}
            </div>
          </div>
        </div>
      )}

      <div>
        <TopHeader title={coach.fullName} showBack />
        <div className="px-5 space-y-4 pb-8">

          <Card className="flex items-center gap-4">
            <div className="w-16 h-16 rounded-full bg-teal-100 overflow-hidden flex items-center
                            justify-center text-2xl font-bold text-teal-700 flex-shrink-0">
              {coach.photoImage
                ? <img src={coach.photoImage} alt="" className="w-full h-full object-cover" />
                : coach.fullName.charAt(0)}
            </div>
            <div className="flex-1 min-w-0">
              <div className="flex items-center gap-2 flex-wrap">
                <p className="font-bold text-ink-900 text-lg">{coach.fullName}</p>
                {coach.isVerifiedTopCoach && <VerifiedBadge />}
              </div>
              {coach.city && <p className="text-sm text-ink-500">{coach.city}</p>}
              {coach.ratingCount > 0 && (
                <div className="flex items-center gap-1.5 mt-1">
                  <StarRating value={coach.averageRating ?? 0} size={14} />
                  <span className="text-xs text-ink-500">
                    {coach.averageRating?.toFixed(1)} ({coach.ratingCount})
                  </span>
                </div>
              )}
              <div className="flex flex-wrap gap-1 mt-1">
                {coach.offersOnline && (
                  <span className="text-xs bg-teal-50 text-teal-700 px-2 py-0.5 rounded-pill font-medium">
                    Online available
                  </span>
                )}
                <span className="text-xs bg-ink-100 text-ink-600 px-2 py-0.5 rounded-pill">
                  {coach.isIndependent
                    ? 'Independent'
                    : coach.affiliatedGymDisplay ? `Works at ${coach.affiliatedGymDisplay}` : 'Gym affiliated'}
                </span>
              </div>
            </div>
          </Card>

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
                <InfoRow label="Date of birth" value={coach.dateOfBirth
                  ? new Date(coach.dateOfBirth).toLocaleDateString(undefined, {
                      year: 'numeric', month: 'long', day: 'numeric' })
                  : null} />
                <InfoRow label="City"              value={coach.city} />
                <InfoRow label="Experience"        value={
                  coach.experienceYears != null
                    ? `${coach.experienceYears} year${coach.experienceYears !== 1 ? 's' : ''}`
                    : null} />
                <InfoRow label="Gym affiliation"   value={coach.affiliatedGymDisplay} />
              </CollapsibleSection>

              {coach.bio && (
                <CollapsibleSection title="Bio">
                  <p className="text-sm text-ink-700 leading-relaxed pt-3">{coach.bio}</p>
                </CollapsibleSection>
              )}

              {coach.experienceDescription && (
                <CollapsibleSection title="Experience">
                  <p className="text-sm text-ink-700 leading-relaxed pt-3">{coach.experienceDescription}</p>
                </CollapsibleSection>
              )}

              {coach.specialtyNames.length > 0 && (
                <CollapsibleSection title="Specialties">
                  <div className="flex flex-wrap gap-2 pt-3">
                    {coach.specialtyNames.map(s => (
                      <span key={s}
                        className="text-xs bg-teal-50 text-teal-700 px-3 py-1 rounded-pill font-medium">
                        {s}
                      </span>
                    ))}
                  </div>
                </CollapsibleSection>
              )}

              {certs.length > 0 && (
                <CollapsibleSection title="Certifications">
                  <div className="space-y-2 pt-3">
                    {certs.map(cert => (
                      <button key={cert.id} onClick={() => setViewingCert(cert)}
                        className="w-full flex items-center justify-between p-3 rounded-xl
                                   border border-ink-100 hover:border-teal-300 hover:bg-teal-50
                                   transition-colors text-left">
                        <div className="flex items-center gap-2">
                          {cert?.pdfData?.startsWith('data:image/') ?? false
                            ? <Image className="w-4 h-4 text-teal-600 flex-shrink-0" />
                            : <FileText className="w-4 h-4 text-teal-600 flex-shrink-0" />}
                          <p className="text-sm font-medium text-ink-900">{cert.title}</p>
                        </div>
                        <span className="text-xs text-teal-600 font-semibold flex-shrink-0 ml-2">
                          View →
                        </span>
                      </button>
                    ))}
                  </div>
                  <p className="text-xs text-ink-400 mt-2">All certifications verified by FitLink admin.</p>
                </CollapsibleSection>
              )}

              {photos.length > 0 && (
                <CollapsibleSection title="Portfolio">
                  <div className="grid grid-cols-2 gap-2 pt-3">
                    {photos.map(photo => (
                      <div key={photo.id} className="rounded-xl overflow-hidden border border-ink-100">
                        <img src={photo.imageData} alt={photo.caption ?? 'Portfolio photo'} className="w-full h-32 object-cover" />
                        {photo.caption && (
                          <p className="text-[11px] text-ink-600 px-2 py-1 truncate">{photo.caption}</p>
                        )}
                      </div>
                    ))}
                  </div>
                </CollapsibleSection>
              )}

              {!coach.bio && !coach.experienceDescription && coach.specialtyNames.length === 0 && certs.length === 0 && (
                <p className="text-sm text-ink-500 text-center py-4">No additional profile details yet.</p>
              )}
            </div>
          )}

          {activePanel === 'REVIEWS' && (
            <Card>
              <p className="font-semibold text-ink-900 mb-3">Reviews</p>
              <SectionBody section={reviewsSection} rows={2}>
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
              </SectionBody>
            </Card>
          )}

          {activePanel === 'PACKAGES' && (
            <Card>
              <p className="font-semibold text-ink-900 mb-3 inline-flex items-center gap-1.5">
                <ClipboardList className="w-4 h-4 text-teal-600" /> Packages
              </p>
              <SectionBody section={packagesSection} rows={2}>
              {packages.length === 0 ? (
                <p className="text-sm text-ink-500">No packages available.</p>
              ) : (
                <div className="space-y-2">
                  {packages.map(p => {
                    const alreadyActive = hasActivePackageWithCoach
                    return (
                      <div key={p.id} className="flex justify-between items-center p-3 rounded-xl border border-ink-100">
                        <div>
                          <div className="flex items-center gap-2">
                            <p className="text-sm font-medium text-ink-900">{p.name}</p>
                            <span className={`text-[10px] font-semibold px-1.5 py-0.5 rounded-pill ${
                              p.isOnline ? 'bg-teal-100 text-teal-700' : 'bg-ink-100 text-ink-600'
                            }`}>
                              {p.isOnline ? 'Online' : 'In-person'}
                            </span>
                          </div>
                          <p className="text-xs text-ink-500">
                            {p.packageType === 'SESSION_COUNT'
                              ? `${p.sessionCount} sessions`
                              : `${p.durationDays} days access`}
                            {' · '}{formatEGP(p.price)}
                          </p>
                        </div>
                        <Button className="h-11 px-4 text-sm" disabled={alreadyActive}
                          onClick={() => setBuyingPackage(p)}>
                          {alreadyActive ? 'Active' : 'Buy'}
                        </Button>
                      </div>
                    )
                  })}
                </div>
              )}
              </SectionBody>
            </Card>
          )}

          {activePanel === 'BOOK' && (
            <div>
              <p className="font-semibold text-ink-900 mb-3">Book a Session</p>

              {coach.minNoticeHours != null && (
                <p className="text-xs text-ink-500 mb-3">
                  This coach requires at least {coach.minNoticeHours} hour{coach.minNoticeHours !== 1 ? 's' : ''} of
                  advance notice for bookings.
                </p>
              )}

              {sameDayError && (
                <div className="bg-amber-50 border border-amber-100 text-amber-700 text-xs
                                rounded-xl px-4 py-3 mb-3">
                  {sameDayError}
                </div>
              )}

              <SectionBody section={slotsSection} rows={2}>
              {availableDates.length === 0 ? (
                <p className="text-sm text-ink-500">No upcoming slots at the moment.</p>
              ) : (
                <>
                  {/* Date chips */}
                  <div className="flex gap-2 overflow-x-auto pb-2 mb-3 -mx-1 px-1">
                    {availableDates.map(d => {
                      const label = new Date(d).toLocaleDateString(undefined, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })
                      const isSelected = d === selectedDate
                      return (
                        <button
                          key={d}
                          onClick={() => setSelectedDate(d)}
                          className={`flex-shrink-0 px-4 py-2 rounded-pill text-sm font-semibold
                                      border transition-colors ${
                            isSelected
                              ? 'bg-teal-600 text-white border-teal-600'
                              : 'border-ink-200 text-ink-700 bg-white'
                          }`}
                        >
                          {label}
                        </button>
                      )
                    })}
                  </div>

                  {/* Slots for selected date — booked ones offer a waitlist instead */}
                  <div className="space-y-2">
                    {slotsForDate.map(slot => (
                      <Card key={slot.id} className="flex justify-between items-center">
                        <div>
                          <p className="text-sm font-medium text-ink-900">
                            {String(slot.startTime).slice(0, 5)} – {String(slot.endTime).slice(0, 5)}
                          </p>
                          {/* Visible before tapping: the slot's mode decides
                              which session types are on offer, so a client
                              shouldn't have to open it to find out. */}
                          <span className={`inline-block text-[11px] font-medium px-2 py-0.5 rounded-full mt-0.5 ${
                            slot.deliveryMode === 'ONLINE'
                              ? 'text-indigo-700 bg-indigo-50'
                              : 'text-ink-600 bg-ink-100'
                          }`}>
                            {slot.deliveryMode === 'ONLINE' ? 'Online' : 'In person'}
                          </span>
                          {slot.isBooked && <p className="text-xs text-ink-400">Booked</p>}
                        </div>
                        {slot.isBooked ? (
                          <Button variant="outline" className="h-11 px-4 text-sm"
                            disabled={waitlistedSlotIds.has(slot.id) || joiningSlotWaitlistId === slot.id}
                            onClick={() => handleJoinSlotWaitlist(slot)}>
                            {waitlistedSlotIds.has(slot.id)
                              ? 'On Waitlist'
                              : joiningSlotWaitlistId === slot.id ? 'Joining…' : 'Join Waitlist'}
                          </Button>
                        ) : (
                          <Button className="h-11 px-4 text-sm"
                            onClick={() => handleBookSlot(slot)}>
                            Book
                          </Button>
                        )}
                      </Card>
                    ))}
                  </div>
                </>
              )}
              </SectionBody>
            </div>
          )}

        </div>
      </div>
    </>
  )
}
