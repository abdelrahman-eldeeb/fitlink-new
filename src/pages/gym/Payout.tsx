import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Check, Info } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { useFormat } from '../../lib/format'
import { gymsApi } from '../../api/gyms'
import { sessionTypesApi } from '../../api/sessionTypes'
import { ApiError } from '../../api/client'
import { isIndividualSessionType } from './IndividualPricing'
import type { CoachProfileResponse } from '../../types'

/** The stored value is the gym's cut; the gym edits the coach's side of it. */
function coachShareOf(coach: CoachProfileResponse) {
  return coach.gymRevenueSharePercentage == null
    ? '' : String(100 - coach.gymRevenueSharePercentage)
}

/**
 * Coach session payout: pick a coach, set what they keep of each session
 * price; the gym keeps the rest. Stored server-side as the gym's inverse cut.
 * Moved from the gym Profile to Coaches → Manage (owner, 2026-10-03).
 */
export function GymPayout() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [error, setError] = useState<string | null>(null)
  // The saved in-person price, read only to ground the worked example.
  const [storedPrice, setStoredPrice] = useState('')
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [shareCoachId, setShareCoachId] = useState('')
  const [coachShare, setCoachShare] = useState('')
  const [savingShare, setSavingShare] = useState(false)
  const [shareSaved, setShareSaved] = useState(false)

  useEffect(() => {
    if (!profileId) return
    Promise.all([
      sessionTypesApi.listActive('COACH'),
      sessionTypesApi.getGymPricing(profileId).catch(() => []),
    ]).then(([types, pricing]) => {
      const individual = types.find(st => isIndividualSessionType(st.name))
      const existing = individual && pricing.find(p => p.sessionTypeId === individual.id)
      setStoredPrice(existing ? String(existing.priceEgp) : '')
    }).catch(() => {})
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches).catch(() => {})
  }, [profileId])

  /** Selecting a coach loads that coach's current split into the editor. */
  function handleSelectShareCoach(value: string) {
    setShareCoachId(value)
    setShareSaved(false)
    const coach = coaches.find(c => String(c.id) === value)
    setCoachShare(coach ? coachShareOf(coach) : '')
  }

  async function handleSaveCoachShare() {
    if (!profileId || !shareCoachId) return
    setSavingShare(true)
    setError(null)
    try {
      const updated = await gymsApi.setCoachSessionShare(
        profileId, Number(shareCoachId), Number(coachShare),
      )
      setCoaches(prev => prev.map(c => (c.id === updated.id ? updated : c)))
      setShareSaved(true)
      setTimeout(() => setShareSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.splitFailed'))
    } finally {
      setSavingShare(false)
    }
  }

  return (
    <div>
      <TopHeader title={t('gym.profile.payout')} backFallback="/gym/coaches?tab=manage" />
      <div className="px-5 pb-8">
        {error && <div className="mb-4"><ErrorBanner message={error} /></div>}
        <p className="text-sm text-ink-500 mb-5">{t('gym.profile.payoutHint')}</p>

        {coaches.length === 0 ? (
          <p className="text-sm text-ink-500">{t('gym.profile.noCoachesYet')}</p>
        ) : (
          <div className="space-y-4">
            <SelectField label={t('gym.assignments.coach')} value={shareCoachId}
              onChange={e => handleSelectShareCoach(e.target.value)}>
              <option value="">{t('gym.profile.selectCoach')}</option>
              {coaches.map(c => (
                <option key={c.id} value={c.id}>
                  {c.fullName}
                  {c.gymRevenueSharePercentage != null
                    && ` — ${t('gym.profile.keepsPercent', { percent: 100 - c.gymRevenueSharePercentage })}`}
                </option>
              ))}
            </SelectField>

            {shareCoachId && (
              <>
                <label className="block">
                  <span className="block text-xs font-medium text-ink-700 mb-1">{t('gym.profile.coachKeeps')}</span>
                  <div className="flex items-center h-14 px-4 rounded-2xl border border-ink-200 bg-surface focus-within:border-border-brand">
                    <input type="number" min="0" max="100" step="1" inputMode="numeric"
                      value={coachShare}
                      onChange={e => { setCoachShare(e.target.value); setShareSaved(false) }}
                      placeholder={t('gym.profile.percentPlaceholder')}
                      className="flex-1 min-w-0 bg-transparent text-2xl font-bold text-ink-900 tabular-nums outline-none" />
                    <span className="text-sm font-semibold text-ink-500">{t('gym.profile.perSession')}</span>
                  </div>
                </label>

                {/* Grounds the percentage in the gym's own in-person price */}
                {coachShare !== '' && Number(coachShare) >= 0 && Number(coachShare) <= 100
                  && storedPrice !== '' && (
                  <p className="flex gap-2.5 text-sm text-ink-700 leading-relaxed">
                    <Info className="w-4 h-4 text-brand shrink-0 mt-0.5" aria-hidden />
                    <span>
                      {t('gym.profile.splitExample', {
                        total: fmt.egp(parseFloat(storedPrice)),
                        coach: fmt.egp(parseFloat(storedPrice) * Number(coachShare) / 100),
                        gym: fmt.egp(parseFloat(storedPrice) * (100 - Number(coachShare)) / 100),
                      })}
                    </span>
                  </p>
                )}

                <Button fullWidth disabled={
                  savingShare || coachShare === ''
                  || Number(coachShare) < 0 || Number(coachShare) > 100
                } onClick={handleSaveCoachShare}>
                  {shareSaved
                    ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> {t('gym.profile.savedLabel')}</span>
                    : savingShare ? t('common.saving') : t('gym.profile.saveSplit')}
                </Button>
              </>
            )}
          </div>
        )}
      </div>
    </div>
  )
}
