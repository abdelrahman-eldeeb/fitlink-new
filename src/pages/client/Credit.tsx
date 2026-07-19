import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { WalletIcon } from '../../components/Icons'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'

function formatEGP(amount: number | null | undefined) {
  return `EGP ${(amount ?? 0).toFixed(2)}`
}

export function ClientCredit() {
  const { user } = useAuth()
  const [creditBalance, setCreditBalance] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!user) return
    usersApi.getClientProfile(user.id)
      .then(p => setCreditBalance(p.creditBalance))
      .finally(() => setLoading(false))
  }, [user])

  return (
    <div>
      <TopHeader title="My Credit" showBack={false} />
      <div className="px-5 pb-8 space-y-4">
        {loading ? <Spinner /> : (
          <Card className="flex flex-col items-center text-center py-8">
            <div className="w-14 h-14 rounded-full bg-teal-50 flex items-center justify-center mb-3">
              <WalletIcon active size={26} />
            </div>
            <p className="text-sm text-ink-500">Available Balance</p>
            <p className="text-3xl font-bold text-teal-700 mt-1">
              {formatEGP(creditBalance ?? 0)}
            </p>
          </Card>
        )}

        <Card>
          <p className="text-sm text-ink-700">
            When an admin resolves a reported problem with a refund, you can redeem it
            here from My Bookings — it's added to this balance instead of being sent
            back to your original payment method.
          </p>
        </Card>
      </div>
    </div>
  )
}
