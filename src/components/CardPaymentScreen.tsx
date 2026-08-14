import { useState, type ReactNode } from 'react'
import { CreditCard } from 'lucide-react'
import { TopHeader } from './TopHeader'
import { Card } from './Card'
import { Button } from './Button'
import { ErrorBanner } from './Spinner'
import { ApiError } from '../api/client'

/**
 * The card checkout, wherever the money is going.
 *
 * A session, a class place and a penalty balance are all settled the same way,
 * so they get the same screen — what is being paid for, what it costs, and the
 * one card that takes it. Only `onPay` differs between them.
 *
 * Card-only by design: cash is arranged with a coach or at a gym desk long
 * before anyone reaches this screen, so offering it here would be offering a
 * choice that has already been made.
 */
export function CardPaymentScreen({
  title, label, description, amount, onPay, children,
}: {
  title: string
  /** What the payment is for, e.g. "Session" or "Outstanding penalty fee". */
  label: string
  /** The heading above `label` — "Session", "Class", "Paying off". */
  description: string
  amount: number
  onPay: () => Promise<void>
  children?: ReactNode
}) {
  const [paying, setPaying] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handlePay() {
    setPaying(true); setError(null)
    try {
      await onPay()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Payment failed — try again.')
    } finally {
      setPaying(false)
    }
  }

  return (
    <div className="flex flex-col min-h-full">
      <TopHeader title={title} />
      <div className="px-5 flex-1 space-y-4 pb-4">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="text-sm text-ink-500 mb-1">{description}</p>
          <p className="font-semibold text-ink-900">{label}</p>
        </Card>

        <Card>
          <p className="text-sm text-ink-500 mb-1">Total due</p>
          <p className="text-3xl font-bold text-brand">
            EGP {Number(amount).toFixed(2)}
          </p>
        </Card>

        {children}

        <Card className="flex items-center gap-3 bg-ink-50">
          <CreditCard className="w-6 h-6 text-brand flex-shrink-0" />
          <div>
            <p className="text-sm font-semibold text-ink-900">Visa — Online payment</p>
            <p className="text-xs text-ink-500">Processed securely via Paymob</p>
          </div>
        </Card>
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth loading={paying} onClick={handlePay}>
          {paying ? 'Processing…' : `Pay EGP ${Number(amount).toFixed(2)}`}
        </Button>
      </div>
    </div>
  )
}
