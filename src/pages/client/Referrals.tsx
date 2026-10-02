import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import { Link } from 'react-router-dom'
import { Copy, Check, Gift, Ticket, ChevronRight, ChevronDown, Link2 } from 'lucide-react'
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
import { publicWebOrigin } from '../../lib/platform'

function formatDiscount(discountType: string, discountValue: number, t: TFunction, fmt: ReturnType<typeof useFormat>) {
  return discountType === 'PERCENTAGE'
    ? t('client.referrals.percentOff', { value: discountValue })
    : t('client.referrals.amountOff', { amount: fmt.egp(discountValue) })
}

export function ClientReferrals() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [summary, setSummary] = useState<ReferralSummaryResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const [copied, setCopied] = useState(false)
  const [linkOpen, setLinkOpen] = useState(false)
  const { showToast } = useToast()

  useEffect(() => {
    if (!profileId) return
    referralApi.getSummary(profileId).then(setSummary)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('client.referrals.loadFailed')))
      .finally(() => setLoading(false))
  }, [profileId, reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title={t('client.profile.loyalty.title')} subtitle={t('client.referrals.subtitle')} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )
  if (!summary) return null

  // Not window.location.origin: inside the iOS app that is capacitor://localhost,
  // a link no friend can open. null there until a public web address exists.
  const origin = publicWebOrigin()
  const referralLink = origin && `${origin}/register/client?ref=${summary.referralCode}`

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
    if (!referralLink) return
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
    showToast(t('client.referrals.copyUnavailable'), 'error')
  }

  return (
    <div>
      <TopHeader title={t('client.profile.loyalty.title')} subtitle={t('client.referrals.subtitle')} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        {/* Icon-led on purpose (owner, 2026-10-02): no photography here. */}
        <div className="flex flex-col items-center text-center pt-4 pb-2 fl-fade-in">
          <span className="w-20 h-20 rounded-full bg-surface-tint-1 flex items-center justify-center" aria-hidden>
            <Gift className="w-9 h-9 text-brand" />
          </span>
          <p className="text-sm text-ink-500 mt-4">{t('client.profile.loyalty.title')}</p>
          <p className="text-[44px] leading-none font-bold mt-1 text-brand tabular-nums">{summary.loyaltyPoints}</p>
        </div>

        <div className="rounded-[22px] border border-ink-100 shadow-card overflow-hidden divide-y divide-ink-100">
          <Link to="/client/perks" className="flex items-center gap-3.5 px-4 py-4 active:bg-ink-100">
            <span className="w-11 h-11 rounded-full bg-brand-fill text-on-fill flex items-center justify-center shrink-0" aria-hidden>
              <Gift className="w-5 h-5" />
            </span>
            <span className="flex-1 min-w-0">
              <span className="block font-semibold text-ink-900">{t('client.referrals.redeemPoints')}</span>
              <span className="block text-xs text-ink-500 mt-0.5">{t('client.referrals.redeemHint')}</span>
            </span>
            <ChevronRight className="w-5 h-5 text-ink-500 shrink-0 rtl-mirror" />
          </Link>

          <div>
            <button type="button" onClick={() => setLinkOpen(o => !o)} aria-expanded={linkOpen}
              className="w-full flex items-center gap-3.5 px-4 py-4 text-start active:bg-ink-100">
              <span className="w-11 h-11 rounded-full bg-surface-tint-1 text-brand flex items-center justify-center shrink-0" aria-hidden>
                <Link2 className="w-5 h-5" />
              </span>
              <span className="flex-1 min-w-0">
                <span className="block font-semibold text-ink-900">{t('client.referrals.yourLink')}</span>
                <span className="block text-xs text-ink-500 mt-0.5">{t('client.referrals.shareHint')}</span>
              </span>
              <ChevronDown className={`w-5 h-5 text-ink-500 shrink-0 transition-transform duration-200 ${linkOpen ? 'rotate-180' : ''}`} />
            </button>
            {linkOpen && (
              <div className="px-4 pb-4 fl-fade-in">
                {!referralLink ? (
                  <p className="text-sm text-ink-500 rounded-xl bg-surface-tint-1 px-3 py-3">{t('client.referrals.linkUnavailable')}</p>
                ) : (
                  <div className="flex items-center gap-2">
                    <div id="referral-link"
                      className="flex-1 min-w-0 bg-ink-100 rounded-xl px-3 py-2.5 text-xs text-ink-700 truncate">
                      {referralLink}
                    </div>
                    <Button className="h-11 px-3 flex-shrink-0" onClick={handleCopy}>
                      {copied
                        ? <span className="inline-flex items-center gap-1.5"><Check className="w-4 h-4" /> {t('client.referrals.copied')}</span>
                        : <span className="inline-flex items-center gap-1.5"><Copy className="w-4 h-4" /> {t('client.referrals.copy')}</span>}
                    </Button>
                  </div>
                )}
              </div>
            )}
          </div>
        </div>

        {summary.promoCodes.length > 0 && (
          <div>
            <p className="font-semibold text-ink-900 mb-2 inline-flex items-center gap-1.5">
              <Ticket className="w-4 h-4 text-brand" /> {t('client.referrals.promoCodes')}
            </p>
            <div className="space-y-2">
              {summary.promoCodes.map(p => (
                <Card key={p.id} className={`flex justify-between items-center ${p.redeemed ? 'opacity-60' : ''}`}>
                  <div>
                    <p className="text-sm font-semibold text-ink-900">{p.code}</p>
                    <p className="text-xs text-ink-500">
                      {formatDiscount(p.discountType, p.discountValue, t, fmt)}
                      {p.expiresAt && ` · ${t('client.referrals.expires', { date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric', year: 'numeric' }) })}`}
                    </p>
                  </div>
                  <span className={`text-xs font-semibold ${p.redeemed ? 'text-ink-400' : 'text-brand'}`}>
                    {t(p.redeemed ? 'client.referrals.used' : 'client.packages.active')}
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
