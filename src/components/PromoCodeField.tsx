import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Tag, X } from 'lucide-react'
import { Button } from './Button'
import { promoCodesApi } from '../api/promoCodes'
import { ApiError } from '../api/client'

/** The reasons the server names, each with the client's own text. */
const REASON_KEYS = {
  PER_CLIENT_LIMIT: 'promo.perClientLimit',
  NOT_FOR_CLIENT:   'promo.notForClient',
  WRONG_COACH:      'promo.wrongCoach',
  WRONG_GYM:        'promo.wrongGym',
  // Not about the code: the client owes money (ClientDebtGuard), or is
  // suspended — which in practice never reaches here, a suspended account
  // being signed out.
  OUTSTANDING_DEBT: 'client.debt.promoBlocked',
  CLIENT_SUSPENDED: 'promo.invalid',
} as const

interface PromoCodeFieldProps {
  coachProfileId?: number | null
  gymId?: number | null
  amount: number
  onApplied: (code: string, discountAmount: number, finalAmount: number) => void
  onCleared: () => void
}

/** US-17 — shared "Apply" preview input. Validation only (no persistence);
 *  the actual redemption is recorded server-side at checkout submit time. */
export function PromoCodeField({ coachProfileId, gymId, amount, onApplied, onCleared }: PromoCodeFieldProps) {
  const { t } = useTranslation()
  const [input, setInput]     = useState('')
  const [applying, setApplying] = useState(false)
  const [error, setError]     = useState<string | null>(null)
  const [applied, setApplied] = useState<{ code: string; discountAmount: number } | null>(null)

  async function handleApply() {
    if (!input.trim()) return
    setApplying(true); setError(null)
    try {
      const result = await promoCodesApi.validate({
        code: input.trim(),
        coachProfileId: coachProfileId ?? null,
        gymId: gymId ?? null,
        amount,
      })
      if (result.valid && result.discountAmount != null && result.finalAmount != null) {
        setApplied({ code: input.trim(), discountAmount: result.discountAmount })
        onApplied(input.trim(), result.discountAmount, result.finalAmount)
      } else {
        // The server's message is English; a reason it names is shown in the
        // client's own language instead.
        setError(result.reason ? t(REASON_KEYS[result.reason]) : result.message || t('promo.invalid'))
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('promo.validateFailed'))
    } finally {
      setApplying(false)
    }
  }

  function handleClear() {
    setApplied(null)
    setInput('')
    setError(null)
    onCleared()
  }

  if (applied) {
    return (
      <div className="flex items-center justify-between rounded-xl border border-border-brand-subtle bg-surface-tint-1 px-3 py-2.5">
        <div className="flex items-center gap-2">
          <Tag className="w-4 h-4 text-brand" />
          <span className="text-sm font-semibold text-brand">{applied.code}</span>
          <span className="text-xs text-brand">− {t('common.currency.egp', { amount: applied.discountAmount.toFixed(2) })}</span>
        </div>
        <button onClick={handleClear} className="text-ink-400 hover:text-ink-600">
          <X className="w-4 h-4" />
        </button>
      </div>
    )
  }

  return (
    <div>
      <div className="flex gap-2">
        <input
          value={input}
          onChange={e => setInput(e.target.value.toUpperCase())}
          placeholder={t('promo.code')}
          className="flex-1 min-w-0 rounded-xl border border-ink-200 px-3 py-2.5 text-sm
                     focus:outline-none focus:border-border-brand"
        />
        <Button variant="outline" disabled={applying || !input.trim()} onClick={handleApply}>
          {applying ? t('auth.login.checking') : t('promo.apply')}
        </Button>
      </div>
      {error && <p className="text-xs text-red-600 mt-1.5">{error}</p>}
    </div>
  )
}
