import { useEffect, useState } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { coachesApi } from '../../api/coaches'
import type { CoachProfileResponse } from '../../types'

export function ClientCoachDetail() {
  const { coachProfileId } = useParams()
  const navigate = useNavigate()
  const [coach, setCoach] = useState<CoachProfileResponse | null>(null)

  useEffect(() => {
    if (coachProfileId) coachesApi.getById(Number(coachProfileId)).then(setCoach)
  }, [coachProfileId])

  if (!coach) return <Spinner />

  return (
    <div className="flex flex-col h-full">
      <TopHeader title="" />
      <div className="px-5 flex-1">
        <div className="w-full h-48 rounded-card bg-ink-100 flex items-center justify-center text-5xl font-bold text-ink-300 mb-4">
          {coach.fullName.charAt(0)}
        </div>

        <span className="inline-block px-2.5 py-1 rounded-pill bg-teal-100 text-teal-700 text-xs font-semibold mb-2">
          {coach.specialtyNames[0] ?? 'Coach'}
        </span>
        <h1 className="text-xl font-bold text-ink-900">{coach.fullName}</h1>
        <p className="text-sm text-ink-500 mt-1">
          {coach.city} {coach.offersOnline && '· Offers online sessions'}
        </p>

        {coach.bio && <p className="text-sm text-ink-700 mt-4 leading-relaxed">{coach.bio}</p>}

        {coach.specialtyNames.length > 0 && (
          <div className="flex flex-wrap gap-2 mt-4">
            {coach.specialtyNames.map((s) => (
              <span key={s} className="px-2.5 py-1 rounded-pill bg-ink-100 text-ink-700 text-xs font-medium">
                {s}
              </span>
            ))}
          </div>
        )}
      </div>

      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button fullWidth onClick={() => navigate(`/client/coach/${coach.id}/book`)}>
          Book a Session
        </Button>
      </div>
    </div>
  )
}
