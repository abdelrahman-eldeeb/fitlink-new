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
import type { CoachProfileResponse } from '../../types'

type ModalMode = { type: 'reject' | 'revenueShare'; coachProfileId: number } | null

export function AdminCoaches() {
  const [pending, setPending] = useState<CoachProfileResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [modal, setModal] = useState<ModalMode>(null)

  function load() {
    adminApi.listPendingCoaches().then(setPending).finally(() => setLoading(false))
  }
  useEffect(load, [])

  async function approve(coachProfileId: number) {
    setBusyId(coachProfileId)
    try {
      await adminApi.approveCoach(coachProfileId)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not approve.')
    } finally {
      setBusyId(null)
    }
  }

  // Replaces the old window.prompt()-based reject() and setRevenueShare()
  // functions - those silently did nothing if the native dialog was
  // blocked, which is exactly the bug being fixed here. Both actions now
  // open the same in-app PromptModal and resolve through one handler.
  async function handleModalConfirm(value: string) {
    if (!modal) return
    setBusyId(modal.coachProfileId)
    setError(null)
    try {
      if (modal.type === 'reject') {
        await adminApi.rejectCoach(modal.coachProfileId, { reason: value })
        load()
      } else {
        await adminApi.setGymRevenueShare(modal.coachProfileId, { percentage: Number(value) })
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Action failed.')
    } finally {
      setBusyId(null)
      setModal(null)
    }
  }

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="Coaches" subtitle="Pending approval" showBack={false} />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {pending.length === 0 ? (
          <EmptyState icon="🧑‍🏫" title="Nothing pending" description="All coach applications have been reviewed." />
        ) : (
          <div className="space-y-3 mt-3">
            {pending.map((c) => (
              <Card key={c.id}>
                <div className="flex justify-between items-start mb-2">
                  <div>
                    <p className="font-semibold text-ink-900">{c.fullName}</p>
                    <p className="text-xs text-ink-500">{c.city}</p>
                  </div>
                  <Badge tone={statusTone(c.approvalStatus)}>{c.approvalStatus}</Badge>
                </div>
                {c.bio && <p className="text-sm text-ink-700 mb-3">{c.bio}</p>}
                <div className="flex gap-2">
                  <Button className="flex-1 h-10" disabled={busyId === c.id} onClick={() => approve(c.id)}>
                    Approve
                  </Button>
                  <Button
                    variant="outline"
                    className="flex-1 h-10"
                    disabled={busyId === c.id}
                    onClick={() => setModal({ type: 'reject', coachProfileId: c.id })}
                  >
                    Reject
                  </Button>
                </div>
                <button
                  onClick={() => setModal({ type: 'revenueShare', coachProfileId: c.id })}
                  className="text-xs text-ink-500 font-semibold mt-2"
                >
                  Set gym revenue share…
                </button>
              </Card>
            ))}
          </div>
        )}
      </div>

      <PromptModal
        open={modal !== null}
        title={modal?.type === 'reject' ? 'Reason for rejection' : 'Gym revenue share %'}
        label={modal?.type === 'reject' ? 'Reason' : 'Percentage (e.g. 20)'}
        inputType={modal?.type === 'revenueShare' ? 'number' : 'text'}
        onCancel={() => setModal(null)}
        onConfirm={handleModalConfirm}
      />
    </div>
  )
}
