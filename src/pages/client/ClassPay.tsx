import { useEffect, useState } from 'react'
import { CreditCard } from 'lucide-react'
import { useParams, useNavigate, useLocation } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { PromoCodeField } from '../../components/PromoCodeField'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import { ErrorModal } from '../../components/ErrorModal'
import { isUnpaidFeeError, UNPAID_FEE_MODAL } from '../../lib/blockingErrors'
import type { ClassScheduleResponse, GymResponse } from '../../types'

export function ClientClassPay() {
  const { classScheduleId } = useParams()
  const navigate  = useNavigate()
  const location  = useLocation()
  const { profileId } = useAuth()

  // gymId isn't returned on ClassScheduleResponse — it's passed via nav state
  // from GymDetail (the only entry point into this page).
  const gymId = (location.state as { gymId?: number } | null)?.gymId ?? null

  const [classSchedule, setClassSchedule] = useState<ClassScheduleResponse | null>(null)
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [paying, setPaying]   = useState(false)
  const [error,  setError]    = useState<string | null>(null)
  const [feeBlocked, setFeeBlocked] = useState(false)
  const [promo, setPromo]     = useState<{ code: string; discountAmount: number; finalAmount: number } | null>(null)

  useEffect(() => {
    if (!classScheduleId) return
    schedulesApi.getById(Number(classScheduleId))
      .then(setClassSchedule)
      .catch(() => setError('Class not found.'))
    if (gymId) {
      gymsApi.getById(gymId).then(setGym).catch(() => {})
    }
  }, [classScheduleId, gymId])

  async function handlePay() {
    if (!profileId || !classScheduleId) return
    setPaying(true); setError(null)
    try {
      await schedulesApi.register(Number(classScheduleId), {
        clientProfileId: profileId,
        promoCode: promo?.code ?? null,
      })
      navigate('/client/bookings', { replace: true })
    } catch (err) {
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : 'Payment failed — try again.')
    } finally {
      setPaying(false)
    }
  }

  // Header stays put while the body loads — blanking it takes the back
  // button with it, which strands the user mid-flow.
  if (!classSchedule) return (
    <div>
      <TopHeader title="Class Payment" />
      <div className="px-5 pt-1"><SkeletonList rows={2} /></div>
    </div>
  )

  const price = parseFloat(String(classSchedule.priceEgp ?? 0))
  const finalPrice = promo?.finalAmount ?? price

  return (
    <div className="flex flex-col min-h-full">
      <TopHeader title="Class Payment" />
      <div className="px-5 flex-1 space-y-4 pb-4">

        {error && (
          <div className="bg-red-50 border border-red-100 text-red-700 text-sm rounded-xl px-4 py-3">
            {error}
          </div>
        )}

        <Card>
          <p className="font-semibold text-ink-900">{classSchedule.className}</p>
          {gym && <p className="text-sm text-ink-500 mt-0.5">{gym.businessName}</p>}
          <p className="text-sm text-ink-500">
            {new Date(classSchedule.classDate).toLocaleDateString(undefined, {
              weekday: 'short', month: 'short', day: 'numeric',
            })}
            {' · '}
            {String(classSchedule.startTime).slice(0, 5)} – {String(classSchedule.endTime).slice(0, 5)}
          </p>
          <div className="flex justify-between items-center mt-3 pt-3 border-t border-ink-100">
            <span className="text-sm text-ink-500">Total due</span>
            <span className="text-2xl font-bold text-teal-700">
              EGP {finalPrice.toFixed(2)}
            </span>
          </div>
        </Card>

        {gymId && price > 0 && (
          <PromoCodeField
            gymId={gymId}
            amount={price}
            onApplied={(codeVal, discountAmount, finalAmount) => setPromo({ code: codeVal, discountAmount, finalAmount })}
            onCleared={() => setPromo(null)}
          />
        )}

        <Card className="flex items-center gap-3 bg-ink-50">
          <CreditCard className="w-6 h-6 text-teal-600 flex-shrink-0" />
          <div>
            <p className="text-sm font-semibold text-ink-900">Visa — Online payment</p>
            <p className="text-xs text-ink-500">Processed securely via Paymob</p>
          </div>
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth loading={paying} onClick={handlePay}>
          {paying ? 'Processing…' : `Pay EGP ${finalPrice.toFixed(2)}`}
        </Button>
      </div>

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
