import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router-dom'
import { Coins } from 'lucide-react'
import { tokensApi } from '../api/tokens'
import { useAuth } from '../context/AuthContext'
import { Button } from './Button'
import type { TokenQuote } from '../types'
import type { TokenShortfall } from '../lib/tokenErrors'

/**
 * What paying with FitLink Tokens will cost, shown under a checkout's method
 * row when Tokens are chosen: the cost, the balance, and the balance after —
 * or, when the Tokens are short, how many are missing and a way to buy them.
 *
 * Every figure is the server's (a quote for the price the checkout shows,
 * after any promo code). The purchase works it out again when it is made, so
 * `shortfall` — the server's answer to a refused purchase — wins over the quote.
 *
 * Reports whether the Tokens cover the price through `onAffordableChange`, so
 * the checkout can hold its confirm button until they do.
 */
export function TokenCheckoutSummary({ amountEgp, shortfall, onAffordableChange }: {
  amountEgp: number
  shortfall?: TokenShortfall | null
  onAffordableChange?: (affordable: boolean) => void
}) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { profileId } = useAuth()
  const [quote, setQuote] = useState<TokenQuote | null>(null)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    if (!profileId) return
    let live = true
    setFailed(false)
    tokensApi.quote(profileId, amountEgp)
      .then(q => { if (live) setQuote(q) })
      .catch(() => { if (live) { setQuote(null); setFailed(true) } })
    return () => { live = false }
  }, [profileId, amountEgp])

  const shown: TokenQuote | null = shortfall
    ? { ...shortfall, affordable: false }
    : quote

  useEffect(() => {
    onAffordableChange?.(shown?.affordable ?? false)
  }, [shown?.affordable])

  if (failed && !shortfall) {
    return <p className="text-xs text-red-600 mt-3">{t('tokens.checkout.quoteFailed')}</p>
  }
  if (!shown) {
    return <p className="text-xs text-ink-500 mt-3">{t('tokens.checkout.loading')}</p>
  }

  return (
    <div className="mt-3 pt-3 border-t border-ink-100 space-y-1.5" aria-live="polite">
      <Line label={t('tokens.checkout.cost')} value={t('tokens.count', { count: shown.required })} strong />
      <Line label={t('tokens.checkout.balance')} value={t('tokens.count', { count: shown.available })} />
      {shown.affordable ? (
        <Line label={t('tokens.checkout.after')}
          value={t('tokens.count', { count: shown.available - shown.required })} />
      ) : (
        <div className="pt-1.5">
          <p className="text-sm font-semibold text-red-600">{t('tokens.checkout.insufficient')}</p>
          <p className="text-xs text-ink-600 mt-0.5">
            {t('tokens.checkout.shortfall', {
              required: shown.required, available: shown.available, missing: shown.missing,
            })}
          </p>
          <Button variant="outline" className="mt-2 px-3 py-2 text-sm inline-flex items-center gap-1.5"
            onClick={() => navigate('/client/tokens')}>
            <Coins className="w-4 h-4" /> {t('tokens.checkout.buy')}
          </Button>
        </div>
      )}
      {amountEgp > 0 && shown.required > 0 && (
        <p className="text-xs text-ink-500 pt-1">{t('tokens.checkout.roundedUp')}</p>
      )}
    </div>
  )
}

function Line({ label, value, strong }: { label: string; value: string; strong?: boolean }) {
  return (
    <div className="flex justify-between text-sm">
      <span className="text-ink-500">{label}</span>
      <span className={strong ? 'font-bold text-brand' : 'font-medium text-ink-900'}>{value}</span>
    </div>
  )
}
