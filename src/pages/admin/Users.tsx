import { useEffect, useState } from 'react'
import { User, Check, SlidersHorizontal } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { adminApi } from '../../api/admin'
import { useAuth } from '../../context/AuthContext'
import { ApiError } from '../../api/client'
import type { UserResponse } from '../../types'

const DURATION_OPTIONS = [
  { label: '7 days', days: 7 },
  { label: '30 days', days: 30 },
  { label: 'Permanent', days: null as number | null },
]

export function AdminUsers() {
  const { user: currentUser } = useAuth()
  const [users,      setUsers]      = useState<UserResponse[]>([])
  const { showToast } = useToast()
  const [loading,    setLoading]    = useState(true)
  const [error,      setError]      = useState<string | null>(null)
  const [search,     setSearch]     = useState('')
  const [roleFilter, setRoleFilter] = useState('ALL')
  const [statusFilter, setStatusFilter] = useState('ALL')
  const [showRefine, setShowRefine] = useState(false)
  const [busyId,     setBusyId]     = useState<number | null>(null)

  // Suspend modal
  const [suspending, setSuspending] = useState<UserResponse | null>(null)
  const [suspendReason, setSuspendReason] = useState('')
  const [suspendDuration, setSuspendDuration] = useState<number | null>(7)

  function load() {
    adminApi.listAllUsers()
      .then(setUsers)
      .catch(() => setError('Could not load users.'))
      .finally(() => setLoading(false))
  }

  useEffect(load, [])

  async function handleReactivate(u: UserResponse) {
    setBusyId(u.id); setError(null)
    try {
      const updated = await adminApi.setUserStatus(u.id, 'ACTIVE')
      showToast('User reactivated')
      setUsers(prev => prev.map(x => x.id === u.id ? updated : x))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update account status.')
    } finally { setBusyId(null) }
  }

  function openSuspendModal(u: UserResponse) {
    setSuspending(u)
    setSuspendReason('')
    setSuspendDuration(7)
  }

  async function handleConfirmSuspend() {
    if (!suspending || !suspendReason.trim()) return
    setBusyId(suspending.id); setError(null)
    try {
      const updated = await adminApi.suspendUser(suspending.id, {
        reason: suspendReason.trim(),
        durationDays: suspendDuration,
      })
      showToast('User suspended')
      setUsers(prev => prev.map(x => x.id === suspending.id ? updated : x))
      setSuspending(null)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not suspend this account.')
    } finally { setBusyId(null) }
  }

  const filtered = users.filter(u => {
    const matchRole   = roleFilter === 'ALL' || u.role === roleFilter
    const matchStatus = statusFilter === 'ALL' || u.status === statusFilter
    const matchSearch = !search ||
      u.fullName.toLowerCase().includes(search.toLowerCase()) ||
      u.email.toLowerCase().includes(search.toLowerCase())
    return matchRole && matchStatus && matchSearch
  })

  const roleColor: Record<string, string> = {
    CLIENT:      'text-brand bg-surface-tint-1',
    COACH:       'text-amber-700 bg-amber-50',
    GYM_MANAGER: 'text-amber-700 bg-amber-50',
    ADMIN:       'text-red-700 bg-red-50',
  }

  return (
    <div>
      <TopHeader title="All Users" showBack={false} />
      <div className="px-5 pb-8 space-y-3">

        <input value={search} onChange={e => setSearch(e.target.value)}
          placeholder="Search by name or email…"
          aria-label="Search by name or email"
          className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none
                     focus:border-border-brand" />

        <button onClick={() => setShowRefine(v => !v)}
          className="py-2 -my-2 text-xs text-brand font-semibold inline-flex items-center gap-1">
          <SlidersHorizontal className="w-3.5 h-3.5" /> Refine
        </button>

        {showRefine && (
          <Card className="space-y-3">
            <div>
              <p className="text-xs font-medium text-ink-600 mb-1">Role</p>
              <div className="flex gap-2 overflow-x-auto pb-1">
                {['ALL','CLIENT','COACH','GYM_MANAGER','ADMIN'].map(r => (
                  <button key={r} onClick={() => setRoleFilter(r)}
                    className={`flex-shrink-0 px-3 py-1.5 rounded-pill text-xs font-semibold border ${
                      roleFilter === r
                        ? 'bg-brand-fill text-on-fill border-border-brand'
                        : 'border-ink-200 text-ink-600'
                    }`}>
                    {r === 'GYM_MANAGER' ? 'Gyms' : r === 'ALL' ? 'All' : r.charAt(0) + r.slice(1).toLowerCase()}
                  </button>
                ))}
              </div>
            </div>
            <div>
              <p className="text-xs font-medium text-ink-600 mb-1">Status</p>
              <div className="flex gap-2">
                {['ALL','ACTIVE','SUSPENDED'].map(s => (
                  <button key={s} onClick={() => setStatusFilter(s)}
                    className={`px-3 py-1.5 rounded-pill text-xs font-semibold border ${
                      statusFilter === s
                        ? 'bg-brand-fill text-on-fill border-border-brand'
                        : 'border-ink-200 text-ink-600'
                    }`}>
                    {s.charAt(0) + s.slice(1).toLowerCase()}
                  </button>
                ))}
              </div>
            </div>
          </Card>
        )}

        {error && (
          <div className="bg-amber-50 border border-amber-100 text-amber-700 text-sm
                          rounded-xl px-4 py-3">{error}</div>
        )}

        {loading ? <SkeletonList rows={4} /> : filtered.length === 0 ? (
          <EmptyState icon={<User className="w-6 h-6 text-brand" />} title="No users found"
            action={{ label: 'Clear filters', onClick: () => { setSearch(''); setRoleFilter('ALL') } }} />
        ) : (
          <div className="space-y-2">
            {filtered.map(u => (
              <Card key={u.id}>
                <div className="flex justify-between items-start">
                  <div>
                    <p className="font-semibold text-ink-900">{u.fullName}</p>
                    <p className="text-xs text-ink-500">{u.email}</p>
                  </div>
                  <div className="flex flex-col items-end gap-1">
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill
                                     ${roleColor[u.role] ?? 'text-ink-700 bg-ink-100'}`}>
                      {u.role}
                    </span>
                    {u.status === 'SUSPENDED' && (
                      <span className="text-xs text-red-600 font-semibold">
                        {u.autoSuspended ? 'Auto-suspended' : 'Suspended'}
                      </span>
                    )}
                  </div>
                </div>

                {u.status === 'SUSPENDED' && u.suspensionReason && (
                  <p className="text-xs text-ink-500 mt-1">
                    "{u.suspensionReason}"
                    {u.suspendedUntil && (
                      <> — until {new Date(u.suspendedUntil).toLocaleDateString()}</>
                    )}
                  </p>
                )}

                {u.id !== currentUser?.id && (
                  <button
                    onClick={() => u.status === 'SUSPENDED' ? handleReactivate(u) : openSuspendModal(u)}
                    disabled={busyId === u.id}
                    className={`py-2 -mb-2 text-xs font-semibold ${
                      u.status === 'SUSPENDED' ? 'text-brand' : 'text-red-600'
                    }`}
                  >
                    {busyId === u.id
                      ? 'Saving…'
                      : u.status === 'SUSPENDED' ? 'Enable account' : 'Suspend account'}
                  </button>
                )}
              </Card>
            ))}
          </div>
        )}
      </div>

      {suspending && (
        <Dialog label={`Suspend ${suspending.fullName}`}
          onClose={busyId === suspending.id ? undefined : () => setSuspending(null)}
          className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-5">
            <p className="font-semibold text-ink-900 mb-1">Suspend {suspending.fullName}</p>
            <p className="text-xs text-ink-500 mb-3">
              Upcoming bookings/classes for this account will be cancelled automatically
              and affected clients refunded to their credit balance.
            </p>

            <p className="text-xs font-medium text-ink-600 mb-1.5">Reason</p>
            <textarea
              value={suspendReason}
              onChange={e => setSuspendReason(e.target.value)}
              placeholder="Why is this account being suspended?"
              aria-label="Reason"
              rows={3}
              autoFocus
              className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                         focus:border-border-brand resize-none mb-3"
            />

            <p className="text-xs font-medium text-ink-600 mb-1.5">Duration</p>
            <div className="flex gap-2 mb-4">
              {DURATION_OPTIONS.map(opt => (
                <button key={opt.label} type="button"
                  onClick={() => setSuspendDuration(opt.days)}
                  className={`flex-1 h-11 rounded-pill text-xs font-medium border ${
                    suspendDuration === opt.days
                      ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                  }`}>
                  {opt.label}
                </button>
              ))}
            </div>

            <div className="flex gap-2">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setSuspending(null)}>
                Cancel
              </Button>
              <Button className="flex-1 h-11" disabled={!suspendReason.trim() || busyId === suspending.id}
                onClick={handleConfirmSuspend}>
                {busyId === suspending.id ? 'Suspending…' : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> Confirm
                  </span>
                )}
              </Button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}
