import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { adminApi, disputesApi } from '../../api/admin'
import { usersApi } from '../../api/users'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { ApiError } from '../../api/client'
import type { UserResponse } from '../../types'

export function AdminDashboard() {
  const { user, logout } = useAuth()
  const [users, setUsers] = useState<UserResponse[]>([])
  const [openDisputeCount, setOpenDisputeCount] = useState(0)
  const [loading, setLoading] = useState(true)
  // US-02 - admin previously had no profile setup at all, unlike every
  // other role. dateOfBirth is the one generic User-level field every
  // role shares, so this reuses the same endpoint Client/Coach use.
  const [dateOfBirth, setDateOfBirth] = useState(user?.dateOfBirth ?? '')
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)

  useEffect(() => {
    Promise.all([adminApi.listAllUsers(), disputesApi.listOpen()])
      .then(([u, d]) => {
        setUsers(u)
        setOpenDisputeCount(d.length)
      })
      .finally(() => setLoading(false))
  }, [])

  async function handleSaveProfile(e: React.FormEvent) {
    e.preventDefault()
    if (!user || !dateOfBirth) return
    setError(null)
    try {
      await usersApi.updateBasicProfile(user.id, { dateOfBirth })
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save.')
    }
  }

  if (loading) return <Spinner />

  const counts = {
    clients: users.filter((u) => u.role === 'CLIENT').length,
    coaches: users.filter((u) => u.role === 'COACH').length,
    gyms: users.filter((u) => u.role === 'GYM_MANAGER').length,
  }

  return (
    <div className="px-5 pt-6">
      <p className="text-sm text-ink-500">Welcome, {user?.fullName.split(' ')[0]}</p>
      <h1 className="text-xl font-bold text-ink-900">Platform Overview</h1>

      <div className="grid grid-cols-2 gap-3 mt-5">
        <Card>
          <p className="text-2xl font-bold text-ink-900">{counts.clients}</p>
          <p className="text-xs text-ink-500">Clients</p>
        </Card>
        <Card>
          <p className="text-2xl font-bold text-ink-900">{counts.coaches}</p>
          <p className="text-xs text-ink-500">Coaches</p>
        </Card>
        <Card>
          <p className="text-2xl font-bold text-ink-900">{counts.gyms}</p>
          <p className="text-xs text-ink-500">Gyms</p>
        </Card>
        <Card className={openDisputeCount > 0 ? 'border-red-200 bg-red-50' : ''}>
          <p className="text-2xl font-bold text-ink-900">{openDisputeCount}</p>
          <p className="text-xs text-ink-500">Open Disputes</p>
        </Card>
      </div>

      <p className="font-semibold text-ink-900 mt-6 mb-3">Go to</p>
      <div className="space-y-2">
        <Link to="/admin/users">
          <Card className="flex justify-between items-center">
            <span className="font-medium text-ink-900">View All Users</span>
            <span>→</span>
          </Card>
        </Link>
        <Link to="/admin/coaches">
          <Card className="flex justify-between items-center">
            <span className="font-medium text-ink-900">Review Coaches</span>
            <span>→</span>
          </Card>
        </Link>
        <Link to="/admin/gyms">
          <Card className="flex justify-between items-center">
            <span className="font-medium text-ink-900">Review Gyms</span>
            <span>→</span>
          </Card>
        </Link>
        <Link to="/admin/disputes">
          <Card className="flex justify-between items-center">
            <span className="font-medium text-ink-900">Resolve Disputes</span>
            <span>→</span>
          </Card>
        </Link>
        <Link to="/admin/create-admin">
          <Card className="flex justify-between items-center">
            <span className="font-medium text-ink-900">Create Admin Account</span>
            <span>→</span>
          </Card>
        </Link>
      </div>

      <Card className="mt-4">
        <p className="font-semibold text-ink-900 mb-1">Admin Account</p>
        <p className="text-sm text-ink-500">{user?.email}</p>
      </Card>

      <div className="mt-4">
        <Button variant="ghost" fullWidth onClick={logout}>
          Sign Out
        </Button>
      </div>
    </div>
  )
}
