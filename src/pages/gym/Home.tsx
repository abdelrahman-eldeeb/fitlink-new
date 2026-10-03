import { useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { CalendarPlus, ChevronRight, Plus, QrCode } from 'lucide-react'
import { NotificationBell } from '../../components/NotificationBell'
import { FLLogo } from '../../components/Logo'
import { HomeBanners } from '../../components/HomeBanners'
import { useAuth } from '../../context/AuthContext'
import { useSection } from '../../lib/useSection'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import { membershipsApi } from '../../api/memberships'
import { StatusBadge } from '../../components/Badge'
import { SectionBody } from '../../components/SectionBody'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { Segmented } from '../../components/Segmented'
import { VenueImage } from '../../components/VenueImage'
import {
  DONUT_COLORS, PeriodSelect, RevenueDonut, Sheet, TodayStat, compact,
} from '../../components/CoachUI'
import type {
  ClassScheduleResponse,
  GymAttendanceChurnResponse,
  GymMembershipPurchaseResponse,
  GymResponse,
  GymRevenueResponse,
  MembershipTierResponse,
  ReportPeriod,
} from '../../types'

/**
 * The gym dashboard (2026-10-03 redesign, same design language as the coach
 * Home): who the gym is, the scan action, today at a glance, then revenue,
 * attendance, classes and memberships — each a section of rows and inline
 * figures rather than a card.
 *
 * Revenue shows the total and the ring; the parts are one tap away, the same
 * rule as the coach dashboard. There is no "vs last month" figure: the API has
 * no previous-period number, and an invented one would mislead.
 */
export function GymHome() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [revenuePeriod, setRevenuePeriod] = useState<ReportPeriod>('MONTH')
  const [attendancePeriod, setAttendancePeriod] = useState<ReportPeriod>('MONTH')
  const [revenueOpen, setRevenueOpen] = useState(false)

  const gymSection = useSection(
    () => (profileId ? gymsApi.getById(profileId) : null),
    [profileId], null as GymResponse | null, t('gym.home.gymFailed'),
  )
  const revenueSection = useSection(
    () => (profileId ? gymsApi.getRevenue(profileId, revenuePeriod) : null),
    [profileId, revenuePeriod], null as GymRevenueResponse | null, t('coach.home.revenueFailed'),
  )
  // Today's figure for the overview strip, independent of the period picked below.
  const todaySection = useSection(
    () => (profileId ? gymsApi.getRevenue(profileId, 'DAY') : null),
    [profileId], null as GymRevenueResponse | null, t('coach.home.revenueFailed'),
  )
  const attendanceSection = useSection(
    () => (profileId ? gymsApi.getAttendanceChurn(profileId, attendancePeriod) : null),
    [profileId, attendancePeriod],
    null as GymAttendanceChurnResponse | null, t('gym.attendance.loadFailed'),
  )
  const classesSection = useSection(
    () => (profileId ? schedulesApi.listUpcoming(profileId) : null),
    [profileId], [] as ClassScheduleResponse[], t('coach.myClasses.loadFailed'),
  )
  const membershipsSection = useSection(
    () => {
      if (!profileId) return null
      return Promise.all([
        membershipsApi.listForGym(profileId),
        membershipsApi.listPurchasesForGym(profileId),
      ]).then(([tiers, purchases]) => ({ tiers, purchases }))
    },
    [profileId],
    { tiers: [] as MembershipTierResponse[], purchases: [] as GymMembershipPurchaseResponse[] },
    t('gym.home.membershipsFailed'),
  )

  const gym = gymSection.data
  const revenue = revenueSection.data
  const attendance = attendanceSection.data
  // A deactivated class isn't upcoming as far as the gym is concerned.
  const upcomingClasses = classesSection.data.filter(c => c.isActive !== false)
  const today = new Date().toDateString()
  const classesToday = upcomingClasses.filter(c => new Date(`${c.classDate}T00:00`).toDateString() === today)
  const { tiers, purchases } = membershipsSection.data
  const activeTiers = tiers.filter(t => t.isActive)
  const activeMemberships = purchases.filter(p => new Date(p.expiresAt).getTime() > Date.now())

  if (gymSection.loading) return <div className="px-5 pt-6"><SkeletonList rows={3} /></div>

  return (
    <div className="pb-6">
      {/* Same top bar the client's and coach's Home have. */}
      <div className="flex items-center justify-between px-5 pt-6">
        <FLLogo size={30} />
        <NotificationBell />
      </div>

      {/* Identity — the gym as clients see it; the line opens its profile. */}
      {gym && (
        <Link to="/gym/profile" className="mx-5 mt-5 flex items-center gap-3.5 active:opacity-70 transition-opacity">
          <VenueImage name={gym.businessName} image={gym.coverImage} aspect="1/1" rounded="rounded-2xl"
            className="w-14 h-14 shrink-0" />
          <span className="flex-1 min-w-0">
            <span className="block text-xl font-bold text-ink-900 leading-tight line-clamp-2 break-words">{gym.businessName}</span>
            <span className="mt-1 block"><StatusBadge status={gym.approvalStatus} /></span>
          </span>
          <ChevronRight className="w-4 h-4 text-ink-400 rtl-mirror shrink-0" aria-hidden />
        </Link>
      )}

      {gym && gym.approvalStatus !== 'APPROVED' && (
        <div className="mx-5 mt-4 border-s-[3px] border-amber-500 ps-3 py-1">
          <p className="text-sm font-semibold text-amber-700">{t('coach.home.awaitingApproval')}</p>
          <p className="text-xs text-ink-500 mt-0.5">{t('gym.home.approvalHint')}</p>
        </div>
      )}

      {/* The desk's main job, one tap from Home — the one filled surface. */}
      <div className="px-5 mt-5">
        <Link to="/gym/scan"
          className="flex items-center gap-4 rounded-[20px] bg-brand-fill text-on-fill px-4 py-4 active:opacity-90 transition-opacity">
          <span className="w-12 h-12 rounded-2xl bg-white/15 flex items-center justify-center shrink-0" aria-hidden>
            <QrCode className="w-6 h-6" />
          </span>
          <span className="flex-1 min-w-0">
            <span className="block font-bold text-[15px]">{t('scanner.homeTitle')}</span>
            <span className="block text-xs opacity-85 mt-0.5">{t('scanner.homeHint')}</span>
          </span>
          <ChevronRight className="w-5 h-5 opacity-85 rtl-mirror" aria-hidden />
        </Link>
      </div>

      {/* Admin-managed promotions (Admin → Banners), gym ones only. */}
      <HomeBanners className="mt-4" />

      {/* Today — three numbers on the page, not in boxes. */}
      <section className="px-5 mt-7" aria-labelledby="today-h">
        <div className="flex items-baseline justify-between">
          <h2 id="today-h" className="text-[17px] font-bold text-ink-900">{t('coach.home.todaysOverview')}</h2>
          <p className="text-xs font-medium text-ink-500">{fmt.date(new Date(), { weekday: 'short', day: 'numeric', month: 'short' })}</p>
        </div>
        <dl className="mt-3 grid grid-cols-3 divide-x divide-ink-100 rtl:divide-x-reverse">
          <TodayStat label={t('gym.home.stat.classes')} loading={classesSection.loading}
            value={String(classesToday.length)} />
          <TodayStat label={t('gym.home.stat.members')} loading={membershipsSection.loading}
            value={String(activeMemberships.length)} />
          <TodayStat label={t('coach.home.stat.revenue')} loading={todaySection.loading}
            value={todaySection.data ? fmt.egpWhole(Number(todaySection.data.totalRevenue)) : '—'} small />
        </dl>
      </section>

      {/* Revenue — the total and the ring. The breakdown is behind a tap. */}
      <section className="px-5 mt-8" aria-labelledby="revenue-h">
        <div className="flex items-center justify-between">
          <h2 id="revenue-h" className="text-[17px] font-bold text-ink-900">{t('nav.revenue')}</h2>
          <PeriodSelect value={revenuePeriod} onChange={setRevenuePeriod} />
        </div>
        <SectionBody section={revenueSection} skeleton={<Skeleton className="mt-4 h-[116px] w-full rounded-[20px]" />}>
          {revenue && (
            <button type="button" onClick={() => setRevenueOpen(true)}
              aria-label={t('coach.revenue.open')}
              className="mt-3 w-full flex items-center gap-4 text-start active:opacity-80 transition-opacity">
              <div className="flex-1 min-w-0">
                <p className="text-xs font-medium text-ink-500">{t(`period.label.${revenuePeriod}`)}</p>
                <p className="text-[26px] leading-tight font-bold tracking-tight text-ink-900 tabular-nums mt-0.5 break-words">
                  <bdi>{fmt.egp(Number(revenue.totalRevenue))}</bdi>
                </p>
                <p className="mt-2 inline-flex items-center gap-1 text-xs font-semibold text-brand">
                  {t('coach.revenue.breakdownCta')} <ChevronRight className="w-3.5 h-3.5 rtl-mirror" aria-hidden />
                </p>
              </div>
              <RevenueDonut size={116} stroke={13} segments={gymRevenueParts(revenue).map(p => p.amount)}>
                <span className="text-[10px] font-semibold text-ink-500 uppercase tracking-wide">EGP</span>
                <span className="text-lg font-bold text-ink-900 tabular-nums leading-tight">
                  {compact(Number(revenue.totalRevenue))}
                </span>
              </RevenueDonut>
            </button>
          )}
        </SectionBody>
      </section>

      {/* Attendance — two figures and the top class, then the full page. */}
      <section className="px-5 mt-8" aria-labelledby="attendance-h">
        <div className="flex items-center justify-between">
          <h2 id="attendance-h" className="text-[17px] font-bold text-ink-900">{t('gym.attendance.title')}</h2>
          <PeriodSelect value={attendancePeriod} onChange={setAttendancePeriod} />
        </div>
        <SectionBody section={attendanceSection} skeleton={<Skeleton className="mt-4 h-16 w-full rounded-2xl" />}>
          {attendance && (
            <>
              {/* Class attendance only (owner, 2026-10-03) — retention lives
                  on the Attendance page behind "View attendance". */}
              <dl className="mt-3 flex items-end justify-between gap-3">
                <TodayStat label={t('gym.home.classAttendance')} loading={false}
                  value={`${attendance.classAttendanceRatePercent}%`} />
                {attendance.classPlacesBooked > 0 && (
                  <p className="text-xs text-ink-500 text-end pb-0.5">
                    {t('gym.home.placesAttended', {
                      attended: attendance.classPlacesAttended, booked: attendance.classPlacesBooked,
                    })}
                  </p>
                )}
              </dl>
              {attendance.mostPopularClasses.length > 0 && (
                <div className="mt-4 flex items-center justify-between gap-3 py-3 border-y border-ink-100">
                  <p className="text-sm text-ink-900 min-w-0 truncate">
                    <span className="text-xs font-semibold text-ink-500 me-2">{t('gym.home.topClass')}</span>
                    {attendance.mostPopularClasses[0].className}
                  </p>
                  <span className="text-sm font-semibold text-brand shrink-0">
                    {t('gym.home.signups', { count: attendance.mostPopularClasses[0].registrationCount })}
                  </span>
                </div>
              )}
              <SectionLink to="/gym/attendance">{t('gym.home.viewAttendance')}</SectionLink>
            </>
          )}
        </SectionBody>
      </section>

      {/* Classes — the next few as an agenda, or the way to create the first. */}
      <section className="px-5 mt-8" aria-labelledby="classes-h">
        <div className="flex items-baseline justify-between">
          <h2 id="classes-h" className="text-[17px] font-bold text-ink-900">{t('nav.classes')}</h2>
          {upcomingClasses.length > 0 && (
            <Link to="/gym/classes" className="text-xs font-semibold text-brand">{t('gym.home.viewAllClasses')}</Link>
          )}
        </div>
        <SectionBody section={classesSection} rows={2}>
          {upcomingClasses.length === 0 ? (
            <div className="mt-3 rounded-[20px] bg-ink-100 px-5 py-5">
              <p className="font-bold text-ink-900">{t('coach.myClasses.empty.upcoming')}</p>
              <p className="text-sm text-ink-500 mt-0.5">{t('gym.home.noClassesHint')}</p>
              <Link to="/gym/classes" className="mt-3 inline-flex items-center gap-1.5 text-sm font-semibold text-brand">
                <CalendarPlus className="w-4 h-4" aria-hidden /> {t('gym.attendance.scheduleClass')}
              </Link>
            </div>
          ) : (
            <ol className="mt-2 divide-y divide-ink-100">
              {upcomingClasses.slice(0, 3).map(c => (
                <li key={c.id}>
                  <Link to="/gym/classes" className="flex items-center gap-4 py-3 active:opacity-70">
                    <span className="w-[68px] shrink-0">
                      <span className="block text-sm font-bold text-ink-900 tabular-nums">{c.startTime.slice(0, 5)}</span>
                      <span className="block text-[11px] text-ink-500">
                        {fmt.date(`${c.classDate}T00:00`, { weekday: 'short', day: 'numeric', month: 'short' })}
                      </span>
                    </span>
                    <span className="flex-1 min-w-0">
                      <span className="block text-sm font-semibold text-ink-900 truncate">{c.className}</span>
                      <span className="block text-xs text-ink-500 tabular-nums">
                        {t('gym.home.classFull', { taken: c.totalSlots - c.availableSlots, total: c.totalSlots })}
                      </span>
                    </span>
                    <ChevronRight className="w-4 h-4 text-ink-300 rtl-mirror" aria-hidden />
                  </Link>
                </li>
              ))}
            </ol>
          )}
        </SectionBody>
      </section>

      {/* Memberships — tiers are what a gym creates; purchases are the result,
          so the empty state points at the tier, not the sale. */}
      <section className="px-5 mt-8" aria-labelledby="members-h">
        <div className="flex items-baseline justify-between">
          <h2 id="members-h" className="text-[17px] font-bold text-ink-900">{t('gym.home.memberships')}</h2>
          {tiers.length > 0 && (
            <Link to="/gym/memberships?tab=tiers&new=1" className="text-xs font-semibold text-brand inline-flex items-center gap-1">
              <Plus className="w-3.5 h-3.5" aria-hidden /> {t('gym.memberships.newTier')}
            </Link>
          )}
        </div>
        <SectionBody section={membershipsSection} rows={2}>
          {/* "No tiers" and "every tier deactivated" are different problems:
              one needs a first tier, the other needs one put back on sale. */}
          {tiers.length === 0 ? (
            <div className="mt-3 rounded-[20px] bg-ink-100 px-5 py-5">
              <p className="font-bold text-ink-900">{t('gym.memberships.noTiers')}</p>
              <p className="text-sm text-ink-500 mt-0.5">{t('gym.home.noTiersHint')}</p>
              <Link to="/gym/memberships?tab=tiers&new=1" className="mt-3 inline-flex items-center gap-1.5 text-sm font-semibold text-brand">
                <Plus className="w-4 h-4" aria-hidden /> {t('gym.memberships.newTier')}
              </Link>
            </div>
          ) : (
            <>
              <dl className="mt-3 grid grid-cols-2 divide-x divide-ink-100 rtl:divide-x-reverse">
                <TodayStat label={t('gym.home.activeMembers')} loading={false} value={String(activeMemberships.length)} />
                <TodayStat label={t('gym.home.tiersOnSale')} loading={false} value={String(activeTiers.length)} />
              </dl>
              {activeTiers.length === 0 && (
                <p className="mt-4 border-s-[3px] border-amber-500 ps-3 py-1 text-xs text-amber-700">
                  {t('gym.home.allTiersOff')}
                </p>
              )}
              <ul className="mt-3 divide-y divide-ink-100 border-t border-ink-100">
                {/* `tier`, not `t` — the loop variable used to shadow the translator. */}
                {tiers.slice(0, 3).map(tier => (
                  <li key={tier.id}>
                    <Link to="/gym/memberships?tab=tiers" className="flex items-center gap-3 py-3 active:opacity-70">
                      <span className="flex-1 min-w-0">
                        <span className="block text-sm font-semibold text-ink-900 truncate">{tier.name}</span>
                        {!tier.isActive && <span className="block text-[11px] text-ink-500">{t('gym.home.offSale')}</span>}
                      </span>
                      <span className="text-xs text-ink-500 tabular-nums shrink-0">
                        {fmt.egpWhole(Math.round(Number(tier.price)))} · {t('gym.home.days', { count: tier.durationDays })}
                      </span>
                      <ChevronRight className="w-4 h-4 text-ink-300 rtl-mirror" aria-hidden />
                    </Link>
                  </li>
                ))}
              </ul>
            </>
          )}
        </SectionBody>
      </section>

      {revenueOpen && profileId && (
        <GymRevenueSheet gymId={profileId} initialPeriod={revenuePeriod} onClose={() => setRevenueOpen(false)} />
      )}
    </div>
  )
}

/** "View attendance ›" — the way from a slice of a page to all of it. */
function SectionLink({ to, children }: { to: string; children: React.ReactNode }) {
  return (
    <Link to={to} className="mt-3 inline-flex items-center gap-1 text-sm font-semibold text-brand">
      {children} <ChevronRight className="w-4 h-4 rtl-mirror" aria-hidden />
    </Link>
  )
}

interface RevenuePart { key: string; labelKey: string; amount: number }

/** The four streams the server adds up to the total, in that order. */
function gymRevenueParts(r: GymRevenueResponse): RevenuePart[] {
  return [
    { key: 'memberships', labelKey: 'gym.home.memberships', amount: Number(r.membershipRevenue) },
    { key: 'classes', labelKey: 'nav.classes', amount: Number(r.classRevenue) },
    { key: 'coachShare', labelKey: 'gym.revenue.coachShare', amount: Number(r.coachRevenueShare) },
    { key: 'penalties', labelKey: 'gym.revenue.penaltyReceipts', amount: Number(r.penaltyReceipts) },
  ]
}

/** The breakdown, one tap from the ring: same colours, now with names. */
function GymRevenueSheet({ gymId, initialPeriod, onClose }: {
  gymId: number
  initialPeriod: ReportPeriod
  onClose: () => void
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [period, setPeriod] = useState<ReportPeriod>(initialPeriod)
  const section = useSection(
    () => gymsApi.getRevenue(gymId, period),
    [gymId, period], null as GymRevenueResponse | null, t('coach.home.revenueFailed'),
  )
  const r = section.data
  const parts = r ? gymRevenueParts(r) : []
  const total = r ? Number(r.totalRevenue) : 0
  // The ring skips empty parts, so a part's colour is its place among the
  // non-empty ones; an empty part gets a hollow dot.
  let colourIndex = -1
  return (
    <Sheet label={t('nav.revenue')} onClose={onClose}>
      <h2 className="text-lg font-bold text-ink-900">{t('nav.revenue')}</h2>
      <div className="mt-3">
        <Segmented value={period} onChange={v => setPeriod(v as ReportPeriod)}
          options={(['DAY', 'WEEK', 'MONTH'] as ReportPeriod[]).map(p => ({ value: p, label: t(`period.label.${p}`) }))} />
      </div>
      <SectionBody section={section} skeleton={<Skeleton className="mt-5 h-40 w-full rounded-2xl" />}>
        {r && (
          <div className="mt-5 flex items-center gap-5 fl-fade-in" key={period}>
            <RevenueDonut segments={parts.map(p => p.amount)} size={120} stroke={13}>
              <span className="text-[10px] font-semibold text-ink-500 uppercase tracking-wide">EGP</span>
              <span className="text-base font-bold text-ink-900 tabular-nums">{compact(total)}</span>
            </RevenueDonut>
            <ul className="flex-1 min-w-0 space-y-3">
              {parts.map(p => {
                const filled = p.amount > 0
                if (filled) colourIndex++
                return (
                  <li key={p.key} className="flex items-start gap-2.5">
                    <span aria-hidden className={`mt-1.5 w-2.5 h-2.5 rounded-full shrink-0 ${filled ? '' : 'border border-ink-300'}`}
                      style={filled ? { background: DONUT_COLORS[colourIndex % DONUT_COLORS.length] } : undefined} />
                    <span className="flex-1 min-w-0">
                      <span className="block text-sm font-semibold text-ink-900">{t(p.labelKey)}</span>
                      <span className="block text-xs text-ink-500 tabular-nums">
                        <bdi>{fmt.egp(p.amount)}</bdi>
                        {total > 0 && ` · ${Math.round((p.amount / total) * 100)}%`}
                      </span>
                    </span>
                  </li>
                )
              })}
            </ul>
          </div>
        )}
        {r && total === 0 && <p className="text-xs text-ink-500 mt-4">{t('coach.revenue.nothingYet')}</p>}
      </SectionBody>
      <Link to="/gym/revenue"
        className="mt-5 h-12 w-full rounded-2xl border border-ink-100 flex items-center justify-center gap-1 text-sm font-semibold text-brand">
        {t('gym.home.fullRevenueReport')} <ChevronRight className="w-4 h-4 rtl-mirror" aria-hidden />
      </Link>
    </Sheet>
  )
}
