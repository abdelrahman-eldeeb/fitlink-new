import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { CreditCard, Coins, ClipboardList, ChevronDown, Check, Shuffle, User, BadgeCheck } from 'lucide-react'
import { useParams, useNavigate, useLocation } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { BookingSummary } from '../../components/BookingSummary'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { PromoCodeField } from '../../components/PromoCodeField'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { sessionTypesApi } from '../../api/sessionTypes'
import { packagesApi } from '../../api/packages'
import { membershipsApi } from '../../api/memberships'
import { coachesApi } from '../../api/coaches'
import { ApiError } from '../../api/client'
import { OutstandingDebtModal } from '../../components/OutstandingDebtModal'
import { isUnpaidFeeError } from '../../lib/blockingErrors'
import type { AvailabilitySlotResponse, ClientPackageResponse, ClientMembershipResponse } from '../../types'
import type { PricingResponse } from '../../api/sessionTypes'
import { coversSession, coversSessionDate } from '../../lib/packageDelivery'
import { useIdempotencyKey } from '../../hooks/useIdempotencyKey'
import { PayMethodButton } from '../../components/PayMethodButton'
import { TokenCheckoutSummary } from '../../components/TokenCheckoutSummary'
import { tokenShortfall, type TokenShortfall } from '../../lib/tokenErrors'

interface ConfirmState {
  slot: AvailabilitySlotResponse
  sessionType: string   // INDIVIDUAL | ONLINE | ASSESSMENT_IN_PERSON | ASSESSMENT_ONLINE
  sessionLabel: string  // human-readable label
  randomCoach?: boolean // booked via a gym's "Random" coach toggle
  requireCoachChoice?: boolean // gym flow — Random vs. this specific coach must be chosen here
  coachName?: string          // this slot's actual coach, shown as the "specific" choice's label
}

const SESSION_TYPE_LABELS: Record<string, string> = {
  INDIVIDUAL:           'sessionType.INDIVIDUAL',
  ONLINE:               'sessionType.ONLINE',
  ASSESSMENT_IN_PERSON: 'sessionType.ASSESSMENT_IN_PERSON',
  ASSESSMENT_ONLINE:    'sessionType.ASSESSMENT_ONLINE',
  IN_PERSON:            'sessionType.IN_PERSON',
}

function isOnlineSessionType(sessionType: string | undefined) {
  return sessionType?.includes('ONLINE') ?? false
}

/** Card or FitLink Tokens — or something already bought. Cash and My Credit
 *  are no longer ways to pay (phase_bu). */
type PayMethod = 'VISA' | 'TOKENS' | 'PACKAGE' | 'MEMBERSHIP'

export function ClientConfirmBooking() {
  const { t } = useTranslation()
  const idempotency = useIdempotencyKey()
  const fmt = useFormat()
  const { coachProfileId } = useParams()
  const navigate = useNavigate()
  const location = useLocation()
  const { profileId } = useAuth()

  const state = location.state as ConfirmState | null
  const slot         = state?.slot
  const sessionType  = state?.sessionType
  const sessionTypeKey = SESSION_TYPE_LABELS[sessionType ?? '']
  const sessionLabel = state?.sessionLabel ?? (sessionTypeKey ? t(sessionTypeKey) : sessionType ?? '')
  const sessionIsOnline = isOnlineSessionType(sessionType)

  const [price, setPrice]             = useState<number | null>(null)
  const [loadingPrice, setLoadingPrice] = useState(true)
  const [payMethod, setPayMethod]     = useState<PayMethod>('VISA')
  const [submitting, setSubmitting]   = useState(false)
  const [error, setError]             = useState<string | null>(null)
  // Blocked by something fixed on another screen — gets a modal, not a banner.
  const [feeBlocked, setFeeBlocked]   = useState(false)
  const [usablePackages, setUsablePackages] = useState<ClientPackageResponse[]>([])
  const [selectedPackageId, setSelectedPackageId] = useState<number | null>(null)
  const [endsBeforeSession, setEndsBeforeSession] = useState<ClientPackageResponse | null>(null)
  const [usableMemberships, setUsableMemberships] = useState<ClientMembershipResponse[]>([])
  const [selectedMembershipId, setSelectedMembershipId] = useState<number | null>(null)
  const [promo, setPromo] = useState<{ code: string; discountAmount: number; finalAmount: number } | null>(null)
  // Tokens: whether the balance covers the price (server quote), and the
  // server's own shortfall when a purchase was refused for it.
  const [tokensAffordable, setTokensAffordable] = useState(false)
  const [shortfall, setShortfall] = useState<TokenShortfall | null>(null)
  const [coachChoice, setCoachChoice] = useState<'RANDOM' | 'SPECIFIC' | null>(null)
  const [coachDropdownOpen, setCoachDropdownOpen] = useState(false)
  // The coach's gym is suspended: an in-person session is sold no other way,
  // but a package the client already holds still books it (owner, 2026-09-19).
  const [inPersonPaused, setInPersonPaused] = useState(false)

  useEffect(() => {
    if (!coachProfileId) return
    sessionTypesApi.getCoachPricing(Number(coachProfileId))
      .then(pricing => {
        const match = pricing.find(p =>
          sessionIsOnline
            ? p.sessionTypeName.toUpperCase().includes('ONLINE')
            : p.sessionTypeName.toUpperCase().includes('INDIVIDUAL')
              || p.sessionTypeName.toUpperCase().includes('PERSON')
        ) ?? pricing[0] ?? null
        setPrice(match ? Number(match.priceEgp) : null)
      })
      .catch(() => setPrice(null))
      .finally(() => setLoadingPrice(false))
  }, [coachProfileId, sessionIsOnline])

  useEffect(() => {
    if (!profileId || !coachProfileId) return
    packagesApi.listForClient(profileId).then(pkgs => {
      const now = new Date()
      const live = pkgs.filter(p =>
        p.paymentConfirmationStatus === 'CONFIRMED'
        && p.coachProfileId === Number(coachProfileId)
        // A both-formats package qualifies either way round — the client picks
        // the format per session rather than at purchase. Matching on isOnline
        // would silently hide it from every in-person booking.
        && coversSession(p.deliveryMode, sessionIsOnline, p.isOnline)
        && (p.expiresAt == null || new Date(p.expiresAt) > now)
        && (p.sessionsRemaining == null || p.sessionsRemaining > 0)
      )
      // No package credit on the expiry date or later (the server refuses it
      // too). A live package left out only for that reason gets a note, so the
      // option doesn't just vanish.
      const slotDate = slot?.slotDate ?? ''
      setUsablePackages(live.filter(p => coversSessionDate(p.expiresAt, slotDate)))
      setEndsBeforeSession(live.find(p => !coversSessionDate(p.expiresAt, slotDate)) ?? null)
    }).catch(() => {})
  }, [profileId, coachProfileId, sessionIsOnline, slot?.slotDate])

  // Memberships only cover in-person sessions with a coach at the same gym.
  useEffect(() => {
    if (!profileId || !coachProfileId || sessionIsOnline) { setUsableMemberships([]); return }
    Promise.all([
      coachesApi.getById(Number(coachProfileId)),
      membershipsApi.listForClient(profileId),
    ]).then(([coach, memberships]) => {
      setInPersonPaused(!!coach.inPersonPaused)
      if (coach.affiliatedGymId == null) { setUsableMemberships([]); return }
      const now = new Date()
      setUsableMemberships(memberships.filter(m =>
        m.paymentConfirmationStatus === 'CONFIRMED'
        && m.gymId === coach.affiliatedGymId && new Date(m.expiresAt) > now
      ))
    }).catch(() => setUsableMemberships([]))
  }, [profileId, coachProfileId, sessionIsOnline])

  // A package bought from a specific coach fixes who trains you — the backend
  // rejects a mismatch, so Random must not be offered. A package still awaiting
  // the gym's random assignment has no fixed coach yet, so it stays free.
  const selectedPackage = usablePackages.find(p => p.id === selectedPackageId) ?? null
  const coachLockedByPackage = payMethod === 'PACKAGE'
    && selectedPackage != null && !selectedPackage.coachAssignmentPending

  // A membership books the slot's own coach — either the tier is bound to one
  // coach, or the client picked that coach's slot. Either way there's nothing
  // to choose, so the question is dropped rather than shown and ignored.
  const coachFixed = coachLockedByPackage || payMethod === 'MEMBERSHIP'

  useEffect(() => {
    if (coachFixed) {
      setCoachChoice('SPECIFIC')
      setCoachDropdownOpen(false)
    }
  }, [coachFixed])

  // Paused in person: the held package is the only way to pay, so it is chosen.
  const pausedToPackage = inPersonPaused && !sessionIsOnline && !state?.requireCoachChoice
  useEffect(() => {
    if (!pausedToPackage || usablePackages.length === 0) return
    setPayMethod('PACKAGE')
    setPromo(null)
    setSelectedPackageId(id => id ?? usablePackages[0].id)
  }, [pausedToPackage, usablePackages])

  if (!slot || !profileId || !coachProfileId || !sessionType) {
    return <ErrorBanner message={t('client.confirmBooking.missingDetails')} />
  }

  const tokensBlocked = payMethod === 'TOKENS' && !tokensAffordable
  // Booking through a gym vs. straight from a coach's profile. Packages belong
  // to a coach, memberships to a gym, so each flow offers only its own:
  // gym bookings pay by membership, coach bookings pay by package.
  const isGymFlow = Boolean(state?.requireCoachChoice)
  const packageAvailable = !isGymFlow && usablePackages.length > 0
  const membershipAvailable = isGymFlow && usableMemberships.length > 0

  const coachChoiceMissing = Boolean(state?.requireCoachChoice) && coachChoice === null
  const randomCoach = state?.requireCoachChoice ? coachChoice === 'RANDOM' : (state?.randomCoach ?? null)

  async function handleConfirm() {
    if (coachChoiceMissing) { setError(t('client.confirmBooking.chooseCoachFirst')); return }
    setSubmitting(true); setError(null)
    try {
      if (payMethod === 'PACKAGE') {
        if (!selectedPackageId) { setError(t('client.confirmBooking.selectPackage')); return }
        const booking = await bookingsApi.createBooking({
          clientProfileId: profileId!,
          availabilitySlotId: slot!.id,
          sessionType: sessionType!,
          price: price ?? 0,
          clientPackageId: selectedPackageId,
          randomCoach,
        }, idempotency.next())
        navigate(`/client/booking-confirmed/${booking.id}`, { replace: true })
      } else if (payMethod === 'MEMBERSHIP') {
        if (!selectedMembershipId) { setError(t('client.confirmBooking.selectMembership')); return }
        const booking = await bookingsApi.createBooking({
          clientProfileId: profileId!,
          availabilitySlotId: slot!.id,
          sessionType: sessionType!,
          price: 0,
          clientMembershipId: selectedMembershipId,
          randomCoach,
        }, idempotency.next())
        navigate(`/client/booking-confirmed/${booking.id}`, { replace: true })
      } else if (payMethod === 'TOKENS') {
        // Tokens are already in the wallet, so there is no card step: the
        // server prices it, takes the Tokens and books in one go — or refuses
        // with its own shortfall, taking nothing.
        const booking = await bookingsApi.createBooking({
          clientProfileId: profileId!,
          availabilitySlotId: slot!.id,
          sessionType: sessionType!,
          price: price ?? 0,
          promoCode: promo?.code ?? null,
          randomCoach,
          paymentMethod: 'TOKENS',
        }, idempotency.next())
        navigate(`/client/booking-confirmed/${booking.id}`, { replace: true })
      } else {
        // Visa: go to payment page FIRST — booking is created only after payment succeeds
        navigate(`/client/pay/pending`, {
          replace: true,
          state: {
            pendingBooking: {
              clientProfileId: profileId,
              availabilitySlotId: slot!.id,
              sessionType,
              price: price ?? 0,
              promoCode: promo?.code ?? null,
              randomCoach,
              paymentMethod: 'VISA',
            },
            displayPrice: promo?.finalAmount ?? price ?? 0,
            sessionLabel,
          },
        })
      }
    } catch (err) {
      // The attempt is over; the next one is a new attempt. Without this a
      // retry that changes anything — card to Tokens, a promo code added —
      // would reuse a key whose body no longer matches.
      idempotency.reset()
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      const short = tokenShortfall(err)
      if (short) { setShortfall(short); return }
      setError(err instanceof ApiError ? err.message : t('client.confirmBooking.bookFailed'))
    } finally { setSubmitting(false) }
  }

  return (
    <div className="flex flex-col min-h-full">
      <TopHeader title={t('client.waitlist.confirmBooking')} />
      <div className="px-5 flex-1 space-y-4 pb-4">
        {error && <ErrorBanner message={error} />}

        <BookingSummary title={t('booking.summary.title')} rows={[
          { label: t('booking.summary.who'), value: state.requireCoachChoice ? null : state.coachName },
          { label: t('client.confirmBooking.sessionType'), value: sessionLabel },
          { label: t('client.classPay.date'), value: fmt.date(slot.slotDate, { weekday: 'short', month: 'short', day: 'numeric' }) },
          { label: t('client.classPay.time'), value: <bdi className="tabular-nums">{`${String(slot.startTime).slice(0,5)} – ${String(slot.endTime).slice(0,5)}`}</bdi> },
        ]} />

        {state.requireCoachChoice && payMethod !== 'MEMBERSHIP' && (
          <Card>
            <p className="text-overline uppercase rtl:tracking-normal text-ink-500 mb-3">{t('client.confirmBooking.whoTrains')}</p>
            {coachLockedByPackage ? (
              <>
                <div className="w-full flex items-center gap-2 px-3.5 py-3 rounded-card border-2
                                border-border-brand bg-surface-tint-1 text-sm font-semibold text-brand">
                  <User className="w-4 h-4" />
                  {selectedPackage?.coachName ?? state.coachName}
                </div>
                <p className="text-xs text-ink-500 mt-1.5">
                  {t('client.confirmBooking.fixedByPackage')}
                </p>
              </>
            ) : (
            <div className="relative">
              <button onClick={() => setCoachDropdownOpen(o => !o)}
                className={`w-full flex items-center justify-between gap-2 px-3.5 py-3 rounded-card border-2
                            text-sm font-semibold transition-colors ${
                  coachChoice ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-line text-ink-500'
                }`}>
                <span className="inline-flex items-center gap-2">
                  {coachChoice === 'RANDOM' && <Shuffle className="w-4 h-4" />}
                  {coachChoice === 'SPECIFIC' && <User className="w-4 h-4" />}
                  {coachChoice === 'RANDOM' ? t('client.confirmBooking.letGymAssign')
                    : coachChoice === 'SPECIFIC' ? t('client.confirmBooking.bookWith', { name: state.coachName })
                    : t('client.confirmBooking.chooseCoach')}
                </span>
                <ChevronDown className={`w-4 h-4 flex-shrink-0 transition-transform ${coachDropdownOpen ? 'rotate-180' : ''}`} />
              </button>

              {coachDropdownOpen && (
                <div className="absolute inset-x-0 mt-1.5 bg-surface rounded-card border border-line
                                shadow-card-md z-10 overflow-hidden">
                  {([
                    { value: 'RANDOM' as const, label: t('client.confirmBooking.letGymAssign'), icon: <Shuffle className="w-4 h-4" /> },
                    { value: 'SPECIFIC' as const, label: t('client.confirmBooking.bookWith', { name: state.coachName }), icon: <User className="w-4 h-4" /> },
                  ]).map(opt => (
                    <button key={opt.value}
                      onClick={() => { setCoachChoice(opt.value); setCoachDropdownOpen(false) }}
                      className="w-full flex items-center justify-between gap-2 px-3.5 py-3 text-sm text-start
                                 text-ink-900 hover:bg-surface-tint-1 transition-colors border-b border-ink-100 last:border-0">
                      <span className="inline-flex items-center gap-2">{opt.icon} {opt.label}</span>
                      {coachChoice === opt.value && <Check className="w-4 h-4 text-brand" />}
                    </button>
                  ))}
                </div>
              )}
            </div>
            )}
          </Card>
        )}

        <Card>
          <p className="text-overline uppercase rtl:tracking-normal text-ink-500 mb-1.5">{t('client.confirmBooking.sessionPrice')}</p>
          {/* Prepaid at purchase time, so this booking itself costs nothing —
              matches the zero the backend stores on the booking. */}
          {payMethod === 'PACKAGE' || payMethod === 'MEMBERSHIP' ? (
            <div>
              <p className="text-num-l text-ink-900 tabular-nums">{fmt.egp(0)}</p>
              <p className="text-xs text-ink-500 mt-0.5">
                {t(payMethod === 'PACKAGE' ? 'client.confirmBooking.coveredByPackage' : 'client.confirmBooking.coveredByMembership')}
                {price !== null && price > 0 && ` · ${t('client.confirmBooking.normally', { amount: fmt.egp(price) })}`}
              </p>
            </div>
          ) : loadingPrice ? (
            <p className="text-sm text-ink-500">Looking up price…</p>
          ) : price !== null ? (
            promo ? (
              <div>
                <p className="text-sm text-ink-500 line-through tabular-nums">{fmt.egp(price)}</p>
                <p className="text-num-l text-ink-900 tabular-nums">{fmt.egp(promo.finalAmount)}</p>
              </div>
            ) : (
              <p className="text-num-l text-ink-900 tabular-nums">{fmt.egp(price)}</p>
            )
          ) : (
            <p className="text-sm text-amber-700">{t('client.confirmBooking.priceNotSet')}</p>
          )}
        </Card>

        {payMethod !== 'PACKAGE' && payMethod !== 'MEMBERSHIP' && price !== null && price > 0 && (
          <PromoCodeField
            coachProfileId={Number(coachProfileId)}
            amount={price}
            onApplied={(codeVal, discountAmount, finalAmount) => { setPromo({ code: codeVal, discountAmount, finalAmount }); setShortfall(null) }}
            onCleared={() => { setPromo(null); setShortfall(null) }}
          />
        )}

        <Card>
          <p className="text-overline uppercase rtl:tracking-normal text-ink-500 mb-3">{t('payment.method')}</p>
          <div className="flex flex-wrap gap-3">
            {!pausedToPackage && (
              <>
                <PayMethodButton selected={payMethod === 'VISA'}
                  onClick={() => { setPayMethod('VISA'); setShortfall(null) }}
                  icon={<CreditCard className="w-5 h-5 text-brand" />}
                  label={t('payment.visa')} hint={t('payment.payOnlineNow')} />
                <PayMethodButton selected={payMethod === 'TOKENS'}
                  onClick={() => { setPayMethod('TOKENS'); setShortfall(null) }}
                  icon={<Coins className="w-5 h-5 text-brand" />}
                  label={t('tokens.method')} hint={t('tokens.methodHint')} />
              </>
            )}
            {packageAvailable && (
              <button onClick={() => {
                setPayMethod('PACKAGE')
                setPromo(null)
                if (!selectedPackageId) setSelectedPackageId(usablePackages[0].id)
              }}
                className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                            transition-colors ${
                  payMethod === 'PACKAGE' ? 'border-border-brand bg-surface-tint-1' : 'border-line'
                }`}>
                <ClipboardList className="w-5 h-5 text-brand" />
                <span className={`text-sm font-semibold ${payMethod === 'PACKAGE' ? 'text-brand' : 'text-ink-900'}`}>
                  {t('client.confirmBooking.package')}
                </span>
                <span className="text-xs text-ink-500">{t('client.confirmBooking.useCredit')}</span>
              </button>
            )}
            {membershipAvailable && (
              <button onClick={() => {
                setPayMethod('MEMBERSHIP')
                setPromo(null)
                if (!selectedMembershipId) setSelectedMembershipId(usableMemberships[0].id)
              }}
                className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                            transition-colors ${
                  payMethod === 'MEMBERSHIP' ? 'border-border-brand bg-surface-tint-1' : 'border-line'
                }`}>
                <BadgeCheck className="w-5 h-5 text-brand" />
                <span className={`text-sm font-semibold ${payMethod === 'MEMBERSHIP' ? 'text-brand' : 'text-ink-900'}`}>
                  {t('gym.home.memberships')}
                </span>
                <span className="text-xs text-ink-500">{t('client.confirmBooking.freeOnceDaily')}</span>
              </button>
            )}
          </div>

          {!isGymFlow && !packageAvailable && endsBeforeSession?.expiresAt && (
            <p className="mt-3 text-xs text-ink-500">
              {t('client.confirmBooking.packageEndsBefore', {
                date: fmt.date(endsBeforeSession.expiresAt, { day: 'numeric', month: 'short', year: 'numeric' }),
              })}
            </p>
          )}

          {payMethod === 'TOKENS' && price !== null && (
            <TokenCheckoutSummary amountEgp={promo?.finalAmount ?? price} shortfall={shortfall}
              onAffordableChange={setTokensAffordable} />
          )}

          {payMethod === 'PACKAGE' && packageAvailable && (
            <div className="mt-3 pt-3 border-t border-ink-100 space-y-2">
              {usablePackages.map(p => (
                <button key={p.id} onClick={() => setSelectedPackageId(p.id)}
                  className={`w-full flex justify-between items-center p-2.5 rounded-xl border text-start ${
                    selectedPackageId === p.id ? 'border-border-brand bg-surface-tint-1' : 'border-line'
                  }`}>
                  <span className="text-sm font-medium text-ink-900">{p.packageName}</span>
                  <span className="text-xs text-ink-500">
                    {p.packageType === 'SESSION_COUNT' ? t('client.confirmBooking.nLeft', { count: p.sessionsRemaining ?? 0 }) : t('client.confirmBooking.unlimited')}
                  </span>
                </button>
              ))}
            </div>
          )}

          {payMethod === 'MEMBERSHIP' && membershipAvailable && (
            <div className="mt-3 pt-3 border-t border-ink-100 space-y-2">
              {usableMemberships.map(m => (
                <button key={m.id} onClick={() => setSelectedMembershipId(m.id)}
                  className={`w-full flex justify-between items-center p-2.5 rounded-xl border text-start ${
                    selectedMembershipId === m.id ? 'border-border-brand bg-surface-tint-1' : 'border-line'
                  }`}>
                  <span className="text-sm font-medium text-ink-900">{m.tierName}</span>
                  <span className="text-xs text-ink-500">
                    {t('coach.clients.expires', { date: fmt.date(m.expiresAt, { month: 'short', day: 'numeric' }) })}
                  </span>
                </button>
              ))}
              <p className="text-xs text-ink-500">
                {t('client.confirmBooking.membershipDailyLimit')}
              </p>
            </div>
          )}
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth loading={submitting} disabled={loadingPrice || tokensBlocked || coachChoiceMissing} onClick={handleConfirm}>
          {submitting ? t('client.confirmBooking.booking')
            : payMethod === 'PACKAGE' ? t('client.confirmBooking.bookWithPackage')
            : payMethod === 'MEMBERSHIP' ? t('client.classPay.bookWithMembership')
            : payMethod === 'TOKENS' ? t('tokens.checkout.confirm')
            : t('client.classPay.proceed')}
        </Button>
      </div>

      <OutstandingDebtModal open={feeBlocked} onDismiss={() => setFeeBlocked(false)} />
    </div>
  )
}

function Row({ label, value }: { label: string; value: string }) {
  return (
    <div className="flex items-baseline justify-between gap-4 py-2.5 border-b border-ink-100 last:border-0">
      <span className="text-caption text-ink-500 shrink-0">{label}</span>
      <span className="text-sm font-semibold text-ink-900 text-end">{value}</span>
    </div>
  )
}
