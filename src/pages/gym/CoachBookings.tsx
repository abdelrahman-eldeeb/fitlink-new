import { useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { TopHeader } from '../../components/TopHeader'
import { CoachBookingsList } from '../../components/CoachBookingsList'
import { ErrorBanner } from '../../components/Spinner'
import { useSection } from '../../lib/useSection'
import { coachesApi } from '../../api/coaches'
import type { CoachProfileResponse } from '../../types'

/**
 * One affiliated coach's bookings, as their own Bookings page shows them —
 * a page of its own, reached from the Bookings button on their card.
 *
 * In-person only, and read-only: see CoachBookingsList for why. The header
 * carries the coach's name because, unlike the coach's own page, whose
 * bookings these are is the first thing the gym needs to know.
 */
export function GymCoachBookings() {
  const { t } = useTranslation()
  const { coachProfileId } = useParams()

  const coachSection = useSection(
    () => (coachProfileId ? coachesApi.getById(Number(coachProfileId)) : null),
    [coachProfileId], null as CoachProfileResponse | null, t('gym.coachBookings.loadFailed'),
  )

  return (
    <div>
      {/* Falls back to a plain title rather than blocking on the name — the
          list loads off the id in the URL and doesn't need it. */}
      <TopHeader
        title={coachSection.data?.fullName ?? t('nav.bookings')}
        subtitle={t('gym.coachBookings.subtitle')}
      />
      {coachSection.error && <ErrorBanner message={coachSection.error} />}
      <div className="px-5 pb-8 pt-2">
        {coachProfileId && <CoachBookingsList coachProfileId={Number(coachProfileId)} />}
      </div>
    </div>
  )
}
