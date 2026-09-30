import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Hand, QrCode } from 'lucide-react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { qrApi } from '../../api/qr'
import { isScannablePackage } from '../../lib/passes'
import { coachesApi } from '../../api/coaches'
import { gymsApi } from '../../api/gyms'
import { packagesApi } from '../../api/packages'
import { membershipsApi } from '../../api/memberships'
import { schedulesApi } from '../../api/schedules'
import { useSection } from '../../lib/useSection'
import { useCurrentLocation } from '../../lib/useCurrentLocation'
import { Card } from '../../components/Card'
import { StatusBadge } from '../../components/Badge'
import { EmptyState } from '../../components/EmptyState'
import { CalendarIcon, UsersIcon, ChevronRightIcon } from '../../components/Icons'
import { NotificationBell } from '../../components/NotificationBell'
import { FLLogo } from '../../components/Logo'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { SectionBody } from '../../components/SectionBody'
import { Rail } from '../../components/Rail'
import { VenueCard } from '../../components/VenueCard'
import { HomeBanners } from '../../components/HomeBanners'
import type {
  BookingResponse, CoachProfileResponse, GymResponse,
  ClientPackageResponse, ClientMembershipResponse, ClassScheduleResponse, MyQrResponse,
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
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user, profileId } = useAuth()
  const [upcoming, setUpcoming]   = useState<BookingResponse[]>([])

  /* The client's current position, when they share it: both discovery rails
     then come back nearest first, measured by the server from the gyms' and
     coaches' fixed pins. Without it the rails keep their usual order. */
  const location = useCurrentLocation()
  const near = location.point ? { ...location.point, sort: 'distance' as const } : null
  /* A position known to be on its way (permission already given) is worth a
     moment's skeleton rather than a fallback list that reorders itself; a
     pending promise keeps the section loading until it arrives. */
  const waitForLocation = () => new Promise<never>(() => {})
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
    t('client.home.packagesFailed'),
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

  /* The passes card shows only while My passes has something on it, by that
     screen's own rule: a live session or class code (the endpoint returns live
     ones only), an unexpired membership, or a package that can be scanned —
     those two passes are drawn on opening. A failed load just leaves the card
     out; Profile still has the row. */
  const passesSection = useSection(
    () => (user ? qrApi.mine(user.id) : null),
    [user?.id], [] as MyQrResponse[], t('client.passes.loadFailed'),
  )
  const hasPasses =
    passesSection.data.some(p => p.purpose !== 'MEMBERSHIP' && p.purpose !== 'PACKAGE')
    || entitlementsSection.data.memberships.some(m => new Date(m.expiresAt) > new Date())
    || entitlementsSection.data.packages.some(isScannablePackage)

  /* Discovery rails. Each loads on its own so a slow recommendation query never
     holds up the schedule, and a failing one costs only its own row. */
  const coachesSection = useSection(
    () => (!profileId ? null
      : !location.settled ? waitForLocation()
      : coachesApi.recommend({ clientProfileId: profileId, near })),
    [profileId, location.settled, location.pointKey], [] as CoachProfileResponse[], t('client.home.recommendationsFailed'),
  )
  const gymsSection = useSection(
    () => (!location.settled ? waitForLocation()
      : gymsApi.search({ near }).then(list => (near ? list : [...list].sort(byRating)).slice(0, 10))),
    [location.settled, location.pointKey], [] as GymResponse[], t('client.home.gymsFailed'),
  )
  const classesSection = useSection(
    () => schedulesApi.listUpcomingAcrossGyms(12),
    [], [] as ClassScheduleResponse[], t('client.home.classesFailed'),
  )

  useEffect(() => {
    if (!profileId) return
    // The coach's name comes on the booking: a coach FitLink has since
    // suspended has no profile to fetch, and the session still names them.
    bookingsApi.listForClient(profileId)
      .then((bookings) => {
        setUpcoming(bookings.filter(
          b => b.status === 'CONFIRMED' && new Date(b.scheduledStart) > new Date()
        ))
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
        <p className="text-sm text-ink-500 inline-flex items-center gap-1.5">{t('client.home.hey', { name: firstName })} <Hand className="w-4 h-4 text-brand" /></p>
        <h1 className="text-xl font-bold text-ink-900">{t('client.home.greeting')}</h1>
      </div>

      {/* Admin-managed promotions (Admin → Banners), client ones only. */}
      <HomeBanners className="mb-6" />

      {/* The two things a client opens this app to do. Where each one leads
          depends on what they already hold — see sessionTo / classTo. */}
      <div className="px-5 grid grid-cols-2 gap-3 mb-6">
        <PrimaryAction
          to={sessionTo}
          label={t('client.home.bookSession')}
          hint={activePackage ? t('client.home.withCoach', { name: activePackage.coachName ?? t('client.home.yourCoach') }) : t('client.home.findCoach')}
          icon={<CalendarIcon active size={22} />}
        />
        <PrimaryAction
          to={classTo}
          label={t('client.home.bookClass')}
          hint={activeMembership ? t('client.home.atGym', { name: activeMembership.gymName }) : t('client.home.findGym')}
          icon={<UsersIcon active size={22} />}
        />
      </div>

      {hasPasses && (
        <div className="px-5 mb-6">
          <Link to="/client/passes">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <QrCode className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1 min-w-0">
                <p className="font-semibold text-ink-900 text-sm">{t('client.home.passesTitle')}</p>
                <p className="text-xs text-ink-500">{t('client.home.passesHint')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>
        </div>
      )}

      {/* Upcoming sessions — shown directly on home so tapping My Schedule
          shows them immediately rather than requiring the user to navigate away */}
      <div className="px-5">
        <div className="flex items-center justify-between mb-3">
          <p className="font-bold text-ink-900">{t('client.home.mySchedule')}</p>
          <Link to="/client/bookings"
            className="text-xs font-semibold text-brand py-2 -my-2">
            {t('common.seeAll')}
          </Link>
        </div>

        {loading ? <SkeletonList rows={2} /> : upcoming.length === 0 ? (
          <EmptyState
            icon={<CalendarIcon active size={28} />}
            title={t('client.home.noSessions')}
            description={t('client.home.noSessionsHint')}
            action={{ label: t('client.home.findCoach'), to: '/client/explore' }} />
        ) : (
          <div className="space-y-2">
            {upcoming.slice(0, 3).map(b => {
              const coachName = b.coachFullName
              return (
                <Card key={b.id} className="flex justify-between items-start">
                  <div>
                    <p className="font-semibold text-ink-900 text-sm">
                      {fmt.date(b.scheduledStart, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                    </p>
                    <p className="text-xs text-ink-500">
                      {fmt.time(b.scheduledStart, {
                        hour: '2-digit', minute: '2-digit',
                      })}
                      {coachName ? ` · ${t('client.home.withCoach', { name: coachName })}` : ''}
                      {/* Slot's own flag first — sessionType alone labelled an
                          INDIVIDUAL session Online. Same rule as My Bookings. */}
                      {' · '}{(b.deliveryMode
                        ? b.deliveryMode === 'ONLINE'
                        : b.sessionType.includes('ONLINE')) ? t('deliveryMode.online') : t('deliveryMode.inPerson')}
                    </p>
                  </div>
                  <StatusBadge status={b.status} />
                </Card>
              )
            })}
            {upcoming.length > 3 && (
              <Link to="/client/bookings"
                className="text-xs text-center text-brand font-semibold block pt-1">
                {t('client.home.moreSessions', { count: upcoming.length - 3 })}
              </Link>
            )}
          </div>
        )}
      </div>

      {/* Discovery — the reason to open the app on a day with nothing booked. */}
      <Rail
        title={t('client.home.pickedTitle')}
        subtitle={t(near ? 'client.home.pickedSubtitleNear' : 'client.home.pickedSubtitle')}
        seeAllTo="/client/explore?tab=coaches"
      >
        <SectionBody section={coachesSection} skeleton={<RailSkeleton />}>
          {coachesSection.data.slice(0, 10).map(c => (
            <VenueCard
              key={c.id}
              to={`/client/coach/${c.id}`}
              name={c.fullName}
              image={c.photoImage}
              meta={c.specialtyNames.slice(0, 3).join(' · ') || t('client.home.personalTraining')}
              location={c.city}
              distance={c.distanceKm != null ? fmt.distance(c.distanceKm) : null}
              rating={c.averageRating}
              ratingCount={c.ratingCount}
              badge={c.offersOnline ? t('deliveryMode.online') : undefined}
            />
          ))}
          {coachesSection.data.length === 0 && <RailEmpty message={t('client.home.noCoaches')} />}
        </SectionBody>
      </Rail>

      <Rail
        title={t('client.home.classesTitle')}
        subtitle={t('client.home.classesSubtitle')}
        seeAllTo="/client/explore?tab=gyms&withClasses=1"
      >
        <SectionBody section={classesSection} skeleton={<RailSkeleton />}>
          {classesSection.data.map(c => (
            <ClassCard key={c.id} cls={c} />
          ))}
          {classesSection.data.length === 0 && <RailEmpty message={t('client.home.noClasses')} />}
        </SectionBody>
      </Rail>

      <Rail
        title={t(near ? 'client.home.gymsNearTitle' : 'client.home.gymsTitle')}
        subtitle={t(near ? 'client.home.gymsNearSubtitle' : 'client.home.gymsSubtitle')}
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
              distance={g.distanceKm != null ? fmt.distance(g.distanceKm) : null}
              rating={g.averageRating != null ? Number(g.averageRating) : null}
              ratingCount={g.ratingCount}
            />
          ))}
          {gymsSection.data.length === 0 && <RailEmpty message={t('client.home.noGyms')} />}
        </SectionBody>
      </Rail>
    </div>
  )
}

/** A class is a time before it is a place, so the date leads and the gym
 *  follows — the opposite emphasis to a venue card. */
function ClassCard({ cls }: { cls: ClassScheduleResponse }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const when = new Date(`${cls.classDate}T${String(cls.startTime).slice(0, 5)}`)
  const full = cls.availableSlots <= 0

  return (
    <Link
      to={cls.gymId ? `/client/gym/${cls.gymId}?panel=classes` : '/client/explore?tab=gyms'}
      className="w-[220px] shrink-0 snap-start block"
    >
      <div className="rounded-card bg-surface shadow-card p-3.5 h-full flex flex-col gap-1">
        <p className="text-[11px] font-semibold uppercase tracking-wide text-brand">
          {fmt.date(when, { weekday: 'short', month: 'short', day: 'numeric' })}
          {' · '}
          {fmt.time(when, { hour: '2-digit', minute: '2-digit' })}
        </p>
        <p className="font-semibold text-ink-900 text-sm leading-tight truncate">{cls.className}</p>
        {cls.gymName && <p className="text-xs text-ink-500 truncate">{cls.gymName}</p>}
        {cls.coachFullName && (
          <p className="text-xs text-ink-400 truncate">{t('client.home.withCoach', { name: cls.coachFullName })}</p>
        )}
        {/* Its coach was suspended and a new one is being found (owner,
            2026-09-20): it takes waitlist sign-ups, not registrations. */}
        {cls.needsNewCoach ? (
          <p className="text-xs font-medium mt-auto pt-1 text-amber-700">
            {t('client.classPay.coachBeingReplacedShort')}
          </p>
        ) : cls.attendedByMe ? (
          <p className="text-xs font-medium mt-auto pt-1 text-brand">{t('client.classAttended.label')}</p>
        ) : (
          <p className={`text-xs font-medium mt-auto pt-1 ${full ? 'text-red-600' : 'text-ink-500'}`}>
            {full ? t('client.home.classFull') : t('client.home.spotsLeft', { available: cls.availableSlots, total: cls.totalSlots })}
          </p>
        )}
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
