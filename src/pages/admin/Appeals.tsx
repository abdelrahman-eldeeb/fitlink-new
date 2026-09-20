import { useEffect, useState } from 'react'
import { Gavel } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge, StatusBadge } from '../../components/Badge'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { appealsApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { AdminAppealResponse, UserRole } from '../../types'

const ROLE_LABEL: Record<UserRole, string> = {
  CLIENT: 'Client', COACH: 'Coach', GYM_MANAGER: 'Gym', ADMIN: 'Admin',
}

const day = (iso: string) => new Date(iso).toLocaleDateString()

/**
 * Admin's queue of suspension appeals (owner decision 2026-09-20): a suspended
 * client, coach or gym appeals the reason they were suspended. Reinstate runs
 * the same reinstatement as "Enable account" on the user list; Reject keeps the
 * suspension and needs a reply, which the account reads on its suspended
 * screen and may appeal again after. Both notify the account.
 */
export function AdminAppeals() {
  const [appeals, setAppeals] = useState<AdminAppealResponse[]>([])
  const { showToast } = useToast()
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [rejectingId, setRejectingId] = useState<number | null>(null)

  function load() {
    appealsApi.listPending()
      .then(setAppeals)
      .catch(() => setError('Could not load appeals.'))
      .finally(() => setLoading(false))
  }
  useEffect(load, [])

  async function handleReinstate(a: AdminAppealResponse) {
    setBusyId(a.id); setError(null)
    try {
      await appealsApi.respond(a.id, { decision: 'APPROVED', adminNotes: null })
      showToast(`${a.userFullName} reinstated`)
      setAppeals(prev => prev.filter(x => x.id !== a.id))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reinstate this account.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleReject(adminNotes: string) {
    if (rejectingId === null) return
    const id = rejectingId
    setRejectingId(null)
    setBusyId(id); setError(null)
    try {
      await appealsApi.respond(id, { decision: 'REJECTED', adminNotes })
      showToast('Appeal rejected')
      setAppeals(prev => prev.filter(x => x.id !== id))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reject this appeal.')
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Suspension Appeals" subtitle="Review appeals from suspended accounts" />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Suspension Appeals" subtitle="Review appeals from suspended accounts" />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}
        {appeals.length === 0 ? (
          <EmptyState icon={<Gavel className="w-6 h-6 text-brand" />} title="No pending appeals" />
        ) : (
          <div className="space-y-3">
            {appeals.map(a => (
              <Card key={a.id}>
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="font-semibold text-ink-900 truncate">{a.userFullName}</p>
                    <p className="text-xs text-ink-500 truncate">{a.userEmail}</p>
                  </div>
                  <Badge>{ROLE_LABEL[a.role]}</Badge>
                </div>

                <div className="mt-3 rounded-xl bg-red-50 border border-red-100 px-3 py-2">
                  <p className="text-xs font-semibold text-red-700 uppercase">
                    {a.autoSuspended ? 'Suspended automatically' : 'Suspension reason'}
                  </p>
                  <p className="text-sm text-red-700 whitespace-pre-line break-words">
                    {a.suspensionReason ?? 'No reason recorded'}
                  </p>
                  <p className="text-xs text-red-600 mt-1">
                    {a.suspendedAt ? `Since ${day(a.suspendedAt)}` : 'Start date not recorded'}
                    {' · '}
                    {a.suspendedUntil ? `until ${day(a.suspendedUntil)}` : 'indefinite'}
                  </p>
                </div>

                <p className="text-xs font-semibold text-ink-700 uppercase mt-3">Appeal</p>
                <p className="text-sm text-ink-900 whitespace-pre-line break-words">"{a.text}"</p>
                <p className="text-xs text-ink-500 mt-1">Submitted {day(a.submittedAt)}</p>

                {a.history.length > 0 && (
                  <details className="mt-3">
                    <summary className="text-xs font-semibold text-ink-700 cursor-pointer">
                      Earlier appeals ({a.history.length})
                    </summary>
                    <ul className="mt-2 space-y-2">
                      {a.history.map(h => (
                        <li key={h.id} className="rounded-xl border border-ink-100 px-3 py-2">
                          <div className="flex items-center justify-between gap-2">
                            <span className="text-xs text-ink-500">{day(h.submittedAt)}</span>
                            <StatusBadge status={h.status} />
                          </div>
                          {h.suspensionReason && (
                            <p className="text-xs text-ink-500 mt-1 break-words">Against: {h.suspensionReason}</p>
                          )}
                          <p className="text-xs text-ink-700 mt-1 whitespace-pre-line break-words">"{h.text}"</p>
                          {h.adminNotes && (
                            <p className="text-xs text-ink-900 mt-1 break-words">Reply: {h.adminNotes}</p>
                          )}
                        </li>
                      ))}
                    </ul>
                  </details>
                )}

                <div className="flex gap-2 mt-3">
                  <Button className="flex-1 h-11 text-sm" disabled={busyId === a.id}
                    onClick={() => handleReinstate(a)}>
                    Reinstate
                  </Button>
                  <Button variant="outline" className="flex-1 h-11 text-sm" disabled={busyId === a.id}
                    onClick={() => setRejectingId(a.id)}>
                    Reject
                  </Button>
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>

      <PromptModal
        open={rejectingId !== null}
        title="Reject appeal"
        label="Reply (shown to the account — it may appeal again)"
        onCancel={() => setRejectingId(null)}
        onConfirm={handleReject}
      />
    </div>
  )
}
