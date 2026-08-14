import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { Copy, Check, Gift, Ticket, ChevronRight } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { referralApi } from '../../api/referral'
import { ApiError } from '../../api/client'
import type { ReferralSummaryResponse } from '../../types'

function formatDiscount(discountType: string, discountValue: number) {
  return discountType === 'PERCENTAGE' ? `${discountValue}% off` : `EGP ${discountValue.toFixed(2)} off`
}

export function ClientReferrals() {
  const { profileId } = useAuth()
  const [summary, setSummary] = useState<ReferralSummaryResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [copied, setCopied] = useState(false)
  const { showToast } = useToast()

  useEffect(() => {
    if (!profileId) return
    referralApi.getSummary(profileId).then(setSummary)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load your loyalty points.'))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Loyalty Points" subtitle="Share your link, earn loyalty points" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )
  if (!summary) return null

  const referralLink = `${window.location.origin}/register/client?ref=${summary.referralCode}`

  /**
   * The success path flips the button to "Copied", but the failure path had no
   * path at all — an unhandled rejection and a button that did nothing.
   *
   * It fails for a reason people actually hit: navigator.clipboard is only
   * available on a secure origin, so sharing the app over a plain-http tunnel
   * or LAN address loses it entirely. Falling back to selecting the link means
   * the copy still happens, by hand, instead of the page pretending it did.
   */
  function handleCopy() {
    navigator.clipboard?.writeText(referralLink).then(() => {
      setCopied(true)
      setTimeout(() => setCopied(false), 2000)
    }).catch(() => selectLinkForManualCopy())
      ?? selectLinkForManualCopy()
  }

  function selectLinkForManualCopy() {
    const el = document.getElementById('referral-link')
    if (el) {
      const range = document.createRange()
      range.selectNodeContents(el)
      const sel = window.getSelection()
      sel?.removeAllRanges()
      sel?.addRange(range)
    }
    showToast('Copying isn\'t available here — the link is selected, copy it manually.', 'error')
  }

  return (
    <div>
      <TopHeader title="Loyalty Points" subtitle="Share your link, earn loyalty points" />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        <Card className="flex flex-col items-center text-center py-8">
          <div className="w-14 h-14 rounded-full bg-surface-tint-1 flex items-center justify-center mb-3">
            <Gift className="w-6 h-6 text-brand" />
          </div>
          <p className="text-sm text-ink-500">Loyalty Points</p>
          <p className="text-3xl font-bold mt-1 text-brand">{summary.loyaltyPoints}</p>
        </Card>

        <Link to="/client/perks">
          <Card className="flex items-center justify-between hover:shadow-card-md transition-shadow">
            <div>
              <p className="font-semibold text-ink-900">Redeem your points</p>
              <p className="text-xs text-ink-500">Browse perks you can spend loyalty points on</p>
            </div>
            <ChevronRight className="w-5 h-5 text-ink-400 flex-shrink-0" />
          </Card>
        </Link>

        <Card>
          <p className="text-sm font-semibold text-ink-900 mb-1">Your referral link</p>
          <p className="text-xs text-ink-500 mb-3">
            Share this link with a friend — when they sign up with it, you earn loyalty points
            and they get a one-time welcome discount.
          </p>
          <div className="flex items-center gap-2">
            <div id="referral-link"
              className="flex-1 min-w-0 bg-ink-50 rounded-xl px-3 py-2.5 text-xs text-ink-700 truncate">
              {referralLink}
            </div>
            <Button className="h-11 px-3 flex-shrink-0" onClick={handleCopy}>
              {copied
                ? <span className="inline-flex items-center gap-1.5"><Check className="w-4 h-4" /> Copied</span>
                : <span className="inline-flex items-center gap-1.5"><Copy className="w-4 h-4" /> Copy</span>}
            </Button>
          </div>
        </Card>

        {summary.promoCodes.length > 0 && (
          <div>
            <p className="font-semibold text-ink-900 mb-2 inline-flex items-center gap-1.5">
              <Ticket className="w-4 h-4 text-brand" /> Your Promo Codes
            </p>
            <div className="space-y-2">
              {summary.promoCodes.map(p => (
                <Card key={p.id} className={`flex justify-between items-center ${p.redeemed ? 'opacity-60' : ''}`}>
                  <div>
                    <p className="text-sm font-semibold text-ink-900">{p.code}</p>
                    <p className="text-xs text-ink-500">
                      {formatDiscount(p.discountType, p.discountValue)}
                      {p.expiresAt && ` · expires ${new Date(p.expiresAt).toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' })}`}
                    </p>
                  </div>
                  <span className={`text-xs font-semibold ${p.redeemed ? 'text-ink-400' : 'text-brand'}`}>
                    {p.redeemed ? 'Used' : 'Active'}
                  </span>
                </Card>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
