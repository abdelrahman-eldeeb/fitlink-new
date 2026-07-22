import { useEffect, useState } from 'react'
import { CreditCard } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { PromoCodeField } from '../../components/PromoCodeField'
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
      })
      navigate('/client/packages', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Payment failed — try again.')
    } finally {
      setPaying(false)
    }
  }

  if (notFound) return <ErrorBanner message="Package not found." />
  if (!pkg) return <Spinner />

  const price = Number(pkg.price)
  const finalPrice = promo?.finalAmount ?? price

  return (
    <div className="flex flex-col min-h-screen">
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

        <Card className="flex items-center gap-3 bg-ink-50">
          <CreditCard className="w-6 h-6 text-teal-600 flex-shrink-0" />
          <div>
            <p className="text-sm font-semibold text-ink-900">Visa — Online payment</p>
            <p className="text-xs text-ink-500">Processed securely via Paymob</p>
          </div>
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth disabled={paying} onClick={handlePay}>
          {paying ? 'Processing…' : `Pay EGP ${finalPrice.toFixed(2)}`}
        </Button>
      </div>
    </div>
  )
}
