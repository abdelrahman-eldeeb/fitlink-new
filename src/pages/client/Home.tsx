import { useEffect, useMemo, useState } from 'react'
import { useFormat } from '../../lib/format'
import { Trans, useTranslation } from 'react-i18next'
import { ArrowRight, CalendarDays, Dumbbell, QrCode, User, Users } from 'lucide-react'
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
import { ChevronRightIcon } from '../../components/Icons'
import { NotificationBell } from '../../components/NotificationBell'
import { FLLogo } from '../../components/Logo'
import { Skeleton } from '../../components/Skeleton'
import { SectionBody } from '../../components/SectionBody'
import { Rail } from '../../components/Rail'
import { VenueCard } from '../../components/VenueCard'
import { VenueImage } from '../../components/VenueImage'
import type {
  BookingResponse, CoachProfileResponse, GymResponse,
  ClientPackageResponse, ClientMembershipResponse, ClassScheduleResponse, MyQrResponse,
} from '../../types'

/** Highest rated first; unrated gyms sink rather than sorting as zero-star. */
function byRating(a: GymResponse, b: GymResponse) {
  return (Number(b.averageRating ?? -1)) - (Number(a.averageRating ?? -1))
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
     those two passes are drawn on opening. Since 2026-10-02 this card is the
     only way to My passes (the Profile row is gone); a failed load leaves it
     out until the next visit. */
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

  /* Classes carry no picture of their own; the gym's cover stands in when
     that gym is already in the gyms rail. */
  const gymById = useMemo(
    () => new Map(gymsSection.data.map(g => [g.id, g])),
    [gymsSection.data],
  )

  return (
    <div className="pb-6">
      {/* Top bar */}
      <div className="flex items-center justify-between px-5 pt-6">
        <FLLogo size={40} />
        <NotificationBell />
      </div>

      {/* Greeting + the week */}
      <div className="px-5 mt-4">
        <p className="text-body text-ink-500">
          {t('client.home.hey', { name: firstName })}
        </p>
        <div className="flex items-center justify-between gap-3 mt-0.5">
          <h1 className="text-display text-ink-900">
            {t('client.home.weekTitle')}
          </h1>
          <Link
            to="/client/bookings"
            className="shrink-0 inline-flex items-center h-8 px-3 rounded-full bg-surface-tint-1
                       text-xs font-semibold text-brand"
          >
            {t('common.seeAll')}
          </Link>
        </div>
        <p className="text-sm text-ink-500 mt-0.5">{t('client.home.weekSubtitle')}</p>
        <WeekStrip upcoming={upcoming} loading={loading} />
      </div>

      {/* The next confirmed session, led by the coach (owner, 2026-10-03): the
          coach's photo when they have one, else the same card in type only. */}
      <NextSession upcoming={upcoming} />

      {/* Shown only while My passes has something on it — see hasPasses. */}
      {hasPasses && (
        <div className="px-5 mt-5">
          <Link
            to="/client/passes"
            className="flex items-center gap-3 rounded-2xl border border-ink-100 bg-surface px-3.5 py-3
                       active:scale-[0.99] transition-transform"
          >
            <span className="w-11 h-11 rounded-full bg-surface-tint-1 flex items-center justify-center shrink-0">
              <QrCode className="w-5 h-5 text-brand" />
            </span>
            <span className="flex-1 min-w-0">
              <span className="block font-semibold text-ink-900 text-sm">{t('client.home.passesTitle')}</span>
              <span className="block text-xs text-ink-500 leading-snug">{t('client.home.passesHint')}</span>
            </span>
            <ChevronRightIcon />
          </Link>
        </div>
      )}

      <HeroBanner />

      {/* What a client opens the app to find. Where each leads depends on what
          they already hold — see sessionTo / classTo. */}
      <section className="mt-10 px-5">
        <h2 className="text-h2 text-ink-900">{t('client.home.lookingFor')}</h2>
        {/* Rows with dividers (owner, 2026-10-03), not three icon tiles. */}
        <div className="mt-1 divide-y divide-ink-100">
          <LookingForItem
            to={sessionTo}
            icon={<User className="w-5 h-5" strokeWidth={1.75} />}
            label={t('client.home.look.coach')}
            hint={activePackage
              ? t('client.home.withCoach', { name: activePackage.coachName ?? t('client.home.yourCoach') })
              : t('client.home.look.coachHint')}
          />
          <LookingForItem
            to={classTo}
            icon={<Users className="w-5 h-5" strokeWidth={1.75} />}
            label={t('client.home.look.class')}
            hint={activeMembership
              ? t('client.home.atGym', { name: activeMembership.gymName })
              : t('client.home.look.classHint')}
          />
          <LookingForItem
            to="/client/explore?tab=gyms"
            icon={<Dumbbell className="w-5 h-5" strokeWidth={1.75} />}
            label={t('client.home.look.gym')}
            hint={t('client.home.look.gymHint')}
          />
        </div>
      </section>

      {/* Discovery — the reason to open the app on a day with nothing booked. */}
      <Rail
        title={t('client.home.pickedTitle')}
        subtitle={t(near ? 'client.home.pickedSubtitleNear' : 'client.home.pickedSubtitle')}
        seeAllTo="/client/explore?tab=coaches"
      >
        <SectionBody section={coachesSection} skeleton={<RailSkeleton width={168} aspect="4 / 3" />}>
          {coachesSection.data.slice(0, 10).map(c => (
            <VenueCard
              key={c.id}
              to={`/client/coach/${c.id}`}
              name={c.fullName}
              image={c.photoImage}
              meta={c.specialtyNames[0] || t('client.home.personalTraining')}
              location={c.city}
              distance={c.distanceKm != null ? fmt.distance(c.distanceKm) : null}
              rating={c.averageRating}
              ratingCount={c.ratingCount}
              badge={c.offersOnline ? t('deliveryMode.online') : undefined}
              badgeLive
              fallbackIcon={<User className="w-10 h-10" strokeWidth={1.25} />}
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
        <SectionBody section={classesSection} skeleton={<RailSkeleton width={184} aspect="4 / 3" />}>
          {classesSection.data.map(c => (
            <ClassCard key={c.id} cls={c} gym={c.gymId != null ? gymById.get(c.gymId) : undefined} />
          ))}
          {classesSection.data.length === 0 && <RailEmpty message={t('client.home.noClasses')} />}
        </SectionBody>
      </Rail>

      <Rail
        title={t(near ? 'client.home.gymsNearTitle' : 'client.home.gymsTitle')}
        subtitle={t(near ? 'client.home.gymsNearSubtitle' : 'client.home.gymsSubtitle')}
        seeAllTo="/client/explore?tab=gyms"
      >
        <SectionBody section={gymsSection} skeleton={<RailSkeleton width={272} aspect="16 / 9" />}>
          {gymsSection.data.map(g => (
            <VenueCard
              key={g.id}
              variant="overlay"
              to={`/client/gym/${g.id}`}
              name={g.businessName}
              image={g.coverImage}
              location={g.area ?? g.city}
              distance={g.distanceKm != null ? fmt.distance(g.distanceKm) : null}
              rating={g.averageRating != null ? Number(g.averageRating) : null}
              ratingCount={g.ratingCount}
              fallbackIcon={<Dumbbell className="w-10 h-10" strokeWidth={1.25} />}
            />
          ))}
          {gymsSection.data.length === 0 && <RailEmpty message={t('client.home.noGyms')} />}
        </SectionBody>
      </Rail>
    </div>
  )
}

/** Monday of the week `d` falls in, at local midnight. */
function startOfWeek(d: Date): Date {
  const day = new Date(d.getFullYear(), d.getMonth(), d.getDate())
  day.setDate(day.getDate() - ((day.getDay() + 6) % 7))
  return day
}

const dayKey = (d: Date) => `${d.getFullYear()}-${d.getMonth()}-${d.getDate()}`

/**
 * This week, Monday to Sunday: a dot under each day with a confirmed session,
 * today picked to start with, and the picked day's sessions beside it. Same
 * data as before — the client's upcoming confirmed bookings.
 */
function WeekStrip({ upcoming, loading }: { upcoming: BookingResponse[]; loading: boolean }) {
  const { t, i18n } = useTranslation()
  // Arabic's short weekday is the whole word, too wide for seven columns.
  const weekday = i18n.language.startsWith('ar') ? 'narrow' : 'short'
  const fmt = useFormat()
  const today = new Date()
  const days = useMemo(() => {
    const monday = startOfWeek(new Date())
    return Array.from({ length: 7 }, (_, i) => {
      const d = new Date(monday)
      d.setDate(monday.getDate() + i)
      return d
    })
  }, [])
  const [picked, setPicked] = useState(() => days.findIndex(d => dayKey(d) === dayKey(today)))

  const byDay = useMemo(() => {
    const map = new Map<string, BookingResponse[]>()
    for (const b of [...upcoming].sort((x, y) => x.scheduledStart.localeCompare(y.scheduledStart))) {
      const k = dayKey(new Date(b.scheduledStart))
      map.set(k, [...(map.get(k) ?? []), b])
    }
    return map
  }, [upcoming])

  const pickedDay = days[picked] ?? today
  const onPicked = byDay.get(dayKey(pickedDay)) ?? []
  const next = [...upcoming].sort((x, y) => x.scheduledStart.localeCompare(y.scheduledStart))[0]
  const todayKey = dayKey(today)

  return (
    <div className="mt-4 flex items-stretch gap-3">
      <div className="flex-1 min-w-0 grid grid-cols-7" role="tablist" aria-label={t('client.home.weekTitle')}>
        {days.map((d, i) => {
          const k = dayKey(d)
          const selected = i === picked
          const isPast = k !== todayKey && d < today
          return (
            <button
              key={k}
              role="tab"
              aria-selected={selected}
              onClick={() => setPicked(i)}
              className="flex flex-col items-center py-1"
            >
              <span className={`text-[11px] text-ink-500 ${isPast ? 'opacity-60' : ''}`}>
                {fmt.date(d, { weekday })}
              </span>
              <span
                className={`mt-1 w-8 h-8 rounded-full flex items-center justify-center text-sm tabular-nums ${
                  selected ? 'bg-brand-fill text-on-fill font-bold'
                    : isPast ? 'text-ink-500 opacity-60' : 'text-ink-900 font-medium'
                }`}
              >
                {fmt.date(d, { day: 'numeric' })}
              </span>
              <span
                className={`mt-1 w-1 h-1 rounded-full ${byDay.has(k) ? 'bg-brand' : 'bg-transparent'}`}
                aria-hidden
              />
            </button>
          )
        })}
      </div>

      <Link
        to="/client/bookings"
        className="w-[40%] shrink-0 flex items-start gap-2 border-s border-ink-100 ps-2.5 py-1"
      >
        <span className="w-9 h-9 rounded-full bg-surface-tint-1 flex items-center justify-center shrink-0">
          <CalendarDays className="w-[18px] h-[18px] text-brand" strokeWidth={1.75} />
        </span>
        <span className="min-w-0 flex-1">
          {loading ? (
            <>
              <Skeleton className="h-3.5 w-4/5 rounded-full mt-1" />
              <Skeleton className="h-3 w-3/5 rounded-full mt-1.5" />
            </>
          ) : onPicked.length > 0 ? (
            <>
              <span className="block text-sm font-semibold text-ink-900 truncate">
                {fmt.time(onPicked[0].scheduledStart, { hour: 'numeric', minute: '2-digit' })}
              </span>
              <span className="block text-xs text-ink-500 line-clamp-2">
                {onPicked[0].coachFullName
                  ? t('client.home.withCoach', { name: onPicked[0].coachFullName })
                  : t('client.home.personalTraining')}
                {onPicked.length > 1 ? ` · ${t('client.home.moreOnDay', { count: onPicked.length - 1 })}` : ''}
              </span>
            </>
          ) : (
            <>
              <span className="block text-[13px] font-semibold text-ink-900 leading-tight">
                {t('client.home.noSessionsDay')}
              </span>
              <span className="block text-xs text-ink-500 mt-0.5 line-clamp-3">
                {next
                  ? t('client.home.nextSession', {
                      when: `${fmt.date(next.scheduledStart, { weekday: 'short', day: 'numeric', month: 'short' })} · ${fmt.time(next.scheduledStart, { hour: 'numeric', minute: '2-digit' })}`,
                    })
                  : t('client.home.noSessionsDayHint')}
              </span>
            </>
          )}
        </span>
      </Link>
    </div>
  )
}

/**
 * The discovery banner: a photograph with the brand line set over its dark
 * side. It replaces the admin banner carousel on the client home (owner,
 * 2026-10-01); coach and gym homes keep theirs.
 */
function HeroBanner() {
  const { t } = useTranslation()
  return (
    <Link
      to="/client/explore"
      className="relative block mx-5 mt-10 h-[208px] overflow-hidden rounded-sheet bg-hero-panel
                 active:scale-[0.99] transition-transform"
    >
      <img
        src="/img/home-hero.jpg"
        alt=""
        className="absolute inset-y-0 end-0 h-full w-[70%] object-cover"
      />
      {/* Fades the photo into the panel the words sit on (mirrored in Arabic). */}
      <div
        className="absolute inset-0 bg-gradient-to-r rtl:bg-gradient-to-l
                   from-hero-panel from-[30%] via-[color-mix(in_srgb,var(--color-hero-panel)_70%,transparent)] via-[48%] to-transparent"
      />
      <div className="relative h-full w-[64%] flex flex-col justify-center ps-5 pe-2">
        <h2 className="text-[28px] leading-[1.05] font-bold tracking-tight rtl:tracking-normal rtl:leading-[1.25] text-white">
          <Trans i18nKey="client.home.hero.title" components={{ 1: <span className="text-teal-300" /> }} />
        </h2>
        <p className="mt-2 text-[13px] leading-snug text-white/85">{t('client.home.hero.body')}</p>
        <span
          className="mt-3 self-start inline-flex items-center gap-1.5 h-10 px-4 rounded-full
                     bg-teal-300 text-on-light text-sm font-semibold"
        >
          {t('client.home.hero.cta')}
          <ArrowRight className="w-4 h-4 rtl-mirror" aria-hidden />
        </span>
      </div>
    </Link>
  )
}

function LookingForItem({ to, icon, label, hint }: {
  to: string; icon: React.ReactNode; label: string; hint: string
}) {
  return (
    <Link to={to} className="flex items-center gap-3 py-3.5 active:opacity-70 transition-opacity">
      <span className="w-10 h-10 shrink-0 rounded-2xl bg-surface-tint-1 text-brand flex items-center justify-center" aria-hidden>
        {icon}
      </span>
      <span className="flex-1 min-w-0">
        <span className="block font-semibold text-ink-900 text-[15px] leading-tight">{label}</span>
        <span className="block text-xs text-ink-500 mt-0.5 truncate">{hint}</span>
      </span>
      <ChevronRightIcon />
    </Link>
  )
}

/**
 * The next confirmed session as a card: coach photo (from the booking, when the
 * coach has uploaded one) under a bottom scrim, the coach's name and
 * specialties, when, and the way to the booking. With no photo the same card
 * sits on the dark hero panel. Nothing upcoming: no card.
 */
function NextSession({ upcoming }: { upcoming: BookingResponse[] }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const next = [...upcoming].sort((x, y) => x.scheduledStart.localeCompare(y.scheduledStart))[0]
  if (!next) return null
  const when = new Date(next.scheduledStart)
  const day = relativeDay(when, t, fmt.date(when, { weekday: 'long', day: 'numeric', month: 'short' }))
  const specialties = (next.coachSpecialtyNames ?? []).slice(0, 2).join(' · ')
  return (
    <section className="px-5 mt-8" aria-labelledby="next-session-h">
      <h2 id="next-session-h" className="text-overline uppercase rtl:tracking-normal text-ink-500 mb-2">
        {t('client.home.nextSessionTitle')}
      </h2>
      <Link to="/client/bookings" className="block rounded-sheet overflow-hidden active:scale-[0.99] transition-transform">
        <div className="relative w-full bg-hero-panel" style={{ aspectRatio: next.coachPhotoUrl ? '4 / 3' : undefined }}>
          {next.coachPhotoUrl && (
            <img src={next.coachPhotoUrl} alt="" className="absolute inset-0 w-full h-full object-cover" />
          )}
          {next.coachPhotoUrl && (
            <div aria-hidden className="absolute inset-0 bg-gradient-to-t from-black/80 via-black/25 to-transparent" />
          )}
          <div className={`${next.coachPhotoUrl ? 'absolute inset-x-0 bottom-0' : 'relative'} p-5 text-white`}>
            <p className="text-h2 text-white truncate">
              {next.coachFullName ?? t('client.home.personalTraining')}
            </p>
            {specialties && <p className="text-sm text-white/80 mt-0.5 truncate">{specialties}</p>}
            <div className="mt-4 flex items-end justify-between gap-3">
              <p className="min-w-0">
                <span className="block text-caption text-white/75">{day}</span>
                <span className="block text-num-m text-white tabular-nums">
                  <bdi>{fmt.time(when, { hour: 'numeric', minute: '2-digit' })}</bdi>
                </span>
              </p>
              <span className="shrink-0 inline-flex items-center gap-1.5 h-10 px-4 rounded-pill bg-brand-fill text-on-fill text-sm font-semibold">
                {t('client.home.viewSession')}
                <ArrowRight className="w-4 h-4 rtl-mirror" aria-hidden />
              </span>
            </div>
          </div>
        </div>
      </Link>
    </section>
  )
}

/** "Today" / "Tomorrow" / "Fri" — how far off a class is matters more than its date. */
function relativeDay(when: Date, t: (k: string) => string, weekday: string): string {
  const today = new Date()
  const tomorrow = new Date(today.getFullYear(), today.getMonth(), today.getDate() + 1)
  if (dayKey(when) === dayKey(today)) return t('client.home.today')
  if (dayKey(when) === dayKey(tomorrow)) return t('client.home.tomorrow')
  return weekday
}

/** A class is a time before it is a place, so the photo carries its name and
 *  time; the gym and seats follow. Classes have no photo of their own, so the
 *  gym's cover stands in when the gym is known. */
function ClassCard({ cls, gym }: { cls: ClassScheduleResponse; gym?: GymResponse }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const when = new Date(`${cls.classDate}T${String(cls.startTime).slice(0, 5)}`)
  const full = cls.availableSlots <= 0
  const day = relativeDay(when, t, fmt.date(when, { weekday: 'short' }))
  const distance = gym?.distanceKm != null ? fmt.distance(gym.distanceKm) : null

  return (
    <Link
      to={cls.gymId ? `/client/gym/${cls.gymId}?panel=classes` : '/client/explore?tab=gyms'}
      className="w-[184px] shrink-0 snap-start block group"
    >
      <VenueImage
        name={cls.className}
        image={gym?.coverImage}
        aspect="4/3"
        rounded="rounded-panel"
        fallbackIcon={<Users className="w-10 h-10" strokeWidth={1.25} />}
        className="transition-transform duration-200 group-active:scale-[0.98]"
      >
        <div className="absolute inset-x-0 bottom-0 h-3/4 bg-gradient-to-t from-black/75 to-transparent" />
        <div className="absolute inset-x-0 bottom-0 p-3">
          <p className="font-bold text-white text-[15px] leading-tight truncate">{cls.className}</p>
          <p className="text-xs text-white/90 mt-0.5 truncate">
            {day} · {fmt.time(when, { hour: 'numeric', minute: '2-digit' })}
          </p>
          {cls.gymName && (
            <p className="text-xs text-white/80 truncate">
              {cls.gymName}{distance ? ` · ${distance}` : ''}
            </p>
          )}
        </div>
      </VenueImage>
      {/* Its coach was suspended and a new one is being found (owner,
          2026-09-20): it takes waitlist sign-ups, not registrations. */}
      {cls.needsNewCoach ? (
        <p className="text-xs font-medium mt-1.5 px-0.5 text-amber-700 truncate">
          {t('client.classPay.coachBeingReplacedShort')}
        </p>
      ) : cls.attendedByMe ? (
        <p className="text-xs font-medium mt-1.5 px-0.5 text-success truncate">{t('client.classAttended.label')}</p>
      ) : (
        <p className={`text-xs font-medium mt-1.5 px-0.5 truncate ${full ? 'text-red-600' : 'text-ink-500'}`}>
          {full ? t('client.home.classFull') : t('client.home.spotsLeft', { available: cls.availableSlots, total: cls.totalSlots })}
        </p>
      )}
    </Link>
  )
}

/** Rail-shaped placeholder — same card footprint, so nothing shifts on load. */
function RailSkeleton({ width, aspect }: { width: number; aspect: string }) {
  return (
    <>
      {[0, 1].map(i => (
        <div key={i} className="shrink-0" style={{ width }}>
          <Skeleton className="w-full rounded-panel" style={{ aspectRatio: aspect }} />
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
