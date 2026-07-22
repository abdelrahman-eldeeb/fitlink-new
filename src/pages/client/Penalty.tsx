import { useEffect, useState } from 'react'
import { AlertTriangle, Check } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { penaltyApi } from '../../api/penalty'
import { ApiError } from '../../api/client'
import type { PenaltyChargeResponse } from '../../types'

function formatEGP(amount: number | null | undefined) {
  return `EGP ${(amount ?? 0).toFixed(2)}`
}

export function ClientPenalty() {
  const { profileId } = useAuth()
  const [balance, setBalance] = useState<number | null>(null)
  const [charges, setCharges] = useState<PenaltyChargeResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [paying, setPaying] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [toast, setToast] = useState<string | null>(null)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  function load() {
    if (!profileId) return
    setLoading(true)
    Promise.all([penaltyApi.getBalance(profileId), penaltyApi.listCharges(profileId)])
      .then(([b, c]) => { setBalance(b.balance); setCharges(c) })
      .finally(() => setLoading(false))
  }

  useEffect(load, [profileId])

  async function handlePay() {
    if (!profileId) return
    setPaying(true); setError(null)
    try {
      await penaltyApi.payOff(profileId)
      showToast('Penalty fee paid — you can book again.')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not process payment.')
    } finally {
      setPaying(false)
    }
  }

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="Penalty Fees" showBack={false} />
      <div className="px-5 pb-8 space-y-4">
        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl px-4 py-3">
            {toast}
          </div>
        )}
        {error && (
          <div className="bg-red-50 border border-red-100 text-red-700 text-sm rounded-xl px-4 py-3">
            {error}
          </div>
        )}

        <Card className="flex flex-col items-center text-center py-8">
          <div className="w-14 h-14 rounded-full bg-red-50 flex items-center justify-center mb-3">
            <AlertTriangle className="w-6 h-6 text-red-600" />
          </div>
          <p className="text-sm text-ink-500">Amount Owed</p>
          <p className="text-3xl font-bold text-red-600 mt-1">{formatEGP(balance)}</p>
          {(balance ?? 0) > 0 && (
            <Button className="mt-4" disabled={paying} onClick={handlePay}>
              {paying ? 'Processing…' : (
                <span className="inline-flex items-center justify-center gap-1.5">
                  <Check className="w-4 h-4" /> Pay Now
                </span>
              )}
            </Button>
          )}
        </Card>

        <Card>
          <p className="text-sm text-ink-700">
            Cancelling a session or class within 2 hours of the start time incurs a 50%
            penalty fee, which goes to the affected coach or gym. While you have an unpaid
            fee, you can't make new bookings or class registrations.
          </p>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">History</p>
          {charges.length === 0 ? (
            <EmptyState icon={<AlertTriangle className="w-6 h-6 text-teal-600" />} title="No penalty fees" />
          ) : (
            <div className="space-y-2">
              {charges.map(c => (
                <Card key={c.id} className="flex justify-between items-center">
                  <div>
                    <p className="text-sm font-medium text-ink-900">
                      {c.coachName ? `Session with ${c.coachName}` : c.gymName ? `Class at ${c.gymName}` : 'Late cancellation'}
                    </p>
                    <p className="text-xs text-ink-500">
                      {new Date(c.createdAt).toLocaleDateString(undefined, {
                        month: 'short', day: 'numeric', year: 'numeric',
                      })}
                      {' · '}{c.paid ? 'Paid' : 'Unpaid'}
                    </p>
                  </div>
                  <span className={`text-sm font-semibold ${c.paid ? 'text-ink-500' : 'text-red-600'}`}>
                    {formatEGP(c.amount)}
                  </span>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
