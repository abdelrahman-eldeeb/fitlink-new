import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { CreditCard, Coins, Wallet } from 'lucide-react'
import { useParams, useNavigate, useLocation } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { PromoCodeField } from '../../components/PromoCodeField'
import { SkeletonList } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import { gymsApi } from '../../api/gyms'
import { membershipsApi } from '../../api/memberships'
import { waitlistApi } from '../../api/waitlist'
import { ApiError } from '../../api/client'
import { OutstandingDebtModal } from '../../components/OutstandingDebtModal'
import { isUnpaidFeeError } from '../../lib/blockingErrors'
import type { ClassScheduleResponse, ClientMembershipResponse, GymResponse } from '../../types'
import { useIdempotencyKey } from '../../hooks/useIdempotencyKey'
import { PayMethodButton } from '../../components/PayMethodButton'
import { TokenCheckoutSummary } from '../../components/TokenCheckoutSummary'
import { tokenShortfall, type TokenShortfall } from '../../lib/tokenErrors'

type PayMethod = 'VISA' | 'TOKENS' | 'MEMBERSHIP'

/**
 * Confirm and pay for a class place — the same shape as a session's Confirm
 * Booking screen, for the same reason: the client is answering one question
 * ("how am I paying for this?") and it shouldn't look like two different apps
 * depending on whether they picked a coach or a class.
 *
 * Card goes through the shared payment screen, so a place is only taken once
 * the money is in. Tokens and membership need no payment step and register
 * here — Tokens are already in the wallet, and the server takes them with the
 * place or refuses both.
 */
export function ClientClassPay() {
  const { t } = useTranslation()
  const idempotency = useIdempotencyKey()
  const fmt = useFormat()
  const { classScheduleId } = useParams()
  const navigate  = useNavigate()
  const location  = useLocation()
  const { profileId } = useAuth()

  // gymId isn't returned on ClassScheduleResponse — it's passed via nav state
  // from GymDetail (the only entry point into this page).
  const gymId = (location.state as { gymId?: number } | null)?.gymId ?? null

  const [classSchedule, setClassSchedule] = useState<ClassScheduleResponse | null>(null)
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [payMethod, setPayMethod] = useState<PayMethod>('VISA')
  const [submitting, setSubmitting] = useState(false)
  const [error,  setError]    = useState<string | null>(null)
  const [feeBlocked, setFeeBlocked] = useState(false)
  const [promo, setPromo]     = useState<{ code: string; discountAmount: number; finalAmount: number } | null>(null)
  const [tokensAffordable, setTokensAffordable] = useState(false)
  const [shortfall, setShortfall] = useState<TokenShortfall | null>(null)
  /* A live membership at this gym whose tier covers classes. */
  const [membership, setMembership] = useState<ClientMembershipResponse | null>(null)
  /* Joining the waitlist of a class waiting for a new coach. */
  const [waitlist, setWaitlist] = useState<'idle' | 'joining' | 'joined'>('idle')

  useEffect(() => {
    if (!classScheduleId) return
    schedulesApi.getById(Number(classScheduleId))
      .then(setClassSchedule)
      // A class at a suspended or unapproved gym is not found (Discoverability
      // on the server) — worded as the gym no longer being on FitLink.
      // A class that finished while waiting for a new coach is plain not found
      // to anyone who held no place in it (owner, 2026-09-19).
      .catch((err: unknown) => setError(err instanceof ApiError && err.status === 404
        && !err.message.startsWith('Class schedule not found')
        ? t('client.unavailable.gym') : t('client.classPay.notFound')))
    if (gymId) {
      gymsApi.getById(gymId).then(setGym).catch(() => {})
    }
  }, [classScheduleId, gymId])

  useEffect(() => {
    if (!profileId || !gymId) return
    membershipsApi.listForClient(profileId).then(list => {
      const now = Date.now()
      const covering = list.find(m =>
        m.gymId === gymId
        && m.includesClasses
        && m.paymentConfirmationStatus === 'CONFIRMED'
        && new Date(m.expiresAt).getTime() > now) ?? null
      setMembership(covering)
      // Free beats paying for it — preselected, but still a choice they can
      // change if they would rather keep the membership for something else.
      if (covering) setPayMethod('MEMBERSHIP')
    }).catch(() => {})
  }, [profileId, gymId])

  async function handleConfirm() {
    if (!profileId || !classScheduleId) return
    setSubmitting(true); setError(null)
    try {
      if (payMethod === 'VISA') {
        // Card: pay first, register after — same order a session follows, so a
        // place is never held against money that hasn't arrived.
        navigate('/client/pay/class', {
          state: {
            pendingClass: {
              classScheduleId: Number(classScheduleId),
              clientProfileId: profileId,
              promoCode: promo?.code ?? null,
            },
            displayPrice: finalPrice,
            sessionLabel: classSchedule?.className ?? t('penalty.classFallback'),
          },
        })
        return
      }

      await schedulesApi.register(Number(classScheduleId), {
        clientProfileId: profileId,
        // Tokens take a code too — the discount is on the price, so fewer
        // Tokens are taken. A membership doesn't: it was paid for when bought.
        promoCode: payMethod === 'TOKENS' ? (promo?.code ?? null) : null,
        paymentMethod: payMethod === 'TOKENS' ? 'TOKENS' : null,
        clientMembershipId: payMethod === 'MEMBERSHIP' ? membership?.id ?? null : null,
      }, idempotency.next())
      navigate('/client/bookings', { replace: true })
    } catch (err) {
      // The attempt is over; the next one is a new attempt. Without this a
      // retry that changes anything — card to Tokens, a promo code added —
      // would reuse a key whose body no longer matches.
      idempotency.reset()
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      const short = tokenShortfall(err)
      if (short) { setShortfall(short); return }
      setError(err instanceof ApiError ? err.message : t('client.classPay.registerFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleJoinWaitlist() {
    if (!profileId || !classScheduleId) return
    setWaitlist('joining'); setError(null)
    try {
      await waitlistApi.joinClassWaitlist(Number(classScheduleId), profileId)
      setWaitlist('joined')
    } catch (err) {
      setWaitlist('idle')
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : t('client.coachDetail.waitlistFailed'))
    }
  }

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!classSchedule) return (
    <div>
      <TopHeader title={t('client.classPay.title')} />
      {error
        ? <div className="px-5 pt-1"><ErrorBanner message={error} /></div>
        : <div className="px-5 pt-1"><SkeletonList rows={2} /></div>}
    </div>
  )

  // Already attended: shown as such, with nothing to pay (owner, 2026-09-19).
  if (classSchedule.attendedByMe) return (
    <div>
      <TopHeader title={t('client.classPay.title')} />
      <div className="px-5 pt-1 space-y-4">
        <Card>
          <Row label={t('penalty.classFallback')} value={classSchedule.className} />
          <Row label={t('client.classPay.date')} value={fmt.date(classSchedule.classDate, {
            weekday: 'short', month: 'short', day: 'numeric',
          })} />
        </Card>
        <p className="text-sm font-medium text-success">{t('client.classAttended.note')}</p>
      </div>
    </div>
  )

  // Its coach was suspended and the gym has not assigned another yet: no
  // registrations, but its waitlist is open (owner, 2026-09-19). Whoever is on
  // it is offered a place once it has a coach again.
  if (classSchedule.needsNewCoach) return (
    <div>
      <TopHeader title={t('client.classPay.title')} />
      <div className="px-5 pt-1 space-y-4">
        {error && <ErrorBanner message={error} />}
        <Card>
          <Row label={t('penalty.classFallback')} value={classSchedule.className} />
          <Row label={t('client.classPay.date')} value={fmt.date(classSchedule.classDate, {
            weekday: 'short', month: 'short', day: 'numeric',
          })} />
          <Row label={t('client.classPay.time')} value={`${String(classSchedule.startTime).slice(0, 5)} – ${String(classSchedule.endTime).slice(0, 5)}`} />
          {gym && <Row label={t('client.classPay.gym')} value={gym.businessName} />}
        </Card>
        <Card>
          <p className="font-semibold text-ink-900">{t('client.classPay.coachBeingReplaced')}</p>
          <p className="text-sm text-ink-700 mt-1">{t('client.classPay.coachBeingReplacedHint')}</p>
        </Card>
        <Button fullWidth variant="outline" loading={waitlist === 'joining'}
          disabled={waitlist !== 'idle'} onClick={handleJoinWaitlist}>
          {waitlist === 'joined' ? t('client.coachDetail.onWaitlist')
            : waitlist === 'joining' ? t('client.coachDetail.joining')
            : t('client.coachDetail.joinWaitlist')}
        </Button>
      </div>
      <OutstandingDebtModal open={feeBlocked} onDismiss={() => setFeeBlocked(false)} />
    </div>
  )

  const price = parseFloat(String(classSchedule.priceEgp ?? 0))
  const covered = payMethod === 'MEMBERSHIP'
  const finalPrice = covered ? 0 : (promo?.finalAmount ?? price)

  return (
    <div className="flex flex-col min-h-full">
      <TopHeader title={t('client.classPay.title')} />
      <div className="px-5 flex-1 space-y-4 pb-4">

        {error && (
          <div className="bg-red-50 text-red-700 text-sm rounded-xl px-4 py-3">
            {error}
          </div>
        )}

        <Card>
          <Row label={t('client.classPay.date')} value={fmt.date(classSchedule.classDate, {
            weekday: 'short', month: 'short', day: 'numeric',
          })} />
          <Row label={t('client.classPay.time')} value={`${String(classSchedule.startTime).slice(0, 5)} – ${String(classSchedule.endTime).slice(0, 5)}`} />
          <Row label={t('penalty.classFallback')} value={classSchedule.className} />
          {gym && <Row label={t('client.classPay.gym')} value={gym.businessName} />}
        </Card>

        <Card>
          <p className="text-xs font-medium text-ink-700">{t('client.classPay.price')}</p>
          <p className="text-num-l text-ink-900 tabular-nums mt-1">
            {covered ? t('client.classPay.free') : fmt.egp(finalPrice)}
          </p>
          {covered && (
            <p className="text-xs text-ink-500 mt-1">
              Covered by "{membership?.tierName}"
            </p>
          )}
        </Card>

        {/* A discount needs something to come off, which rules out a membership. */}
        {gymId && price > 0 && payMethod !== 'MEMBERSHIP' && (
          <PromoCodeField
            gymId={gymId}
            amount={price}
            onApplied={(codeVal, discountAmount, finalAmount) => { setPromo({ code: codeVal, discountAmount, finalAmount }); setShortfall(null) }}
            onCleared={() => { setPromo(null); setShortfall(null) }}
          />
        )}

        <Card>
          <p className="text-overline uppercase rtl:tracking-normal text-ink-500 mb-3">{t('payment.method')}</p>
          <div className="flex flex-wrap gap-3">
            <PayMethodButton selected={payMethod === 'VISA'}
              onClick={() => { setPayMethod('VISA'); setShortfall(null) }}
              icon={<CreditCard className="w-5 h-5 text-brand" />}
              label={t('payment.visa')} hint={t('payment.payOnlineNow')} />
            <PayMethodButton selected={payMethod === 'TOKENS'}
              onClick={() => { setPayMethod('TOKENS'); setShortfall(null) }}
              icon={<Coins className="w-5 h-5 text-brand" />}
              label={t('tokens.method')} hint={t('tokens.methodHint')} />
            {/* Only offered when a tier that actually covers classes is live —
                see the membership lookup above. */}
            {membership && (
              <button onClick={() => { setPayMethod('MEMBERSHIP'); setPromo(null) }}
                className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                            transition-colors ${
                  payMethod === 'MEMBERSHIP' ? 'border-border-brand bg-surface-tint-1' : 'border-line'
                }`}>
                <Wallet className="w-5 h-5 text-brand" />
                <span className={`text-sm font-semibold ${
                  payMethod === 'MEMBERSHIP' ? 'text-brand' : 'text-ink-900'
                }`}>
                  {t('gym.home.memberships')}
                </span>
                <span className="text-xs text-ink-500">{t('client.classPay.includedFree')}</span>
              </button>
            )}
          </div>
          {payMethod === 'TOKENS' && price > 0 && (
            <TokenCheckoutSummary amountEgp={finalPrice} shortfall={shortfall}
              onAffordableChange={setTokensAffordable} />
          )}
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth loading={submitting}
          disabled={payMethod === 'TOKENS' && price > 0 && !tokensAffordable} onClick={handleConfirm}>
          {submitting ? t('client.classPay.registering')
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
