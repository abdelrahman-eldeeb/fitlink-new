import { useState } from 'react'
import { Gift, History } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { EmptyState } from '../../components/EmptyState'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { loyaltyApi } from '../../api/loyalty'
import { referralApi } from '../../api/referral'
import { ApiError } from '../../api/client'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { useToast } from '../../components/Toast'
import { ErrorBanner } from '../../components/Spinner'
import { SectionBody } from '../../components/SectionBody'
import { Skeleton } from '../../components/Skeleton'
import type { LoyaltyPerkResponse, LoyaltyPerkRedemptionResponse } from '../../types'

function scopeLabel(p: LoyaltyPerkResponse) {
  if (p.scope === 'COACH') return `From ${p.coachName ?? 'a coach'}`
  if (p.scope === 'GYM') return `From ${p.gymName ?? 'a gym'}`
  return 'Platform-wide'
}

export function ClientPerks() {
  const { profileId } = useAuth()
  const [busyId, setBusyId] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)
  const { showToast } = useToast()


  /* Balance, catalogue and history are three unrelated endpoints — the perk
     list shouldn't wait on the redemption history, and the platform-wide perk
     catalogue shouldn't disappear because this client's summary failed. */
  const pointsSection = useSection(
    () => (profileId ? referralApi.getSummary(profileId).then(s => s.loyaltyPoints) : null),
    [profileId], null as number | null, 'Could not load your points.',
  )
  const perksSection = useSection(
    () => loyaltyApi.listActivePerks(),
    [], [] as LoyaltyPerkResponse[], 'Could not load perks.',
  )
  const historySection = useSection(
    () => (profileId ? loyaltyApi.listRedemptionsForClient(profileId) : null),
    [profileId], [] as LoyaltyPerkRedemptionResponse[], 'Could not load your redemptions.',
  )

  const points = pointsSection.data
  const perks = perksSection.data
  const history = historySection.data

  function load() {
    pointsSection.reload()
    perksSection.reload()
    historySection.reload()
  }

  async function handleRedeem(perk: LoyaltyPerkResponse) {
    if (!profileId) return
    setBusyId(perk.id); setError(null)
    try {
      await loyaltyApi.redeem(perk.id, profileId)
      showToast(`Redeemed "${perk.name}"`)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not redeem this perk.')
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.

  return (
    <div>
      <TopHeader title="Redeem Perks" subtitle="Spend your loyalty points" />
      <div className="px-5 space-y-4 pb-8">
        {error && (
          <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3">
            {error}
          </div>
        )}

        <SectionBody section={pointsSection} skeleton={
          <Card className="flex flex-col items-center gap-3 py-8">
            <Skeleton className="w-14 h-14 rounded-full" />
            <Skeleton className="h-3 w-24 rounded-full" />
            <Skeleton className="h-7 w-32 rounded-lg" />
          </Card>
        }>
          <Card className="flex flex-col items-center text-center py-8">
            <div className="w-14 h-14 rounded-full bg-teal-50 flex items-center justify-center mb-3">
              <Gift className="w-6 h-6 text-teal-600" />
            </div>
            <p className="text-sm text-ink-500">Your Balance</p>
            <p className="text-3xl font-bold mt-1 text-teal-700">{points} points</p>
          </Card>
        </SectionBody>

        <CollapsibleSection title="Available Perks">
          <div className="pt-3">
          <SectionBody section={perksSection} rows={2}>
          {perks.length === 0 ? (
            <EmptyState icon={<Gift className="w-6 h-6 text-teal-600" />} title="No perks available right now" />
          ) : (
            <div className="space-y-2">
              {perks.map(p => {
                const limitReached = p.redemptionLimit != null && p.redemptionCount >= p.redemptionLimit
                const canAfford = (points ?? 0) >= p.pointCost
                const disabled = limitReached || !canAfford || busyId === p.id
                return (
                  <Card key={p.id}>
                    <div className="flex justify-between items-start gap-3">
                      <div className="flex-1 min-w-0">
                        <p className="font-semibold text-ink-900">{p.name}</p>
                        {p.description && <p className="text-xs text-ink-500 mt-0.5">{p.description}</p>}
                        <p className="text-xs text-ink-400 mt-0.5">
                          {scopeLabel(p)}
                          {p.redemptionLimit != null && ` · ${p.redemptionCount}/${p.redemptionLimit} claimed`}
                        </p>
                      </div>
                      <div className="flex flex-col items-end gap-1.5 flex-shrink-0">
                        <span className="text-sm font-bold text-teal-700">{p.pointCost} pts</span>
                        <Button className="h-11 px-3 text-xs" disabled={disabled} onClick={() => handleRedeem(p)}>
                          {busyId === p.id ? 'Redeeming…' : limitReached ? 'Sold out' : !canAfford ? 'Not enough points' : 'Redeem'}
                        </Button>
                      </div>
                    </div>
                  </Card>
                )
              })}
            </div>
          )}
          </SectionBody>
          </div>
        </CollapsibleSection>

        {history.length > 0 && (
          <CollapsibleSection title="Redemption History" icon={<History className="w-4 h-4 text-ink-500" />}>
            <div className="space-y-2 pt-3">
              {history.map(h => (
                <Card key={h.id} className="flex justify-between items-center">
                  <p className="text-sm font-medium text-ink-900">{h.perkName}</p>
                  <div className="text-right">
                    <p className="text-xs text-ink-500">-{h.pointsSpent} pts</p>
                    <p className="text-xs text-ink-400">
                      {new Date(h.redeemedAt).toLocaleDateString(undefined, { month: 'short', day: 'numeric', year: 'numeric' })}
                    </p>
                  </div>
                </Card>
              ))}
            </div>
          </CollapsibleSection>
        )}
      </div>
    </div>
  )
}
