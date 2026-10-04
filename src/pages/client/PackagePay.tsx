import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { CreditCard, Coins } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { PromoCodeField } from '../../components/PromoCodeField'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { ApiError } from '../../api/client'
import { unavailableMessage } from '../../lib/unavailable'
import type { CoachPackageResponse } from '../../types'
import { deliveryLabelKey } from '../../lib/packageDelivery'
import { useIdempotencyKey } from '../../hooks/useIdempotencyKey'
import { OutstandingDebtModal } from '../../components/OutstandingDebtModal'
import { isUnpaidFeeError } from '../../lib/blockingErrors'
import { PayMethodButton } from '../../components/PayMethodButton'
import { TokenCheckoutSummary } from '../../components/TokenCheckoutSummary'
import { tokenShortfall, type TokenShortfall } from '../../lib/tokenErrors'
import type { PayMethod } from '../../types'

export function ClientPackagePay() {
  const { t } = useTranslation()
  const idempotency = useIdempotencyKey()
  const fmt = useFormat()
  const { coachProfileId, coachPackageId } = useParams()
  const navigate = useNavigate()
  const { profileId } = useAuth()

  const [pkg, setPkg]         = useState<CoachPackageResponse | null>(null)
  const [feeBlocked, setFeeBlocked] = useState(false)
  const [notFound, setNotFound] = useState(false)
  // The coach is suspended or no longer approved (a 404 from the server).
  const [unavailable, setUnavailable] = useState<string | null>(null)
  const [paying, setPaying]   = useState(false)
  const [error, setError]     = useState<string | null>(null)
  const [promo, setPromo]     = useState<{ code: string; discountAmount: number; finalAmount: number } | null>(null)
  const [payMethod, setPayMethod] = useState<PayMethod>('VISA')
  const [tokensAffordable, setTokensAffordable] = useState(false)
  const [shortfall, setShortfall] = useState<TokenShortfall | null>(null)

  useEffect(() => {
    if (!coachProfileId || !coachPackageId) return
    packagesApi.listForCoach(Number(coachProfileId))
      .then(list => {
        const match = list.find(p => p.id === Number(coachPackageId))
        if (match) setPkg(match); else setNotFound(true)
      })
      .catch((err: unknown) => {
        const reason = unavailableMessage(err, 'coach', t)
        if (reason) setUnavailable(reason); else setNotFound(true)
      })
  }, [coachProfileId, coachPackageId])

  async function handlePay() {
    if (!pkg || !profileId) return
    setPaying(true); setError(null)
    try {
      await packagesApi.purchase({
        clientProfileId: profileId,
        coachPackageId: pkg.id,
        promoCode: promo?.code ?? null,
        paymentMethod: payMethod,
      }, idempotency.next())
      navigate('/client/packages', { replace: true })
    } catch (err) {
      // The attempt is over; the next one is a new attempt. Without this a
      // retry that changes anything — card to Tokens, a promo code added —
      // would reuse a key whose body no longer matches.
      idempotency.reset()
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      const short = tokenShortfall(err)
      if (short) { setShortfall(short); return }
      setError(err instanceof ApiError ? err.message : t('payment.failed'))
    } finally {
      setPaying(false)
    }
  }

  if (unavailable) return <ErrorBanner message={unavailable} />
  if (notFound) return <ErrorBanner message={t('client.packagePay.notFound')} />
  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!pkg) return (
    <div>
      <TopHeader title={t('client.packagePay.title')} />
      <div className="px-5 pt-1"><SkeletonList rows={2} /></div>
    </div>
  )

  const price = Number(pkg.price)
  const finalPrice = promo?.finalAmount ?? price

  return (
    <div className="flex flex-col min-h-full">
      <TopHeader title={t('client.packagePay.title')} />
      <div className="px-5 flex-1 space-y-4 pb-4">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="text-h3 text-ink-900">{pkg.name}</p>
          <p className="text-sm text-ink-500">
            {pkg.packageType === 'SESSION_COUNT'
              ? t('client.packagePay.sessionCount', { count: pkg.sessionCount ?? 0 })
              : t('client.packagePay.daysAccess', { count: pkg.durationDays ?? 0 })}
            {' · '}{t(deliveryLabelKey(pkg.deliveryMode, pkg.isOnline))}
          </p>
          <div className="flex justify-between items-center mt-3 pt-3 border-t border-ink-100">
            <span className="text-sm text-ink-500">{t('payment.totalDue')}</span>
            <span className="text-num-l text-ink-900 tabular-nums">{fmt.egp(finalPrice)}</span>
          </div>
        </Card>

        <PromoCodeField
          coachProfileId={Number(coachProfileId)}
          amount={price}
          onApplied={(codeVal, discountAmount, finalAmount) => { setPromo({ code: codeVal, discountAmount, finalAmount }); setShortfall(null) }}
          onCleared={() => { setPromo(null); setShortfall(null) }}
        />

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
          </div>
          {payMethod === 'VISA' ? (
            <p className="text-xs text-ink-500 mt-3">{t('payment.viaPaymobDot')}</p>
          ) : (
            <TokenCheckoutSummary amountEgp={finalPrice} shortfall={shortfall}
              onAffordableChange={setTokensAffordable} />
          )}
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth loading={paying} disabled={payMethod === 'TOKENS' && !tokensAffordable} onClick={handlePay}>
          {paying ? t('payment.processing')
            : payMethod === 'TOKENS' ? t('tokens.checkout.confirm')
            : t('payment.pay', { amount: fmt.egp(finalPrice) })}
        </Button>
      </div>
      <OutstandingDebtModal open={feeBlocked} onDismiss={() => setFeeBlocked(false)} />
    </div>
  )
}
