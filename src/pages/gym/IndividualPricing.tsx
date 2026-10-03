import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Check } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { sessionTypesApi } from '../../api/sessionTypes'
import { ApiError } from '../../api/client'
import type { SessionTypeResponse } from '../../types'

export function isIndividualSessionType(name: string) {
  return name.toLowerCase().includes('individual')
}

/**
 * The one in-person session price for all of the gym's affiliated coaches —
 * they don't set it themselves (online prices stay theirs). Moved here from
 * the gym Profile (owner, 2026-10-03): it is coach business, so it lives
 * under Coaches.
 */
export function GymIndividualPricing() {
  const { t } = useTranslation()
  const { profileId } = useAuth()
  const [sessionType, setSessionType] = useState<SessionTypeResponse | null>(null)
  const [price, setPrice] = useState('')
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!profileId) return
    Promise.all([
      sessionTypesApi.listActive('COACH'),
      sessionTypesApi.getGymPricing(profileId).catch(() => []),
    ]).then(([types, pricing]) => {
      const individual = types.find(st => isIndividualSessionType(st.name)) ?? null
      setSessionType(individual)
      const existing = individual && pricing.find(p => p.sessionTypeId === individual.id)
      setPrice(existing ? String(existing.priceEgp) : '')
    }).catch(() => setError(t('gym.coachSetup.pricingLoadFailed')))
      .finally(() => setLoading(false))
  }, [profileId])

  async function handleSave() {
    if (!profileId || !sessionType) return
    setSaving(true)
    setError(null)
    try {
      await sessionTypesApi.saveGymPricing(profileId, [
        { sessionTypeId: sessionType.id, priceEgp: parseFloat(price) },
      ])
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.availability.pricingSaveFailed'))
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <TopHeader title={t('gym.profile.individualPricing')} backFallback="/gym/coaches?tab=manage" />
      <div className="px-5 pb-8">
        {error && <div className="mb-4"><ErrorBanner message={error} /></div>}
        {loading ? <SkeletonList rows={2} /> : (
          <>
            <p className="text-sm text-ink-500 mb-5">{t('gym.profile.individualPricingHint')}</p>
            <label className="block">
              <span className="block text-xs font-medium text-ink-700 mb-1">{t('gym.profile.pricePerSession')}</span>
              <div className="flex items-center h-14 px-4 rounded-2xl border border-ink-200 bg-surface focus-within:border-border-brand">
                <span className="text-sm font-semibold text-ink-500">{t('coach.availability.currencyPrefix')}</span>
                <input type="number" min="0" step="0.01" inputMode="decimal"
                  value={price}
                  onChange={e => setPrice(e.target.value)}
                  placeholder="0.00"
                  disabled={!sessionType}
                  className="flex-1 min-w-0 ms-3 bg-transparent text-2xl font-bold text-ink-900 tabular-nums outline-none" />
              </div>
            </label>
            <Button fullWidth className="mt-6" disabled={saving || !price || !sessionType} onClick={handleSave}>
              {saved
                ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> {t('gym.profile.savedLabel')}</span>
                : saving ? t('common.saving') : t('coach.availability.savePricing')}
            </Button>
          </>
        )}
      </div>
    </div>
  )
}
