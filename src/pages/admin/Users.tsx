import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { adminApi } from '../../api/admin'
import type { UserResponse, UserRole } from '../../types'

const ROLE_TONE: Record<UserRole, 'teal' | 'amber' | 'gray'> = {
  CLIENT: 'teal',
  COACH: 'amber',
  GYM_MANAGER: 'gray',
  ADMIN: 'gray',
}

/** US-10a's "view all registered users" - previously this data was
 *  fetched on the dashboard just to compute counts, with no way to
 *  actually see or search individual rows. */
export function AdminUsers() {
  const [users, setUsers] = useState<UserResponse[]>([])
  const [search, setSearch] = useState('')
  const [roleFilter, setRoleFilter] = useState<UserRole | ''>('')
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    adminApi.listAllUsers().then(setUsers).finally(() => setLoading(false))
  }, [])

  const filtered = users.filter((u) => {
    const matchesSearch =
      !search ||
      u.fullName.toLowerCase().includes(search.toLowerCase()) ||
      u.email.toLowerCase().includes(search.toLowerCase())
    const matchesRole = !roleFilter || u.role === roleFilter
    return matchesSearch && matchesRole
  })

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="All Users" subtitle={`${users.length} total`} />
      <div className="px-5">
        <div className="flex gap-2 mb-4">
          <input
            value={search}
            onChange={(e) => setSearch(e.target.value)}
            placeholder="Search name or email"
            className="flex-1 h-11 px-4 rounded-pill border border-ink-300 text-sm outline-none focus:border-teal-500"
          />
          <select
            value={roleFilter}
            onChange={(e) => setRoleFilter(e.target.value as UserRole | '')}
            className="h-11 px-3 rounded-pill border border-ink-300 text-sm outline-none focus:border-teal-500"
          >
            <option value="">All roles</option>
            <option value="CLIENT">Client</option>
            <option value="COACH">Coach</option>
            <option value="GYM_MANAGER">Gym Manager</option>
            <option value="ADMIN">Admin</option>
          </select>
        </div>

        {filtered.length === 0 ? (
          <EmptyState icon="👤" title="No matching users" />
        ) : (
          <div className="space-y-2">
            {filtered.map((u) => (
              <Card key={u.id} className="flex justify-between items-center">
                <div>
                  <p className="font-semibold text-ink-900">{u.fullName}</p>
                  <p className="text-xs text-ink-500">{u.email}</p>
                </div>
                <div className="flex flex-col items-end gap-1">
                  <Badge tone={ROLE_TONE[u.role]}>{u.role}</Badge>
                  {u.status !== 'ACTIVE' && <Badge tone="gray">{u.status}</Badge>}
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
