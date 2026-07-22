import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { adminApi } from '../../api/admin'
import type { UserResponse } from '../../types'

export function AdminDashboard() {
  const { logout } = useAuth()
  const [users, setUsers]   = useState<UserResponse[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    // .catch(() => []) prevents 404 from crashing the route
    adminApi.listAllUsers()
      .then(setUsers)
      .catch(() => setUsers([]))
      .finally(() => setLoading(false))
  }, [])

  const clients  = users.filter(u => u.role === 'CLIENT').length
  const coaches  = users.filter(u => u.role === 'COACH').length
  const gyms     = users.filter(u => u.role === 'GYM_MANAGER').length
  const admins   = users.filter(u => u.role === 'ADMIN').length

  return (
    <div>
      <TopHeader title="Admin Dashboard" showBack={false} />
      <div className="px-5 space-y-4 pb-8">

        {loading ? <Spinner /> : (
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

        <p className="font-bold text-ink-900 pt-2">Quick Links</p>
        <div className="space-y-2">
          {[
            { to: '/admin/coaches',   label: 'Review Coaches',     desc: 'Approve or reject pending coach applications' },
            { to: '/admin/gyms',      label: 'Review Gyms',        desc: 'Approve or reject gym registrations' },
            { to: '/admin/documents', label: 'Review Documents',   desc: 'Approve certifications and health note PDFs' },
            { to: '/admin/disputes',  label: 'Manage Disputes',    desc: 'Review and resolve client disputes' },
            { to: '/admin/users',     label: 'All Users',          desc: 'View every registered account' },
            { to: '/admin/promo-codes', label: 'Promo Codes',      desc: 'Create discount codes and view redemption stats' },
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
      <p className="text-3xl font-bold text-teal-600">{count}</p>
      <p className="text-xs text-ink-500 mt-1">{label}</p>
    </Card>
  )
}
