import { useEffect, useState } from 'react'
import { Building2 } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge, statusTone } from '../../components/Badge'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { adminApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { GymResponse } from '../../types'
import { safeExternalUrl } from '../../lib/safeUrl'

type ModalMode = { type: 'reject'; gymId: number } | null

/** One label/value row in the expanded gym profile. Blanks are dropped rather
 *  than rendered as empty rows. */
function GymField({ label, value }: { label: string; value: string | null | undefined }) {
  if (value == null || value === '') return null
  return (
    <div className="flex justify-between gap-3 py-1.5 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500 flex-shrink-0">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-end">{value}</span>
    </div>
  )
}

export function AdminGyms() {
  const [pending, setPending] = useState<GymResponse[]>([])
  const [expandedId, setExpandedId] = useState<number | null>(null)
  const { showToast } = useToast()
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [modal, setModal] = useState<ModalMode>(null)

  function load() {
    adminApi.listPendingGyms().then(setPending)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : 'Could not load pending gyms.'))
      .finally(() => setLoading(false))
  }
  useEffect(load, [])

  async function approve(gymId: number) {
    setBusyId(gymId)
    setError(null)
    try {
      await adminApi.approveGym(gymId)
      showToast('Gym approved')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not approve.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleModalConfirm(reason: string) {
    if (!modal) return
    setBusyId(modal.gymId)
    setError(null)
    try {
      await adminApi.rejectGym(modal.gymId, { reason })
      showToast('Gym rejected')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reject.')
    } finally {
      setBusyId(null)
      setModal(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="Gyms" subtitle="Pending approval" showBack={false} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="Gyms" subtitle="Pending approval" showBack={false} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); load() }} />}
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {pending.length === 0 ? (
          <EmptyState
            icon={<Building2 className="w-6 h-6 text-brand" />}
            title="Nothing pending"
            description="All gym registrations have been reviewed."
          />
        ) : (
          <div className="space-y-3 mt-3">
            {pending.map((g) => (
              <Card key={g.id}>
                <div className="flex justify-between items-start mb-2">
                  <div>
                    <p className="font-semibold text-ink-900">{g.businessName}</p>
                    <p className="text-xs text-ink-500">
                      {[g.area, g.city, g.governorate].filter(Boolean).join(', ')}
                    </p>
                    {safeExternalUrl(g.googleMapsUrl) && (
                      <a
                        href={safeExternalUrl(g.googleMapsUrl) ?? undefined}
                        target="_blank"
                        rel="noreferrer"
                        className="text-xs text-brand font-medium"
                      >
                        View on Maps →
                      </a>
                    )}
                  </div>
                  <Badge tone={statusTone(g.approvalStatus)}>{g.approvalStatus}</Badge>
                </div>

                {/* The approve/reject decision was being made off a name and a
                    city line. Expanding shows the rest of what the gym filed. */}
                <button
                  type="button"
                  onClick={() => setExpandedId(expandedId === g.id ? null : g.id)}
                  className="text-xs font-semibold text-brand mb-2"
                >
                  {expandedId === g.id ? 'Hide profile' : 'View profile'}
                </button>

                {expandedId === g.id && (
                  <div className="mb-3 rounded-card border border-ink-100 px-3 py-2">
                    {g.coverImage && (
                      <img
                        src={g.coverImage}
                        alt={g.businessName}
                        loading="lazy"
                        decoding="async"
                        className="w-full h-32 object-cover rounded-xl mb-2"
                      />
                    )}
                    <GymField label="Business name" value={g.businessName} />
                    <GymField label="Building" value={g.buildingNumber} />
                    <GymField label="Street" value={g.streetName} />
                    <GymField label="Area / District" value={g.area} />
                    <GymField label="City" value={g.city} />
                    <GymField label="Governorate" value={g.governorate} />
                    <GymField label="Bio" value={g.bio} />
                    <GymField
                      label="Rating"
                      value={g.averageRating != null
                        ? `${g.averageRating} (${g.ratingCount})`
                        : 'Not rated yet'}
                    />
                    <GymField
                      label="Auto-assign coaches"
                      value={g.autoAssignCoaches ? 'Yes' : 'No'}
                    />
                    {g.pendingRejectionReason && (
                      <GymField label="Rejection reason" value={g.pendingRejectionReason} />
                    )}
                  </div>
                )}

                <div className="flex gap-2">
                  <Button
                    className="flex-1 h-10"
                    disabled={busyId === g.id}
                    onClick={() => approve(g.id)}
                  >
                    Approve
                  </Button>
                  <Button
                    variant="outline"
                    className="flex-1 h-10"
                    disabled={busyId === g.id}
                    onClick={() => setModal({ type: 'reject', gymId: g.id })}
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
        open={modal !== null}
        title="Reason for rejection"
        label="Reason (shown to the gym manager)"
        onCancel={() => setModal(null)}
        onConfirm={handleModalConfirm}
      />
    </div>
  )
}
