import { BadgeCheck } from 'lucide-react'
import { useTranslation } from 'react-i18next'

/** US-14 — shown next to a coach's name once their average rating hits the
 *  top-coach threshold (see CoachRatingServiceImpl.TOP_COACH_THRESHOLD). */
export function VerifiedBadge() {
  const { t } = useTranslation()
  return (
    <span className="inline-flex items-center gap-1 text-xs font-semibold text-brand
                     bg-surface-tint-1 px-2 py-0.5 rounded-pill">
      <BadgeCheck className="w-3.5 h-3.5" /> {t('badge.topCoach')}
    </span>
  )
}
