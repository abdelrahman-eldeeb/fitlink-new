import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { adminApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { GymResponse } from '../../types'

export function AdminGyms() {
  const [pending, setPending] = useState<GymResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  // Replaces window.prompt() - see PromptModal.tsx for why: a native
  // dialog that's blocked or unavailable returns null with zero visible
  // feedback, which looks exactly like "the Reject button does nothing."
  const [rejectingGymId, setRejectingGymId] = useState<number | null>(null)

  function load() {
    adminApi.listPendingGyms().then(setPending).finally(() => setLoading(false))
  }
  useEffect(load, [])

  async function approve(gymId: number) {
    setBusyId(gymId)
    try {
      await adminApi.approveGym(gymId)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not approve.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleReject(reason: string) {
    if (rejectingGymId === null) return
    setBusyId(rejectingGymId)
    setError(null)
    try {
      await adminApi.rejectGym(rejectingGymId, { reason })
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reject.')
    } finally {
      setBusyId(null)
      setRejectingGymId(null)
    }
  }

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="Gyms" subtitle="Pending approval" showBack={false} />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {pending.length === 0 ? (
          <EmptyState icon="🏢" title="Nothing pending" />
        ) : (
          <div className="space-y-3 mt-3">
            {pending.map((g) => (
              <Card key={g.id}>
                <div className="flex justify-between items-start mb-3">
                  <div>
                    <p className="font-semibold text-ink-900">{g.businessName}</p>
                    <p className="text-xs text-ink-500">{g.city}</p>
                  </div>
                  <Badge tone={statusTone(g.approvalStatus)}>{g.approvalStatus}</Badge>
                </div>
                <div className="flex gap-2">
                  <Button className="flex-1 h-10" disabled={busyId === g.id} onClick={() => approve(g.id)}>
                    Approve
                  </Button>
                  <Button
                    variant="outline"
                    className="flex-1 h-10"
                    disabled={busyId === g.id}
                    onClick={() => setRejectingGymId(g.id)}
                  >
                    Reject
                  </Button>
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>

      <PromptModal
        open={rejectingGymId !== null}
        title="Reason for rejection"
        label="Reason"
        onCancel={() => setRejectingGymId(null)}
        onConfirm={handleReject}
      />
    </div>
  )
}
