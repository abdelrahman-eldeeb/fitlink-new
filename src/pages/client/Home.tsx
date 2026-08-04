import { useEffect, useState } from 'react'
import { Hand, Hourglass } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { useSection } from '../../lib/useSection'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { EmptyState } from '../../components/EmptyState'
import { Mail } from 'lucide-react'
import { ExploreIcon, BuildingIcon, CalendarIcon, ChartIcon, ClockIcon } from '../../components/Icons'
import { NotificationBell } from '../../components/NotificationBell'
import { FLLogo } from '../../components/Logo'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { SectionBody } from '../../components/SectionBody'
import { Rail } from '../../components/Rail'
import { VenueCard } from '../../components/VenueCard'
import type { BookingResponse, CoachProfileResponse, GymResponse } from '../../types'

/** Highest rated first; unrated gyms sink rather than sorting as zero-star. */
function byRating(a: GymResponse, b: GymResponse) {
  return (Number(b.averageRating ?? -1)) - (Number(a.averageRating ?? -1))
}

function QuickAction({ to, label, children }: {
  to: string; label: string; children: React.ReactNode
}) {
  return (
    <Link to={to}
      className="flex flex-col items-center gap-2 p-3 rounded-card bg-white shadow-card
                 hover:shadow-card-md transition-shadow">
      <div className="w-10 h-10 rounded-2xl bg-teal-50 flex items-center justify-center">
        {children}
      </div>
      <span className="text-[10px] font-medium text-ink-700 text-center leading-tight">{label}</span>
    </Link>
  )
}

export function ClientHome() {
  const { user, profileId } = useAuth()
  const [upcoming, setUpcoming]   = useState<BookingResponse[]>([])
  const [coaches, setCoaches]     = useState<Record<number, CoachProfileResponse>>({})
  const [loading, setLoading]     = useState(true)

  /* Discovery rails. Each loads on its own so a slow recommendation query never
     holds up the schedule, and a failing one costs only its own row. */
  const coachesSection = useSection(
    () => (profileId ? coachesApi.recommend({ clientProfileId: profileId }) : null),
    [profileId], [] as CoachProfileResponse[], 'Could not load recommendations.',
  )
  const gymsSection = useSection(
    () => gymsApi.search({}).then(list => [...list].sort(byRating).slice(0, 10)),
    [], [] as GymResponse[], 'Could not load gyms.',
  )

  useEffect(() => {
    if (!profileId) return
    bookingsApi.listForClient(profileId)
      .then(async (bookings) => {
        const upcomingSessions = bookings.filter(
          b => b.status === 'CONFIRMED' && new Date(b.scheduledStart) > new Date()
        )
        setUpcoming(upcomingSessions)

        // Fetch coach names for the upcoming sessions
        const coachIds = [...new Set(upcomingSessions.map(b => b.coachProfileId))]
        const fetched: Record<number, CoachProfileResponse> = {}
        await Promise.all(
          coachIds.map(id =>
            coachesApi.getById(id).then(c => { fetched[id] = c }).catch(() => {})
          )
        )
        setCoaches(fetched)
      })
      .finally(() => setLoading(false))
  }, [profileId])

  const firstName = user?.fullName.split(' ')[0] ?? 'there'

  return (
    <div className="pb-4">
      {/* Top bar */}
      <div className="flex items-center justify-between px-5 pt-6 pb-2">
        <FLLogo size={32} />
        <NotificationBell />
      </div>

      {/* Greeting */}
      <div className="px-5 mt-3 mb-5">
        <p className="text-sm text-ink-500 inline-flex items-center gap-1.5">Hey, {firstName} <Hand className="w-4 h-4 text-teal-600" /></p>
        <h1 className="text-xl font-bold text-ink-900">Ready to crush your goals today?</h1>
      </div>

      {/* Quick Actions */}
      <div className="px-5 mb-6">
        <p className="font-bold text-ink-900 mb-3">Quick Actions</p>
        <div className="grid grid-cols-4 gap-3">
          <QuickAction to="/client/explore?tab=coaches" label="Find Trainers">
            <ExploreIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/explore?tab=gyms" label="Find Gyms">
            <BuildingIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/bookings" label="My Schedule">
            <ClockIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/health" label="My Progress">
            <ChartIcon active size={22} />
          </QuickAction>
          <QuickAction to="/client/inquiries" label="Inquiries">
            <Mail className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/client/waitlist" label="Waitlist">
            <Hourglass className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
        </div>
      </div>

      {/* Upcoming sessions — shown directly on home so tapping My Schedule
          shows them immediately rather than requiring the user to navigate away */}
      <div className="px-5">
        <div className="flex items-center justify-between mb-3">
          <p className="font-bold text-ink-900">My Schedule</p>
          <Link to="/client/bookings"
            className="text-xs font-semibold text-teal-600">
            See all →
          </Link>
        </div>

        {loading ? <SkeletonList rows={2} /> : upcoming.length === 0 ? (
          <EmptyState
            icon={<CalendarIcon active size={28} />}
            title="No upcoming sessions"
            description="Find a coach to book your first session."
            action={{ label: 'Find a coach', to: '/client/explore' }} />
        ) : (
          <div className="space-y-2">
            {upcoming.slice(0, 3).map(b => {
              const coach = coaches[b.coachProfileId]
              return (
                <Card key={b.id} className="flex justify-between items-start">
                  <div>
                    <p className="font-semibold text-ink-900 text-sm">
                      {new Date(b.scheduledStart).toLocaleDateString(undefined, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                    </p>
                    <p className="text-xs text-ink-500">
                      {new Date(b.scheduledStart).toLocaleTimeString(undefined, {
                        hour: '2-digit', minute: '2-digit',
                      })}
                      {coach ? ` · with ${coach.fullName}` : ''}
                      {' · '}{b.sessionType === 'IN_PERSON' ? 'In Person' : 'Online'}
                    </p>
                  </div>
                  <Badge tone={statusTone(b.status)}>{b.status}</Badge>
                </Card>
              )
            })}
            {upcoming.length > 3 && (
              <Link to="/client/bookings"
                className="text-xs text-center text-teal-600 font-semibold block pt-1">
                +{upcoming.length - 3} more sessions →
              </Link>
            )}
          </div>
        )}
      </div>

      {/* Discovery — the reason to open the app on a day with nothing booked. */}
      <Rail
        title="Picked for your goals"
        subtitle="Coaches matched to the specialties on your profile."
        seeAllTo="/client/explore?tab=coaches"
      >
        <SectionBody section={coachesSection} skeleton={<RailSkeleton />}>
          {coachesSection.data.slice(0, 10).map(c => (
            <VenueCard
              key={c.id}
              to={`/client/coach/${c.id}`}
              name={c.fullName}
              image={c.photoImage}
              meta={c.specialtyNames.slice(0, 3).join(' · ') || 'Personal training'}
              location={c.city}
              rating={c.averageRating}
              ratingCount={c.ratingCount}
              badge={c.offersOnline ? 'Online' : undefined}
            />
          ))}
          {coachesSection.data.length === 0 && <RailEmpty message="No coaches match your goals yet." />}
        </SectionBody>
      </Rail>

      <Rail
        title="Top-rated gyms"
        subtitle="The best-reviewed places to train near you."
        seeAllTo="/client/explore?tab=gyms"
      >
        <SectionBody section={gymsSection} skeleton={<RailSkeleton />}>
          {gymsSection.data.map(g => (
            <VenueCard
              key={g.id}
              to={`/client/gym/${g.id}`}
              name={g.businessName}
              image={g.coverImage}
              meta={g.area ?? g.city}
              location={g.governorate ?? g.city}
              rating={g.averageRating != null ? Number(g.averageRating) : null}
              ratingCount={g.ratingCount}
            />
          ))}
          {gymsSection.data.length === 0 && <RailEmpty message="No gyms listed yet." />}
        </SectionBody>
      </Rail>
    </div>
  )
}

/** Rail-shaped placeholder — same card footprint, so nothing shifts on load. */
function RailSkeleton() {
  return (
    <>
      {[0, 1].map(i => (
        <div key={i} className="w-[248px] shrink-0">
          <Skeleton className="w-full rounded-card" style={{ aspectRatio: '4 / 3' }} />
          <Skeleton className="h-3.5 w-2/3 rounded-full mt-2.5" />
          <Skeleton className="h-3 w-1/2 rounded-full mt-1.5" />
        </div>
      ))}
    </>
  )
}

function RailEmpty({ message }: { message: string }) {
  return (
    <div className="w-full py-6 text-center">
      <p className="text-sm text-ink-500">{message}</p>
    </div>
  )
}
