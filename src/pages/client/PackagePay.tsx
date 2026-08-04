import { useEffect, useState } from 'react'
import { CreditCard, Banknote } from 'lucide-react'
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
import type { CoachPackageResponse } from '../../types'

export function ClientPackagePay() {
  const { coachProfileId, coachPackageId } = useParams()
  const navigate = useNavigate()
  const { profileId } = useAuth()

  const [pkg, setPkg]         = useState<CoachPackageResponse | null>(null)
  const [notFound, setNotFound] = useState(false)
  const [paying, setPaying]   = useState(false)
  const [error, setError]     = useState<string | null>(null)
  const [promo, setPromo]     = useState<{ code: string; discountAmount: number; finalAmount: number } | null>(null)
  const [payMethod, setPayMethod] = useState<'VISA' | 'CASH'>('VISA')

  useEffect(() => {
    if (!coachProfileId || !coachPackageId) return
    packagesApi.listForCoach(Number(coachProfileId))
      .then(list => {
        const match = list.find(p => p.id === Number(coachPackageId))
        if (match) setPkg(match); else setNotFound(true)
      })
      .catch(() => setNotFound(true))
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
      })
      navigate('/client/packages', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Payment failed — try again.')
    } finally {
      setPaying(false)
    }
  }

  if (notFound) return <ErrorBanner message="Package not found." />
  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!pkg) return (
    <div>
      <TopHeader title="Package Payment" />
      <div className="px-5 pt-1"><SkeletonList rows={2} /></div>
    </div>
  )

  const price = Number(pkg.price)
  const finalPrice = promo?.finalAmount ?? price

  return (
    <div className="flex flex-col min-h-full">
      <TopHeader title="Package Payment" />
      <div className="px-5 flex-1 space-y-4 pb-4">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900">{pkg.name}</p>
          <p className="text-sm text-ink-500">
            {pkg.packageType === 'SESSION_COUNT'
              ? `${pkg.sessionCount} sessions`
              : `${pkg.durationDays} days access`}
            {' · '}{pkg.isOnline ? 'Online' : 'In-person'}
          </p>
          <div className="flex justify-between items-center mt-3 pt-3 border-t border-ink-100">
            <span className="text-sm text-ink-500">Total due</span>
            <span className="text-2xl font-bold text-teal-700">EGP {finalPrice.toFixed(2)}</span>
          </div>
        </Card>

        <PromoCodeField
          coachProfileId={Number(coachProfileId)}
          amount={price}
          onApplied={(codeVal, discountAmount, finalAmount) => setPromo({ code: codeVal, discountAmount, finalAmount })}
          onCleared={() => setPromo(null)}
        />

        <Card>
          <p className="text-xs font-medium text-ink-600 mb-3">Payment method</p>
          <div className="flex gap-2">
            {([
              { value: 'VISA' as const, label: 'Visa', hint: 'Pay online now', icon: <CreditCard className="w-5 h-5 text-teal-600" /> },
              { value: 'CASH' as const, label: 'Cash', hint: 'Pay at the gym', icon: <Banknote className="w-5 h-5 text-teal-600" /> },
            ]).map(m => (
              <button key={m.value} onClick={() => setPayMethod(m.value)}
                className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                            transition-colors ${
                  payMethod === m.value ? 'border-teal-600 bg-teal-50' : 'border-ink-200'
                }`}>
                {m.icon}
                <span className={`text-sm font-semibold ${
                  payMethod === m.value ? 'text-teal-700' : 'text-ink-900'
                }`}>{m.label}</span>
                <span className="text-xs text-ink-500">{m.hint}</span>
              </button>
            ))}
          </div>
          <p className="text-xs text-ink-500 mt-3">
            {payMethod === 'VISA'
              ? 'Processed securely via Paymob.'
              : 'Your package activates now — settle the amount with the coach or gym in person.'}
          </p>
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth loading={paying} onClick={handlePay}>
          {paying ? 'Processing…'
            : payMethod === 'CASH' ? `Confirm — Pay EGP ${finalPrice.toFixed(2)} in cash`
            : `Pay EGP ${finalPrice.toFixed(2)}`}
        </Button>
      </div>
    </div>
  )
}
