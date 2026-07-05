import { useParams, useNavigate, useLocation } from 'react-router-dom'
import { useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import { ApiError } from '../../api/client'

interface ClassPayState {
  className:  string
  gymName:    string
  classDate:  string
  startTime:  string
  endTime:    string
  priceEgp:   number
}

export function ClientClassPay() {
  const { classScheduleId } = useParams()
  const navigate  = useNavigate()
  const location  = useLocation()
  const { profileId } = useAuth()

  const state = location.state as ClassPayState | null
  const [paying,  setPaying]  = useState(false)
  const [error,   setError]   = useState<string | null>(null)

  if (!state || !classScheduleId || !profileId) {
    return <ErrorBanner message="Missing class details — go back and try again." />
  }

  const price = state.priceEgp

  async function handlePay() {
    setPaying(true); setError(null)
    try {
      // Simulate Paymob → then register the client
      await schedulesApi.register(Number(classScheduleId), { clientProfileId: profileId! })
      navigate('/client/bookings', {
        replace: true,
        state: { toast: `Registered for ${state.className} ✓` },
      })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Payment failed.')
    } finally {
      setPaying(false)
    }
  }

  return (
    <div className="flex flex-col min-h-screen">
      <TopHeader title="Class Payment" />
      <div className="px-5 flex-1 space-y-4">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900">{state.className}</p>
          <p className="text-sm text-ink-500 mt-0.5">{state.gymName}</p>
          <p className="text-sm text-ink-500">
            {new Date(state.classDate).toLocaleDateString(undefined, {
              weekday: 'short', month: 'short', day: 'numeric',
            })}
            {' · '}{state.startTime} – {state.endTime}
          </p>
          <div className="flex justify-between items-center mt-3 pt-3 border-t border-ink-100">
            <span className="text-sm text-ink-500">Total due</span>
            <span className="text-2xl font-bold text-teal-700">
              EGP {price.toFixed(2)}
            </span>
          </div>
        </Card>

        <Card className="flex items-center gap-3 bg-ink-50">
          <span className="text-2xl">💳</span>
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
