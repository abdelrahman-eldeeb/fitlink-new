import { useState } from 'react'
import { Check, CreditCard, Banknote } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { WalletIcon } from '../../components/Icons'
import { PenaltyChargesList } from '../../components/PenaltyChargesList'
import { useToast } from '../../components/Toast'
import { ErrorBanner } from '../../components/Spinner'
import { SectionBody } from '../../components/SectionBody'
import { Skeleton } from '../../components/Skeleton'
import { useSection } from '../../lib/useSection'
import { ApiError } from '../../api/client'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { penaltyApi } from '../../api/penalty'
import type { PenaltyChargeResponse } from '../../types'

type PayMethod = 'VISA' | 'CASH'

function formatEGP(amount: number | null | undefined) {
  return `EGP ${(amount ?? 0).toFixed(2)}`
}

export function ClientCredit() {
  const { user, profileId } = useAuth()
  const [payModal, setPayModal] = useState(false)
  const [payMethod, setPayMethod] = useState<PayMethod>('VISA')
  const [paying, setPaying] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const { showToast } = useToast()


  /* The balance and the penalty history came from two endpoints behind one
     Promise.all, so the balance card — the reason people open this page — waited
     on the charge list, and either failing hid both. */
  const balanceSection = useSection(
    () => (user ? usersApi.getClientProfile(user.id).then(p => p.creditBalance) : null),
    [user],
    null as number | null,
    'Could not load your balance.',
  )
  const chargesSection = useSection(
    () => (profileId ? penaltyApi.listCharges(profileId) : null),
    [profileId],
    [] as PenaltyChargeResponse[],
    'Could not load your penalty history.',
  )

  const creditBalance = balanceSection.data
  const charges = chargesSection.data

  function load() {
    balanceSection.reload()
    chargesSection.reload()
  }

  const owed = (creditBalance ?? 0) < 0

  async function handlePay() {
    if (!profileId) return
    setPaying(true); setError(null)
    try {
      await penaltyApi.payOff(profileId)
      setPayModal(false)
      showToast('Penalty paid — you can book again')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not process payment.')
    } finally {
      setPaying(false)
    }
  }

  return (
    <div>
      <TopHeader title="My Credit" />
      <div className="px-5 pb-8 space-y-4">

        <SectionBody section={balanceSection} skeleton={
          <Card className="flex flex-col items-center gap-3 py-8">
            <Skeleton className="w-14 h-14 rounded-full" />
            <Skeleton className="h-3 w-24 rounded-full" />
            <Skeleton className="h-7 w-32 rounded-lg" />
          </Card>
        }>
        <Card className="flex flex-col items-center text-center py-8">
          <div className={`w-14 h-14 rounded-full flex items-center justify-center mb-3 ${
            owed ? 'bg-red-50' : 'bg-teal-50'
          }`}>
            <WalletIcon active size={26} />
          </div>
          <p className="text-sm text-ink-500">{owed ? 'Amount Owed' : 'Available Balance'}</p>
          <p className={`text-3xl font-bold mt-1 ${owed ? 'text-red-600' : 'text-teal-700'}`}>
            {formatEGP(creditBalance)}
          </p>
          {owed && (
            <Button className="mt-4" onClick={() => setPayModal(true)}>
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> Pay Now
              </span>
            </Button>
          )}
        </Card>
        </SectionBody>

        <Card>
          <p className="text-sm text-ink-700">
            {owed
              ? "Cancelling a session or class within 2 hours of the start time incurs a 50% "
                + "penalty fee. While you owe a fee, you can't make new bookings or class "
                + 'registrations until it\'s paid off.'
              : 'When an admin resolves a reported problem with a refund, you can redeem it '
                + "here from My Bookings — it's added to this balance instead of being sent "
                + 'back to your original payment method. A late-cancellation penalty fee also '
                + 'shows up here as a negative balance.'}
          </p>
        </Card>

        <SectionBody section={chargesSection} rows={2}>
          {user && <PenaltyChargesList charges={charges} userId={user.id} />}
        </SectionBody>
      </div>

      {/* Pay-off modal — same Visa/Cash pattern as every other checkout in the app. */}
      {payModal && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">How would you like to pay?</p>
            <p className="text-sm text-ink-500 text-center mb-4">
              {formatEGP(Math.abs(creditBalance ?? 0))} owed
            </p>
            {error && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {error}
              </div>
            )}
            <div className="flex gap-3 mb-4">
              {(['VISA', 'CASH'] as PayMethod[]).map(m => (
                <button key={m} onClick={() => setPayMethod(m)}
                  className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                              transition-colors ${
                    payMethod === m ? 'border-teal-600 bg-teal-50' : 'border-ink-200'
                  }`}>
                  {m === 'VISA'
                    ? <CreditCard className="w-5 h-5 text-teal-600" />
                    : <Banknote className="w-5 h-5 text-teal-600" />}
                  <span className={`text-sm font-semibold ${
                    payMethod === m ? 'text-teal-700' : 'text-ink-900'
                  }`}>{m === 'VISA' ? 'Visa' : 'Cash'}</span>
                </button>
              ))}
            </div>
            <Button fullWidth loading={paying} onClick={handlePay}>
              {paying ? 'Processing…' : `Pay ${formatEGP(Math.abs(creditBalance ?? 0))}`}
            </Button>
            <button className="w-full text-xs text-ink-500 py-2 mt-1"
              onClick={() => setPayModal(false)}>
              Cancel
            </button>
          </div>
        </div>
      )}
    </div>
  )
}
