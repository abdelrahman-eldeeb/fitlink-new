import { useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { CalendarPlus, Plus, ScanLine } from 'lucide-react'
import { NotificationBell } from '../../components/NotificationBell'
import { FLLogo } from '../../components/Logo'
import { useAuth } from '../../context/AuthContext'
import { useSection } from '../../lib/useSection'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import { membershipsApi } from '../../api/memberships'
import { Card } from '../../components/Card'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { StatusBadge } from '../../components/Badge'
import { SectionBody } from '../../components/SectionBody'
import { SkeletonList, SkeletonStats } from '../../components/Skeleton'
import { ChevronRightIcon } from '../../components/Icons'
import type {
  ClassScheduleResponse,
  GymAttendanceChurnResponse,
  GymMembershipPurchaseResponse,
  GymResponse,
  GymRevenueResponse,
  MembershipTierResponse,
  ReportPeriod,
} from '../../types'

const DASHBOARD_PERIODS: ReportPeriod[] = ['DAY', 'WEEK', 'MONTH']

function periodLabel(p: ReportPeriod) {
  return `period.${p}`
}

function windowLabel(p: ReportPeriod) {
  return `period.label.${p}`
}

/** Whole pounds — piastres are noise at a glance, and the Revenue page has the
 *  exact figure. */
/** Day/Week/Month, sized to sit on a section heading's own line. Only Revenue
 *  and Attendance are period questions; classes and memberships are not. */
function PeriodPills({
  value, onChange,
}: { value: ReportPeriod; onChange: (p: ReportPeriod) => void }) {
  const { t } = useTranslation()
  return (
    <div className="flex gap-1">
      {DASHBOARD_PERIODS.map(p => (
        <button key={p} onClick={() => onChange(p)}
          className={`px-2.5 h-8 rounded-pill text-xs font-medium border ${
            value === p ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
          }`}>
          {t(periodLabel(p))}
        </button>
      ))}
    </div>
  )
}

function SectionHeading({ title, children }: { title: string; children?: React.ReactNode }) {
  return (
    <div className="flex items-center justify-between mb-3 min-h-8">
      <p className="font-bold text-ink-900">{title}</p>
      {children}
    </div>
  )
}

/** Full-width link styled as a secondary button — the "open the whole page"
 *  action under a section that only shows a slice of it. */
function CtaLink({ to, children }: { to: string; children: React.ReactNode }) {
  return (
    <Link to={to}
      className="w-full h-11 mt-3 rounded-pill border border-border-brand text-brand text-sm
                 font-semibold flex items-center justify-center gap-2">
      {children}
    </Link>
  )
}

function MiniStat({ value, label }: { value: string; label: string }) {
  return (
    <Card className="text-center py-4">
      <p className="text-xl font-bold text-ink-900">{value}</p>
      <p className="text-xs text-ink-500 mt-1">{label}</p>
    </Card>
  )
}

/**
 * The gym dashboard: revenue, attendance, classes and memberships, each its own
 * section rather than a tile in a grid.
 *
 * A grid of four equal buttons made every number equally important and none of
 * them actionable. These read top to bottom instead: revenue and attendance
 * answer "how are we doing" over a chosen window, classes and memberships
 * answer "is there anything to set up" — and when the answer is nothing yet,
 * the section is the place to create the first one.
 */
export function GymHome() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [revenuePeriod, setRevenuePeriod] = useState<ReportPeriod>('MONTH')
  const [attendancePeriod, setAttendancePeriod] = useState<ReportPeriod>('MONTH')

  const gymSection = useSection(
    () => (profileId ? gymsApi.getById(profileId) : null),
    [profileId], null as GymResponse | null, t('gym.home.gymFailed'),
  )
  const revenueSection = useSection(
    () => (profileId ? gymsApi.getRevenue(profileId, revenuePeriod) : null),
    [profileId, revenuePeriod], null as GymRevenueResponse | null, t('coach.home.revenueFailed'),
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
  const { tiers, purchases } = membershipsSection.data
  const activeTiers = tiers.filter(t => t.isActive)
  const activeMemberships = purchases.filter(p => new Date(p.expiresAt).getTime() > Date.now())

  if (gymSection.loading) return <div className="px-5 pt-6"><SkeletonList rows={3} /></div>

  return (
    <div className="pb-4">
      {/* Same top bar the client's Home has. The inbox is keyed by user id, not
          role, so class-registration, dispute and penalty messages were already
          landing in the manager's — there was just nowhere to read them. */}
      <div className="flex items-center justify-between px-5 pt-6 pb-2">
        <FLLogo size={32} />
        <NotificationBell />
      </div>

      <div className="px-5 mt-3 pb-2">
        <p className="text-sm text-ink-500">{t('gym.home.title')}</p>
        <div className="flex items-center gap-2 mt-1">
          <h1 className="text-xl font-bold text-ink-900">{gym?.businessName}</h1>
          {gym && <StatusBadge status={gym.approvalStatus} />}
        </div>
      </div>

      {gym && gym.approvalStatus !== 'APPROVED' && (
        <div className="px-5 mt-2">
          <Card className="border border-amber-200 !bg-amber-50">
            <p className="text-sm font-semibold text-amber-700">{t('coach.home.awaitingApproval')}</p>
            <p className="text-xs text-amber-700 mt-1">
              {t('gym.home.approvalHint')}
            </p>
          </Card>
        </div>
      )}

      {/* The desk's main job, one tap from Home. */}
      <div className="px-5 mt-3">
        <Link to="/gym/scan">
          <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
            <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
              <ScanLine className="w-5 h-5 text-brand" />
            </div>
            <div className="flex-1 min-w-0">
              <p className="font-semibold text-ink-900 text-sm">{t('scanner.homeTitle')}</p>
              <p className="text-xs text-ink-500">{t('scanner.homeHint')}</p>
            </div>
            <ChevronRightIcon />
          </Card>
        </Link>
      </div>

      {/* Cash owed to this gym — its own classes, plus the sessions run by the
          coaches affiliated to it, since that money changes hands at the desk.
          On the dashboard rather than only inside Revenue: it is a queue with a
          one-hour window to act in, and a page you reach by tapping through a
          revenue card is not where anyone would look for it in time. */}
      {profileId && (
        <div className="px-5 mt-6 space-y-3">
          <PendingCashPayments
            title={t('gym.revenue.pendingClassPayments')}
            load={() => cashPaymentsApi.pendingClassesForGym(profileId)}
          />
          <PendingCashPayments
            title={t('gym.revenue.pendingSessionPayments')}
            load={() => cashPaymentsApi.pendingSessionsForGym(profileId)}
          />
        </div>
      )}

      {/* Revenue — the headline card is itself the way into the full breakdown,
          same as the coach dashboard's earnings card. */}
      <div className="px-5 mt-6">
        <SectionHeading title={t('nav.revenue')}>
          <PeriodPills value={revenuePeriod} onChange={setRevenuePeriod} />
        </SectionHeading>
        <SectionBody section={revenueSection} skeleton={<SkeletonStats tiles={2} />}>
          {revenue && (
            <Link to="/gym/revenue" className="block">
              <Card className="!bg-brand-fill text-on-fill">
                <p className="text-xs font-semibold uppercase opacity-90">
                  {t(windowLabel(revenuePeriod))}
                </p>
                <p className="text-3xl font-bold mt-1">
                  {fmt.egp(Number(revenue.totalRevenue))}
                </p>
                {/* No "EGP" on the parts — the headline above already carries
                    it, and repeating it wrapped this onto a second line. */}
                <p className="text-xs opacity-90 mt-1">
                  {t('gym.home.membershipRevenue', { amount: Math.round(revenue.membershipRevenue) })}
                  {' · '}
                  {t('gym.home.classRevenue', { amount: Math.round(revenue.classRevenue) })}
                  {' · '}
                  {t('gym.home.breakdown')}
                </p>
              </Card>
            </Link>
          )}
        </SectionBody>
      </div>

      {/* Attendance — a slice of the analytics page, then the way into all of it. */}
      <div className="px-5 mt-6">
        <SectionHeading title={t('gym.attendance.title')}>
          <PeriodPills value={attendancePeriod} onChange={setAttendancePeriod} />
        </SectionHeading>
        <SectionBody section={attendanceSection} skeleton={<SkeletonStats tiles={2} />}>
          {attendance && (
            <>
              <div className="grid grid-cols-2 gap-3">
                <MiniStat value={`${attendance.classAttendanceRatePercent}%`} label={t('gym.home.classAttendance')} />
                <MiniStat value={`${attendance.retentionRatePercent}%`} label={t('gym.home.retention')} />
              </div>
              {attendance.mostPopularClasses.length > 0 && (
                <Card className="mt-3 flex justify-between items-center">
                  <p className="text-sm text-ink-900">
                    <span className="text-ink-400 me-2">#1</span>
                    {attendance.mostPopularClasses[0].className}
                  </p>
                  <span className="text-sm font-semibold text-brand">
                    {t('gym.home.signups', { count: attendance.mostPopularClasses[0].registrationCount })}
                  </span>
                </Card>
              )}
              <CtaLink to="/gym/attendance">{t('gym.home.viewAttendance')}</CtaLink>
            </>
          )}
        </SectionBody>
      </div>

      {/* Classes — the next few, or the way to create the first one. */}
      <div className="px-5 mt-6">
        <SectionHeading title={t('nav.classes')} />
        <SectionBody section={classesSection} rows={2}>
          {upcomingClasses.length === 0 ? (
            <Card className="text-center py-6">
              <p className="text-sm font-semibold text-ink-900">{t('coach.myClasses.empty.upcoming')}</p>
              <p className="text-xs text-ink-500 mt-1">
                {t('gym.home.noClassesHint')}
              </p>
              <CtaLink to="/gym/classes">
                <CalendarPlus className="w-4 h-4" /> {t('gym.attendance.scheduleClass')}
              </CtaLink>
            </Card>
          ) : (
            <>
              <div className="space-y-2">
                {upcomingClasses.slice(0, 3).map(c => (
                  <Link key={c.id} to="/gym/classes" className="block">
                    <Card className="flex justify-between items-center">
                      <div className="min-w-0">
                        <p className="text-sm font-medium text-ink-900 truncate">{c.className}</p>
                        <p className="text-xs text-ink-500">
                          {fmt.date(`${c.classDate}T00:00`, {
                            weekday: 'short', month: 'short', day: 'numeric',
                          })}
                          {' · '}{c.startTime.slice(0, 5)}
                        </p>
                      </div>
                      <span className="text-xs font-medium text-ink-500 flex-shrink-0">
                        {t('gym.home.classFull', { taken: c.totalSlots - c.availableSlots, total: c.totalSlots })}
                      </span>
                    </Card>
                  </Link>
                ))}
              </div>
              <CtaLink to="/gym/classes">{t('gym.home.viewAllClasses')}</CtaLink>
            </>
          )}
        </SectionBody>
      </div>

      {/* Memberships — tiers are the thing a gym creates; purchases are the
          result, so the empty state points at the tier, not the sale. */}
      <div className="px-5 mt-6">
        <SectionHeading title={t('gym.home.memberships')} />
        <SectionBody section={membershipsSection} rows={2}>
          {/* "No tiers" and "every tier deactivated" are different problems:
              one needs a first tier, the other needs one put back on sale. */}
          {tiers.length === 0 ? (
            <Card className="text-center py-6">
              <p className="text-sm font-semibold text-ink-900">{t('gym.memberships.noTiers')}</p>
              <p className="text-xs text-ink-500 mt-1">
                {t('gym.home.noTiersHint')}
              </p>
              <CtaLink to="/gym/memberships">
                <Plus className="w-4 h-4" /> {t('gym.memberships.newTier')}
              </CtaLink>
            </Card>
          ) : (
            <>
              <div className="grid grid-cols-2 gap-3">
                <MiniStat value={String(activeMemberships.length)} label={t('gym.home.activeMembers')} />
                <MiniStat value={String(activeTiers.length)} label={t('gym.home.tiersOnSale')} />
              </div>
              {activeTiers.length === 0 && (
                // !bg — Card's own bg-surface otherwise wins the cascade.
                <Card className="mt-3 border border-amber-200 !bg-amber-50">
                  <p className="text-xs text-amber-700">
                    {t('gym.home.allTiersOff')}
                  </p>
                </Card>
              )}
              <Card className="mt-3 !p-0 divide-y divide-ink-100">
                {/* `tier`, not `t` — the loop variable used to shadow the
                    translator this row now needs. */}
                {tiers.slice(0, 3).map(tier => (
                  <Link key={tier.id} to="/gym/memberships"
                    className="flex items-center gap-3 px-4 py-3 active:bg-ink-100/60 transition-colors">
                    <div className="flex-1 min-w-0">
                      <p className="text-sm text-ink-900 truncate">{tier.name}</p>
                      {!tier.isActive && <p className="text-[11px] text-ink-400">{t('gym.home.offSale')}</p>}
                    </div>
                    <span className="text-xs text-ink-500 flex-shrink-0">
                      {fmt.egpWhole(Math.round(Number(tier.price)))} · {t('gym.home.days', { count: tier.durationDays })}
                    </span>
                    <ChevronRightIcon />
                  </Link>
                ))}
              </Card>
              <CtaLink to="/gym/memberships">
                <Plus className="w-4 h-4" /> {t('gym.memberships.newTier')}
              </CtaLink>
            </>
          )}
        </SectionBody>
      </div>
    </div>
  )
}
