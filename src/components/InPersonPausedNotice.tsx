import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { CirclePause } from 'lucide-react'
import { Card } from './Card'
import { useAuth } from '../context/AuthContext'
import { coachesApi } from '../api/coaches'
import type { CoachProfileResponse } from '../types'

/**
 * Owner decision 2026-09-19: while a coach's gym is suspended, their in-person
 * training is paused — nobody can book an in-person slot or buy an in-person
 * package from them, and their upcoming in-person sessions were cancelled and
 * refunded. Online training carries on. The server says so on the coach's
 * profile (`inPersonPaused`); this says it on the coach's own screens.
 *
 * Pass the profile when the screen already has it; otherwise it loads the
 * signed-in coach's own. Renders nothing unless the pause is on.
 */
export function InPersonPausedNotice({ profile }: { profile?: CoachProfileResponse | null }) {
  const { t } = useTranslation()
  const { profileId } = useAuth()
  const [own, setOwn] = useState<CoachProfileResponse | null>(null)

  useEffect(() => {
    if (profile !== undefined || !profileId) return
    coachesApi.getById(profileId).then(setOwn).catch(() => {})
  }, [profile, profileId])

  const coach = profile !== undefined ? profile : own
  if (!coach?.inPersonPaused) return null
  return (
    <Card className="border-amber-200 bg-amber-50" role="status">
      <p className="text-sm font-semibold text-amber-700 inline-flex items-center gap-1.5">
        <CirclePause className="w-4 h-4" aria-hidden /> {t('coach.inPersonPaused.title')}
      </p>
      <p className="text-xs text-amber-700 mt-1">
        {t('coach.inPersonPaused.body', { gym: coach.affiliatedGymDisplay ?? '' })}
      </p>
    </Card>
  )
}
