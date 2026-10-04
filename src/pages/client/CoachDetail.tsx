import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Image, FileText, ClipboardList, Check, User, Star, CalendarDays } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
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
import { CertModal } from '../../components/CertModal'
import { MetricStrip, PhotoHero } from '../../components/CoachUI'
import { OutstandingDebtModal } from '../../components/OutstandingDebtModal'
import { isUnpaidFeeError } from '../../lib/blockingErrors'
import type {
  CoachProfileResponse, AvailabilitySlotResponse, CoachRatingResponse,
  CoachPackageResponse, ClientPackageResponse, PackageRatingResponse, PortfolioPhotoResponse,
} from '../../types'
import { deliveryLabelKey, hasOnlineComponent } from '../../lib/packageDelivery'
import { holdsInPersonPackage } from '../../lib/passes'
import { useIdempotencyKey } from '../../hooks/useIdempotencyKey'
import { isImageDoc } from '../../lib/storedFile'

type Panel = 'PROFILE' | 'REVIEWS' | 'PACKAGES' | 'BOOK'

// ── Document viewer modal ─────────────────────────────────────────────────────


// ── Section helpers ───────────────────────────────────────────────────────────

function InfoRow({ label, value }: { label: string; value: string | number | null | undefined }) {
  if (!value && value !== 0) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-end max-w-[65%]">{String(value)}</span>
    </div>
  )
}

/** One open block of the coach's profile panel: a heading and its content. */
function ProfileSection({ title, children }: { title: string; children: React.ReactNode }) {
  return (
    <section>
      <h3 className="text-h3 text-ink-900">{title}</h3>
      <div className="[&>*:first-child]:pt-2">{children}</div>
    </section>
  )
}

// ── Page ──────────────────────────────────────────────────────────────────────

export function ClientCoachDetail() {
  const { t } = useTranslation()
  const idempotency = useIdempotencyKey()
  const fmt = useFormat()
  const { coachProfileId } = useParams()
  const navigate           = useNavigate()
  const { profileId }      = useAuth()

  const [ownedPackages, setOwnedPackages] = useState<ClientPackageResponse[]>([])
  const [viewingCert, setViewingCert] = useState<CertificationResponse | null>(null)
  const [selectedDate, setSelectedDate] = useState<string | null>(null)
  const [activePanel, setActivePanel] = useState<Panel | null>(null)

  // Package purchase modal state
  const [buyingPackage, setBuyingPackage] = useState<CoachPackageResponse | null>(null)
  const [purchasing, setPurchasing] = useState(false)
  const [feeBlocked, setFeeBlocked] = useState(false)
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
    // A suspended or unapproved coach answers a client 404 (Discoverability on
    // the server), whether the link is old or was never good — worded as such.
    () => (coachProfileId ? coachesApi.getById(Number(coachProfileId)).catch((err: unknown) => {
      throw err instanceof ApiError && err.status === 404
        ? new ApiError(404, t('client.unavailable.coach'), null) : err
    }) : null),
    [coachProfileId], null as CoachProfileResponse | null, t('gym.coachBookings.loadFailed'),
  )
  const slotsSection = useSection(
    () => (coachProfileId ? bookingsApi.listUpcomingSlots(Number(coachProfileId)) : null),
    [coachProfileId], [] as AvailabilitySlotResponse[], t('reschedule.loadFailed'),
  )
  const certsSection = useSection(
    () => (coachProfileId ? certificationsApi.listApproved(Number(coachProfileId)) : null),
    [coachProfileId], [] as CertificationResponse[], t('coachDetail.certsFailed'),
  )
  const photosSection = useSection(
    () => (coachProfileId ? portfolioApi.list(Number(coachProfileId)) : null),
    [coachProfileId], [] as PortfolioPhotoResponse[], t('coachDetail.portfolioFailed'),
  )
  const packagesSection = useSection(
    () => (coachProfileId
      ? packagesApi.listForCoach(Number(coachProfileId)).then(pkgs => pkgs.filter(p => p.isActive))
      : null),
    [coachProfileId], [] as CoachPackageResponse[], t('client.packages.loadFailed'),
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
    t('coachDetail.reviewsFailed'),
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
    { value: 'INDIVIDUAL',           label: t('sessionType.INDIVIDUAL'),           desc: t('sessionType.desc.INDIVIDUAL'),           assessment: false },
    { value: 'ONLINE',               label: t('sessionType.ONLINE'),               desc: t('sessionType.desc.ONLINE'),               assessment: false },
    { value: 'ASSESSMENT_IN_PERSON', label: t('sessionType.ASSESSMENT_IN_PERSON'), desc: t('sessionType.desc.ASSESSMENT_IN_PERSON'), assessment: true },
    { value: 'ASSESSMENT_ONLINE',    label: t('sessionType.ASSESSMENT_ONLINE'),    desc: t('sessionType.desc.ASSESSMENT_ONLINE'),    assessment: true },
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
      setSameDayError(t('client.coachDetail.sameDay'))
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
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      setSameDayError(err instanceof ApiError ? err.message : t('client.coachDetail.waitlistFailed'))
    } finally {
      setJoiningSlotWaitlistId(null)
    }
  }

  function handleSelectSessionType(type: string, label: string) {
    const slot = bookingSlot!
    setBookingSlot(null)
    navigate(`/client/coach/${id}/confirm`, { state: { slot, sessionType: type, sessionLabel: label } })
  }

  /** Card or Tokens is chosen on the package's own checkout, the same way a
   *  session's is — the purchase only completes there. */
  function handlePackagePayConfirm() {
    if (!buyingPackage) return
    const pkg = buyingPackage
    setBuyingPackage(null)
    setPackagePromo(null)
    navigate(`/client/package-pay/${id}/${pkg.id}`)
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
  // In person is paused with a suspended gym, except from a package already held.
  const inPersonClosed = !!coach?.inPersonPaused && !holdsInPersonPackage(ownedPackages, id)

  // Combines session and package reviews — both count toward this coach's
  // rating aggregate, so both should be visible here too.
  const writtenReviews = [
    ...reviews.map(r => ({ key: `session-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
    ...packageReviews.map(r => ({ key: `package-${r.id}`, clientFullName: r.clientFullName, stars: r.stars, reviewText: r.reviewText, createdAt: r.createdAt })),
  ]
    .filter(r => r.reviewText && r.reviewText.trim().length > 0)
    .sort((a, b) => new Date(b.createdAt).getTime() - new Date(a.createdAt).getTime())

  const PANELS: { key: Panel; label: string; icon: React.ReactNode }[] = [
    { key: 'PROFILE',  label: t('client.profile.title'),            icon: <User className="w-4 h-4" /> },
    { key: 'REVIEWS',  label: t('coachDetail.reviews'),             icon: <Star className="w-4 h-4" /> },
    { key: 'PACKAGES', label: t('coach.availability.packages'),     icon: <ClipboardList className="w-4 h-4" /> },
    { key: 'BOOK',     label: t('client.coachDetail.bookSession'),  icon: <CalendarDays className="w-4 h-4" /> },
  ]

  return (
    <>
      {viewingCert && (
        <CertModal cert={viewingCert} onClose={() => setViewingCert(null)} />
      )}

      {purchaseToast && (
        <div className="fixed top-3 left-1/2 -translate-x-1/2 z-[60] bg-surface-tint-1
                        text-brand text-sm rounded-xl px-4 py-3 shadow-lg max-w-[90%]">
          {purchaseToast}
        </div>
      )}

      {buyingPackage && (
        <Dialog label={t('client.coachDetail.buyPackage')}
          onClose={purchasing ? undefined : () => { setBuyingPackage(null); setPackagePromo(null) }}
          className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-panel w-full max-w-sm p-6 shadow-card-md fl-pop">
            <p className="font-bold text-ink-900 mb-1">{t('client.coachDetail.buyPackage')}</p>
            <p className="text-sm text-ink-500 mb-3">
              {buyingPackage.name} ·{' '}
              {buyingPackage.packageType === 'SESSION_COUNT'
                ? t('client.packagePay.sessionCount', { count: buyingPackage.sessionCount ?? 0 })
                : t('client.packagePay.daysAccess', { count: buyingPackage.durationDays ?? 0 })}
            </p>
            {packagePromo ? (
              <div className="mb-4">
                <p className="text-sm text-ink-500 line-through tabular-nums">{fmt.egp(buyingPackage.price)}</p>
                <p className="text-num-l text-ink-900 tabular-nums">{fmt.egp(packagePromo.finalAmount)}</p>
              </div>
            ) : (
              <p className="text-num-l text-ink-900 tabular-nums mb-4 tabular-nums">{fmt.egp(buyingPackage.price)}</p>
            )}

            <div className="mb-4">
              <PromoCodeField
                coachProfileId={id}
                amount={Number(buyingPackage.price)}
                onApplied={(codeVal, discountAmount, finalAmount) => setPackagePromo({ code: codeVal, discountAmount, finalAmount })}
                onCleared={() => setPackagePromo(null)}
              />
            </div>
            {purchaseError && (
              <div className="bg-red-50 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {purchaseError}
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => { setBuyingPackage(null); setPackagePromo(null) }}>{t('common.cancel')}</Button>
              <Button fullWidth loading={purchasing} onClick={handlePackagePayConfirm}>
                {purchasing ? t('payment.processing') : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> {t('client.coachDetail.continueToPayment')}
                  </span>
                )}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {/* Session type selection modal */}
      {bookingSlot && (
        <Dialog label={t('client.coachDetail.chooseSessionType')} onClose={() => setBookingSlot(null)}
          className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-6 shadow-xl">
            <div className="flex items-center gap-3 mb-4">
              <button onClick={() => setBookingSlot(null)}
                className="text-sm font-semibold text-brand">
                {t('client.coachDetail.backArrow')}
              </button>
              <p className="font-bold text-ink-900">{t('client.coachDetail.chooseSessionType')}</p>
            </div>
            <p className="text-sm text-ink-500 mb-4">
              {fmt.date(bookingSlot.slotDate, {
                weekday: 'short', month: 'short', day: 'numeric',
              })}
              {' · '}{String(bookingSlot.startTime).slice(0,5)} – {String(bookingSlot.endTime).slice(0,5)}
            </p>
            <p className="text-xs text-ink-500 mb-3">
              {t(bookingSlot.deliveryMode === 'ONLINE'
                ? 'client.coachDetail.onlineSlotNote'
                : 'client.coachDetail.inPersonSlotNote')}
            </p>
            <div className="space-y-2">
              {/* A slot's delivery mode decides what can be booked into it: an
                  in-person slot is a room and a time, and can't host an online
                  session. Filtering here matches the server-side rule. */}
              {/* `st`, not `t` — the loop variable used to shadow the translator. */}
              {SESSION_TYPES
                .filter(st => (bookingSlot.deliveryMode === 'ONLINE')
                  ? st.value.includes('ONLINE')
                  : !st.value.includes('ONLINE'))
                .map(st => {
                const disabled = st.assessment && hasCompletedSession
                return (
                  <button key={st.value} disabled={disabled}
                    onClick={() => handleSelectSessionType(st.value, st.label)}
                    className={`w-full flex items-start gap-3 p-3 rounded-xl border-2 text-start
                                transition-colors ${
                      disabled
                        ? 'border-ink-100 bg-ink-100 opacity-50 cursor-not-allowed'
                        : 'border-line hover:border-border-brand hover:bg-surface-tint-1'
                    }`}>
                    <div className="flex-1">
                      <p className={`text-sm font-semibold ${disabled ? 'text-ink-500' : 'text-ink-900'}`}>
                        {st.label}
                      </p>
                      <p className="text-xs text-ink-500">{st.desc}</p>
                      {disabled && (
                        <p className="text-xs text-amber-600 mt-0.5">
                          {t('client.coachDetail.firstTimeOnly')}
                        </p>
                      )}
                    </div>
                    {!disabled && <span className="text-brand text-sm mt-0.5">→</span>}
                  </button>
                )
              })}
            </div>
          </div>
        </Dialog>
      )}

      <div>
        <TopHeader title={coach.fullName} showBack />
        <div className="px-5 space-y-4 pb-8">

          {/* The coach first (owner, 2026-10-03): their photo full width with
              name, focus and rating set on it, then three facts, the bio and
              specialties in the open. The four panels below work as before. */}
          <div className="-mx-5">
            <PhotoHero image={coach.photoImage} aspect="4 / 3">
              {coach.isVerifiedTopCoach && <div className="mb-2"><VerifiedBadge /></div>}
              <p className="text-display text-white">{coach.fullName}</p>
              <p className="text-body text-white/85 mt-1 truncate">
                {[coach.specialtyNames[0], coach.city].filter(Boolean).join(' · ')}
              </p>
              {coach.ratingCount > 0 && (
                <p className="mt-2 inline-flex items-center gap-1.5 text-sm font-semibold text-white">
                  <Star className="w-4 h-4 text-rating fill-current" aria-hidden />
                  <bdi className="tabular-nums">{coach.averageRating?.toFixed(1)}</bdi>
                  <span className="font-normal text-white/75">({coach.ratingCount})</span>
                </p>
              )}
            </PhotoHero>
          </div>

          <MetricStrip className="pt-1" items={[
            { label: t('client.coachDetail.ratingLabel'), value: coach.ratingCount > 0 ? (coach.averageRating ?? 0).toFixed(1) : '–' },
            { label: t('client.coachDetail.ratingsCount'), value: String(coach.ratingCount) },
            { label: t('client.coachDetail.yearsCoaching'), value: coach.experienceYears != null ? String(coach.experienceYears) : '–' },
          ]} />

          <div className="flex flex-wrap gap-1.5">
            {coach.offersOnline && (
              <span className="text-xs bg-surface-tint-1 text-brand px-2.5 py-1 rounded-pill font-semibold">
                {t('client.coachDetail.onlineAvailable')}
              </span>
            )}
            <span className="text-xs bg-ink-100 text-ink-700 px-2.5 py-1 rounded-pill font-medium">
              {coach.isIndependent
                ? t('coachDetail.independent')
                : coach.affiliatedGymDisplay
                  ? t('coachDetail.worksAt', { name: coach.affiliatedGymDisplay })
                  : t('coachDetail.gymAffiliated')}
            </span>
          </div>

          {coach.bio && (
            <section className="pt-2">
              <h2 className="text-h2 text-ink-900">{t('client.coachDetail.about')}</h2>
              <p className="text-body text-ink-700 mt-2 whitespace-pre-line" dir="auto">{coach.bio}</p>
            </section>
          )}

          {coach.specialtyNames.length > 0 && (
            <div className="flex flex-wrap gap-2">
              {coach.specialtyNames.map(s => (
                <span key={s} className="text-xs bg-surface-tint-1 text-brand px-3 py-1.5 rounded-pill font-semibold">{s}</span>
              ))}
            </div>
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
            <div className="space-y-6 pt-2 fl-fade-in">
              <ProfileSection title={t('coach.clientDetail.about')}>
                <InfoRow label={t('auth.field.dateOfBirth')} value={coach.dateOfBirth
                  ? fmt.date(coach.dateOfBirth, {
                      year: 'numeric', month: 'long', day: 'numeric' })
                  : null} />
                <InfoRow label={t('auth.field.city')}              value={coach.city} />
                <InfoRow label={t('coachDetail.experience')}        value={
                  coach.experienceYears != null
                    ? `${coach.experienceYears} year${coach.experienceYears !== 1 ? 's' : ''}`
                    : null} />
                <InfoRow label={t('coachDetail.gymAffiliation')}   value={coach.affiliatedGymDisplay} />
              </ProfileSection>

              {coach.experienceDescription && (
                <ProfileSection title={t('coachDetail.experience')}>
                  <p className="text-sm text-ink-700 leading-relaxed pt-3">{coach.experienceDescription}</p>
                </ProfileSection>
              )}

              {certs.length > 0 && (
                <ProfileSection title={t('coachDetail.certifications')}>
                  <div className="space-y-2 pt-3">
                    {certs.map(cert => (
                      <button key={cert.id} onClick={() => setViewingCert(cert)}
                        className="w-full flex items-center justify-between p-3 rounded-xl
                                   border border-ink-100 hover:border-border-brand-subtle hover:bg-surface-tint-1
                                   transition-colors text-start">
                        <div className="flex items-center gap-2">
                          {isImageDoc(cert?.pdfData, cert?.contentType)
                            ? <Image className="w-4 h-4 text-brand flex-shrink-0" />
                            : <FileText className="w-4 h-4 text-brand flex-shrink-0" />}
                          <p className="text-sm font-medium text-ink-900">{cert.title}</p>
                        </div>
                        <span className="text-xs text-brand font-semibold flex-shrink-0 ms-2">
                          View →
                        </span>
                      </button>
                    ))}
                  </div>
                  <p className="text-xs text-ink-500 mt-2">{t('coachDetail.certsVerified')}</p>
                </ProfileSection>
              )}

              {photos.length > 0 && (
                <ProfileSection title={t('coachDetail.portfolio')}>
                  <div className="grid grid-cols-2 gap-2 pt-3">
                    {photos.map(photo => (
                      <div key={photo.id} className="rounded-xl overflow-hidden border border-ink-100">
                        <img src={photo.imageData} alt={photo.caption ?? t('coachDetail.portfolioPhoto')} loading="lazy" decoding="async" className="w-full h-32 object-cover" />
                        {photo.caption && (
                          <p className="text-[11px] text-ink-700 px-2 py-1 truncate">{photo.caption}</p>
                        )}
                      </div>
                    ))}
                  </div>
                </ProfileSection>
              )}

              {!coach.bio && !coach.experienceDescription && coach.specialtyNames.length === 0 && certs.length === 0 && (
                <p className="text-sm text-ink-500 text-center py-4">{t('client.coachDetail.noDetails')}</p>
              )}
            </div>
          )}

          {activePanel === 'REVIEWS' && (
            <section className="pt-2 fl-fade-in">
              <h2 className="text-h2 text-ink-900 mb-1">{t('coachDetail.reviews')}</h2>
              <SectionBody section={reviewsSection} rows={2}>
              {writtenReviews.length === 0 ? (
                <p className="text-sm text-ink-500">{t('coachDetail.noReviews')}</p>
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
              </SectionBody>
            </section>
          )}

          {activePanel === 'PACKAGES' && (
            <section className="pt-2 fl-fade-in">
              <h2 className="text-h2 text-ink-900 mb-3">{t('coach.availability.packages')}</h2>
              {/* Owner decision 2026-09-19: the coach's gym is suspended, so
                  in-person is paused (the server refuses it); online is not. */}
              {coach.inPersonPaused && (
                <p className="text-xs text-amber-700 bg-amber-50 rounded-xl px-3 py-2 mb-3">
                  {t('client.coachDetail.inPersonPausedNote')}
                </p>
              )}
              <SectionBody section={packagesSection} rows={2}>
              {packages.length === 0 ? (
                <p className="text-sm text-ink-500">{t('client.coachDetail.noPackages')}</p>
              ) : (
                <div className="space-y-3">
                  {packages.map(p => {
                    const alreadyActive = hasActivePackageWithCoach
                    const paused = !!coach.inPersonPaused && p.deliveryMode !== 'ONLINE'
                    return (
                      <div key={p.id} className="flex justify-between items-center gap-3 p-4 rounded-card bg-surface shadow-card">
                        <div className="min-w-0">
                          <div className="flex items-center gap-2 flex-wrap">
                            <p className="text-h3 text-ink-900">{p.name}</p>
                            <span className={`text-[10px] font-semibold px-1.5 py-0.5 rounded-pill ${
                              hasOnlineComponent(p.deliveryMode, p.isOnline)
                                ? 'bg-surface-tint-2 text-brand' : 'bg-ink-100 text-ink-700'
                            }`}>
                              {t(deliveryLabelKey(p.deliveryMode, p.isOnline))}
                            </span>
                          </div>
                          <p className="text-caption text-ink-500 mt-1">
                            {p.packageType === 'SESSION_COUNT'
                              ? t('client.packagePay.sessionCount', { count: p.sessionCount ?? 0 })
                              : t('client.packagePay.daysAccess', { count: p.durationDays ?? 0 })}
                          </p>
                          <p className="text-num-m text-ink-900 tabular-nums mt-1"><bdi>{fmt.egp(p.price)}</bdi></p>
                        </div>
                        <Button className="h-11 px-4 text-sm" disabled={alreadyActive || paused}
                          onClick={() => setBuyingPackage(p)}>
                          {t(alreadyActive ? 'client.packages.active'
                            : paused ? 'client.coachDetail.unavailable' : 'client.coachDetail.buy')}
                        </Button>
                      </div>
                    )
                  })}
                </div>
              )}
              </SectionBody>
            </section>
          )}

          {activePanel === 'BOOK' && (
            <div className="pt-2 fl-fade-in">
              <h2 className="text-h2 text-ink-900 mb-3">{t('client.coachDetail.bookSession')}</h2>

              {coach.minNoticeHours != null && (
                <p className="text-xs text-ink-500 mb-3">
                  This coach requires at least {coach.minNoticeHours} hour{coach.minNoticeHours !== 1 ? 's' : ''} of
                  advance notice for bookings.
                </p>
              )}

              {coach.inPersonPaused && (
                <p className="text-xs text-amber-700 bg-amber-50 rounded-xl px-3 py-2 mb-3">
                  {t('client.coachDetail.inPersonPausedNote')}
                </p>
              )}

              {sameDayError && (
                <div className="bg-amber-50 text-amber-700 text-xs
                                rounded-xl px-4 py-3 mb-3">
                  {sameDayError}
                </div>
              )}

              <SectionBody section={slotsSection} rows={2}>
              {availableDates.length === 0 ? (
                <p className="text-sm text-ink-500">{t('client.coachDetail.noSlots')}</p>
              ) : (
                <>
                  {/* Date chips */}
                  <div className="flex gap-2 overflow-x-auto pb-2 mb-3 -mx-1 px-1">
                    {availableDates.map(d => {
                      const label = fmt.date(d, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })
                      const isSelected = d === selectedDate
                      return (
                        <button
                          key={d}
                          onClick={() => setSelectedDate(d)}
                          className={`flex-shrink-0 h-10 px-4 rounded-pill text-sm font-semibold
                                      border transition-colors ${
                            isSelected
                              ? 'bg-brand-fill text-on-fill border-border-brand'
                              : 'border-line text-ink-700 bg-surface'
                          }`}
                        >
                          {label}
                        </button>
                      )
                    })}
                  </div>

                  {/* Slots for selected date — booked ones offer a waitlist instead */}
                  <div className="divide-y divide-ink-100 border-y border-ink-100">
                    {slotsForDate.map(slot => (
                      <div key={slot.id} className="flex justify-between items-center gap-3 py-3">
                        <div>
                          <p className="text-num-m text-ink-900 tabular-nums">
                            {String(slot.startTime).slice(0, 5)} – {String(slot.endTime).slice(0, 5)}
                          </p>
                          {/* Visible before tapping: the slot's mode decides
                              which session types are on offer, so a client
                              shouldn't have to open it to find out. */}
                          <span className={`inline-block text-[11px] font-medium px-2 py-0.5 rounded-full mt-0.5 ${
                            slot.deliveryMode === 'ONLINE'
                              ? 'text-brand bg-surface-tint-1'
                              : 'text-ink-700 bg-ink-100'
                          }`}>
                            {t(slot.deliveryMode === 'ONLINE' ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
                          </span>
                          {slot.isBooked && <p className="text-xs text-ink-500">{t('client.coachDetail.booked')}</p>}
                        </div>
                        {inPersonClosed && slot.deliveryMode !== 'ONLINE' ? (
                          <Button variant="outline" className="h-11 px-4 text-sm" disabled>
                            {t('client.coachDetail.unavailable')}
                          </Button>
                        ) : slot.isBooked ? (
                          <Button variant="outline" className="h-11 px-4 text-sm"
                            disabled={waitlistedSlotIds.has(slot.id) || joiningSlotWaitlistId === slot.id}
                            onClick={() => handleJoinSlotWaitlist(slot)}>
                            {waitlistedSlotIds.has(slot.id)
                              ? t('client.coachDetail.onWaitlist')
                              : joiningSlotWaitlistId === slot.id ? t('client.coachDetail.joining') : t('client.coachDetail.joinWaitlist')}
                          </Button>
                        ) : (
                          <Button className="h-11 px-4 text-sm"
                            onClick={() => handleBookSlot(slot)}>
                            {t('client.coachDetail.book')}
                          </Button>
                        )}
                      </div>
                    ))}
                  </div>
                </>
              )}
              </SectionBody>
            </div>
          )}

        </div>
      </div>
      <OutstandingDebtModal open={feeBlocked} onDismiss={() => setFeeBlocked(false)} />
    </>
  )
}
