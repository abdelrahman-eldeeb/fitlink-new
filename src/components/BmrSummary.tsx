import { ACTIVITY_FACTORS, BMR_DESCRIPTION_KEY, activityFactorFor } from '../lib/bmr'
import { useTranslation } from 'react-i18next'
import type { ActivityLevel } from '../types'

/** The client's most recent BMR plus what it means in daily calories.
 *
 *  Rendered identically on the client's own Health page and on the coach's
 *  view of that client, so both sides quote the same figure.
 *
 *  With an activity level set, only that level is shown; without one, every
 *  level is listed, since there's no basis for picking one on their behalf. */
export function BmrSummary({
  bmr, activityLevel, audience = 'CLIENT',
}: {
  bmr: number
  activityLevel: ActivityLevel | null
  /** Switches the wording between "your" and "this client's". */
  audience?: 'CLIENT' | 'COACH'
}) {
  const { t } = useTranslation()
  const active = activityFactorFor(activityLevel)
  const rows = active ? [active] : ACTIVITY_FACTORS
  const isCoach = audience === 'COACH'

  return (
    <div className="border border-ink-100 rounded-card p-3">
      <div className="flex justify-between items-baseline gap-3">
        <p className="text-xs font-medium text-ink-700">{t('bmr.lastCalculated')}</p>
        <span className="text-lg font-bold text-brand whitespace-nowrap">{bmr} kcal/day</span>
      </div>
      <p className="text-xs text-ink-500 mt-1">{t(BMR_DESCRIPTION_KEY)}</p>

      <div className="mt-3 pt-3 border-t border-ink-100">
        <p className="text-xs font-medium text-ink-700 mb-1.5">
          {active
            ? (isCoach ? t('bmr.theirNeeds') : t('bmr.yourNeeds'))
            : t('bmr.needsByActivity')}
        </p>
        {rows.map(a => (
          <div key={a.level} className="flex justify-between items-baseline gap-3 py-1">
            <div className="min-w-0">
              <p className="text-xs font-medium text-ink-900">{t(a.labelKey)}</p>
              <p className="text-[11px] text-ink-500">{t(a.blurbKey)}</p>
            </div>
            <span className="text-sm font-semibold text-ink-900 whitespace-nowrap">
              {Math.round(bmr * a.factor)} kcal
              <span className="text-[11px] font-normal text-ink-500"> ×{a.factor}</span>
            </span>
          </div>
        ))}
        {!active && (
          <p className="text-[11px] text-ink-500 mt-1.5">
            {isCoach
              ? t('bmr.noActivityLevel')
              : t('bmr.pickActivityLevel')}
          </p>
        )}
      </div>
    </div>
  )
}
