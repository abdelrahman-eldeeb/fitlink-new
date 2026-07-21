import { useEffect, useState } from 'react'
import { CreditCard } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { ClassScheduleResponse, GymResponse } from '../../types'

export function ClientClassPay() {
  const { classScheduleId } = useParams()
  const navigate  = useNavigate()
  const { profileId } = useAuth()

  const [classSchedule, setClassSchedule] = useState<ClassScheduleResponse | null>(null)
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [paying, setPaying]   = useState(false)
  const [error,  setError]    = useState<string | null>(null)

  // Fetch class details directly — no dependency on navigation state
  useEffect(() => {
    if (!classScheduleId) return
    schedulesApi.getById(Number(classScheduleId))
      .then(async (c) => {
        setClassSchedule(c)
        // gymId is available on ClassScheduleResponse
        if ((c as any).gymId) {
          gymsApi.getById((c as any).gymId).then(setGym).catch(() => {})
        }
      })
      .catch(() => setError('Class not found.'))
  }, [classScheduleId])

  async function handlePay() {
    if (!profileId || !classScheduleId) return
    setPaying(true); setError(null)
    try {
      await schedulesApi.register(Number(classScheduleId), { clientProfileId: profileId })
      navigate('/client/bookings', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Payment failed — try again.')
    } finally {
      setPaying(false)
    }
  }

  if (!classSchedule) return <Spinner />

  const price = parseFloat(String((classSchedule as any).priceEgp ?? 0))

  return (
    <div className="flex flex-col min-h-screen">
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
              EGP {price.toFixed(2)}
            </span>
          </div>
        </Card>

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
          {paying ? 'Processing…' : `Pay EGP ${price.toFixed(2)}`}
        </Button>
      </div>
    </div>
  )
}
