import { useEffect, useState } from 'react'
import { Hand } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { packagesApi } from '../../api/packages'
import { membershipsApi } from '../../api/memberships'
import { schedulesApi } from '../../api/schedules'
import { useSection } from '../../lib/useSection'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { EmptyState } from '../../components/EmptyState'
import { CalendarIcon, UsersIcon } from '../../components/Icons'
import { NotificationBell } from '../../components/NotificationBell'
import { FLLogo } from '../../components/Logo'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { SectionBody } from '../../components/SectionBody'
import { Rail } from '../../components/Rail'
import { VenueCard } from '../../components/VenueCard'
import type {
  BookingResponse, CoachProfileResponse, GymResponse,
  ClientPackageResponse, ClientMembershipResponse, ClassScheduleResponse,
} from '../../types'

/** Highest rated first; unrated gyms sink rather than sorting as zero-star. */
function byRating(a: GymResponse, b: GymResponse) {
  return (Number(b.averageRating ?? -1)) - (Number(a.averageRating ?? -1))
}

/** One of the two things a client comes here to do. Bigger than the old
 *  quick-action tiles because there are now two of them, not six. */
function PrimaryAction({ to, label, hint, icon }: {
  to: string; label: string; hint: string; icon: React.ReactNode
}) {
  return (
    <Link to={to}
      className="flex flex-col gap-2 p-4 rounded-card bg-surface shadow-card
                 hover:shadow-card-md active:scale-[0.99] transition-all">
      <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center">
        {icon}
      </div>
      <div>
        <p className="font-semibold text-ink-900 text-sm leading-tight">{label}</p>
        <p className="text-[11px] text-ink-500 mt-0.5 truncate">{hint}</p>
      </div>
    </Link>
  )
}

export function ClientHome() {
  const { user, profileId } = useAuth()
  const [upcoming, setUpcoming]   = useState<BookingResponse[]>([])
  const [coaches, setCoaches]     = useState<Record<number, CoachProfileResponse>>({})
  const [loading, setLoading]     = useState(true)

  /* What the two primary buttons should do depends on what the client already
     holds. Someone with a package has already chosen their coach, so sending
     them to a search page is a step backwards — they go straight to that
     coach's slots. Same for a member and their gym's timetable. Everyone else
     lands on Explore, pre-filtered so every result is actually bookable. */
  const entitlementsSection = useSection(
    () => {
      if (!profileId) return null
      return Promise.all([
        packagesApi.listForClient(profileId),
        membershipsApi.listForClient(profileId),
      ]).then(([packages, memberships]) => ({ packages, memberships }))
    },
    [profileId],
    { packages: [] as ClientPackageResponse[], memberships: [] as ClientMembershipResponse[] },
    'Could not check your packages.',
  )

  const activePackage = entitlementsSection.data.packages.find(p =>
    (p.sessionsRemaining == null || p.sessionsRemaining > 0)
    && (p.expiresAt == null || new Date(p.expiresAt) > new Date())
    && !p.coachAssignmentPending)

  const activeMembership = entitlementsSection.data.memberships.find(m =>
    m.paymentConfirmationStatus === 'CONFIRMED' && new Date(m.expiresAt) > new Date())

  const sessionTo = activePackage
    ? `/client/coach/${activePackage.coachProfileId}/book`
    : '/client/explore?tab=coaches&bookable=1'

  const classTo = activeMembership
    ? `/client/gym/${activeMembership.gymId}?panel=classes`
    : '/client/explore?tab=gyms&withClasses=1'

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
  const classesSection = useSection(
    () => schedulesApi.listUpcomingAcrossGyms(12),
    [], [] as ClassScheduleResponse[], 'Could not load classes.',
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
        <p className="text-sm text-ink-500 inline-flex items-center gap-1.5">Hey, {firstName} <Hand className="w-4 h-4 text-brand" /></p>
        <h1 className="text-xl font-bold text-ink-900">Ready to crush your goals today?</h1>
      </div>

      {/* The two things a client opens this app to do. Where each one leads
          depends on what they already hold — see sessionTo / classTo. */}
      <div className="px-5 grid grid-cols-2 gap-3 mb-6">
        <PrimaryAction
          to={sessionTo}
          label="Book a session"
          hint={activePackage ? `with ${activePackage.coachName ?? 'your coach'}` : 'Find a coach'}
          icon={<CalendarIcon active size={22} />}
        />
        <PrimaryAction
          to={classTo}
          label="Book a class"
          hint={activeMembership ? `at ${activeMembership.gymName}` : 'Find a gym'}
          icon={<UsersIcon active size={22} />}
        />
      </div>

      {/* Upcoming sessions — shown directly on home so tapping My Schedule
          shows them immediately rather than requiring the user to navigate away */}
      <div className="px-5">
        <div className="flex items-center justify-between mb-3">
          <p className="font-bold text-ink-900">My Schedule</p>
          <Link to="/client/bookings"
            className="text-xs font-semibold text-brand">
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
                      {/* Slot's own flag first — sessionType alone labelled an
                          INDIVIDUAL session Online. Same rule as My Bookings. */}
                      {' · '}{(b.deliveryMode
                        ? b.deliveryMode === 'ONLINE'
                        : b.sessionType.includes('ONLINE')) ? 'Online' : 'In Person'}
                    </p>
                  </div>
                  <Badge tone={statusTone(b.status)}>{b.status}</Badge>
                </Card>
              )
            })}
            {upcoming.length > 3 && (
              <Link to="/client/bookings"
                className="text-xs text-center text-brand font-semibold block pt-1">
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
        title="Classes near you"
        subtitle="What's on across gyms this week."
        seeAllTo="/client/explore?tab=gyms&withClasses=1"
      >
        <SectionBody section={classesSection} skeleton={<RailSkeleton />}>
          {classesSection.data.map(c => (
            <ClassCard key={c.id} cls={c} />
          ))}
          {classesSection.data.length === 0 && <RailEmpty message="No classes scheduled yet." />}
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

/** A class is a time before it is a place, so the date leads and the gym
 *  follows — the opposite emphasis to a venue card. */
function ClassCard({ cls }: { cls: ClassScheduleResponse }) {
  const when = new Date(`${cls.classDate}T${String(cls.startTime).slice(0, 5)}`)
  const full = cls.availableSlots <= 0

  return (
    <Link
      to={cls.gymId ? `/client/gym/${cls.gymId}?panel=classes` : '/client/explore?tab=gyms'}
      className="w-[220px] shrink-0 snap-start block"
    >
      <div className="rounded-card bg-surface shadow-card p-3.5 h-full flex flex-col gap-1">
        <p className="text-[11px] font-semibold uppercase tracking-wide text-brand">
          {when.toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}
          {' · '}
          {when.toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' })}
        </p>
        <p className="font-semibold text-ink-900 text-sm leading-tight truncate">{cls.className}</p>
        {cls.gymName && <p className="text-xs text-ink-500 truncate">{cls.gymName}</p>}
        {cls.coachFullName && (
          <p className="text-xs text-ink-400 truncate">with {cls.coachFullName}</p>
        )}
        <p className={`text-xs font-medium mt-auto pt-1 ${full ? 'text-red-600' : 'text-ink-500'}`}>
          {full ? 'Full — join the waitlist' : `${cls.availableSlots} of ${cls.totalSlots} spots left`}
        </p>
      </div>
    </Link>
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
