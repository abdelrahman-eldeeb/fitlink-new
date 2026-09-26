import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { SkeletonStats } from '../../components/Skeleton'
import { ActiveSessions } from '../../components/ActiveSessions'
import { useAuth } from '../../context/AuthContext'
import { adminApi, adminReportingApi } from '../../api/admin'
import type { AdminPlatformMetricsResponse, ReportPeriod, UserResponse } from '../../types'

const PERIODS: { value: ReportPeriod; label: string }[] = [
  { value: 'WEEK', label: 'Week' },
  { value: 'MONTH', label: 'Month' },
  { value: 'YEAR', label: 'Year' },
  { value: 'ALL', label: 'All-time' },
]

function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
}

export function AdminDashboard() {
  const { logout } = useAuth()
  const [users, setUsers]   = useState<UserResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [period, setPeriod] = useState<ReportPeriod>('MONTH')
  const [metrics, setMetrics] = useState<AdminPlatformMetricsResponse | null>(null)
  const [metricsLoading, setMetricsLoading] = useState(true)

  useEffect(() => {
    // .catch(() => []) prevents 404 from crashing the route
    adminApi.listAllUsers()
      .then(setUsers)
      .catch(() => setUsers([]))
      .finally(() => setLoading(false))
  }, [])

  useEffect(() => {
    setMetricsLoading(true)
    adminReportingApi.getMetrics(period).then(setMetrics).finally(() => setMetricsLoading(false))
  }, [period])

  const clients  = users.filter(u => u.role === 'CLIENT').length
  const coaches  = users.filter(u => u.role === 'COACH').length
  const gyms     = users.filter(u => u.role === 'GYM_MANAGER').length
  const admins   = users.filter(u => u.role === 'ADMIN').length

  return (
    <div>
      <TopHeader title="Admin Dashboard" showBack={false} />
      <div className="px-5 space-y-4 pb-8">

        {loading ? <SkeletonStats tiles={4} /> : (
          <>
            <p className="font-bold text-ink-900 mt-2">Platform Overview</p>
            <div className="grid grid-cols-2 gap-3">
              <StatCard label="Clients"     count={clients} />
              <StatCard label="Coaches"     count={coaches} />
              <StatCard label="Gyms"        count={gyms} />
              <StatCard label="Admins"      count={admins} />
            </div>
          </>
        )}

        <div className="flex items-center justify-between pt-2">
          <p className="font-bold text-ink-900">Platform Metrics</p>
          <div className="flex gap-1">
            {PERIODS.map(p => (
              <button key={p.value} onClick={() => setPeriod(p.value)}
                className={`px-2.5 h-7 rounded-pill text-xs font-medium border ${
                  period === p.value ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
                }`}>
                {p.label}
              </button>
            ))}
          </div>
        </div>
        {metricsLoading || !metrics ? <SkeletonStats tiles={4} /> : (
          <>
            <Card className="!bg-brand-fill text-on-fill">
              <p className="text-xs font-semibold uppercase opacity-90">Total revenue</p>
              <p className="text-3xl font-bold mt-1">{formatEGP(metrics.totalRevenue)}</p>
            </Card>
            <div className="grid grid-cols-2 gap-3">
              <StatCard label="Active users" count={metrics.activeUserCount} />
              <StatCard label="Total users" count={metrics.totalUserCount} />
              <StatCard label="Bookings" count={metrics.bookingVolume} />
              <StatCard label="Completed" count={metrics.completedBookingVolume} />
            </div>
          </>
        )}

        <p className="font-bold text-ink-900 pt-2">Quick Links</p>
        <div className="space-y-2">
          {[
            { to: '/admin/top-performers', label: 'Top Performers',  desc: 'Rankings of top coaches and gyms by revenue and rating' },
            { to: '/admin/coaches',   label: 'Review Coaches',     desc: 'Approve or reject pending coach applications' },
            { to: '/admin/gyms',      label: 'Review Gyms',        desc: 'Approve or reject gym registrations' },
            { to: '/admin/documents', label: 'Review Documents',   desc: 'Approve certifications and health note PDFs' },
            { to: '/admin/bookings',  label: 'Bookings',           desc: 'Every booking and its status — cancel, mark no-shows, refund, correct' },
            { to: '/admin/finance',   label: 'Finance',            desc: 'Every payment, payout and refund — with its source, split and who sent it' },
            { to: '/admin/tokens',    label: 'FitLink Tokens',     desc: 'Token value, the Token store, client wallets and manual adjustments' },
            { to: '/admin/qr-codes',        label: 'Send money',         desc: 'Pay coaches and gyms their share out of My Credit' },
            { to: '/admin/disputes',  label: 'Manage Disputes',    desc: 'Review and resolve client disputes' },
            { to: '/admin/reviews',   label: 'Flagged Reviews',    desc: 'Approve or reject reviews hidden by the content filter' },
            { to: '/admin/appeals',   label: 'Suspension Appeals', desc: 'Review appeals from suspended accounts' },
            { to: '/admin/penalty-appeals', label: 'Penalty Appeals', desc: 'Review appeals against cancellation penalty charges' },
            { to: '/admin/class-issues', label: 'Class Issues', desc: 'Review gym-flagged classes' },
            { to: '/admin/no-coach-cancellations', label: 'Classes cancelled for no coach', desc: 'Refund the held payments of classes cancelled for having no coach' },
            { to: '/admin/users',     label: 'All Users',          desc: 'View every registered account' },
            { to: '/admin/promo-codes', label: 'Promo Codes',      desc: 'Create discount codes and view redemption stats' },
            { to: '/admin/loyalty-perks', label: 'Loyalty Perks',  desc: 'Configure what clients can redeem loyalty points for' },
            { to: '/admin/flagged-coaches', label: 'Flagged Coaches', desc: 'Coaches auto-flagged for repeated session cancellations' },
            { to: '/admin/specialties', label: 'Specialties',      desc: 'Manage the coach specialty / fitness goal list' },
            { to: '/admin/banners', label: 'Banners', desc: 'Promotions on the client, coach and gym home pages' },
            { to: '/admin/hero-slides', label: 'Sign-up Slideshow', desc: 'The four photos new visitors see on the welcome screen' },
            { to: '/admin/gym-tours', label: '360° Tours', desc: "Upload panoramas and link walkthroughs on a gym's behalf" },
            { to: '/admin/session-count-options', label: 'Session-Count Options', desc: 'Manage the package sizes clients can search by' },
            { to: '/admin/create-admin', label: 'Create Admin',    desc: 'Add a new admin account' },
          ].map(item => (
            <Link key={item.to} to={item.to}>
              <Card className="hover:shadow-card-md transition-shadow">
                <p className="font-semibold text-ink-900">{item.label}</p>
                <p className="text-xs text-ink-500 mt-0.5">{item.desc}</p>
              </Card>
            </Link>
          ))}
        </div>

        {/* Directly above Sign Out, as on the other three profiles. An admin
            account is the one worth being able to audit and cut off fastest,
            so it gets the same list rather than being the role that cannot
            see where it is signed in. */}
        <ActiveSessions />

        <Button variant="ghost" fullWidth onClick={logout}>
          Sign Out
        </Button>
      </div>
    </div>
  )
}

function StatCard({ label, count }: { label: string; count: number }) {
  return (
    <Card className="text-center py-4">
      <p className="text-3xl font-bold text-brand">{count}</p>
      <p className="text-xs text-ink-500 mt-1">{label}</p>
    </Card>
  )
}
