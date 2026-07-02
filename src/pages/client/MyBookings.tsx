import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PromptModal } from '../../components/PromptModal'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { disputesApi } from '../../api/admin'
import type { BookingResponse, DisputeResponse } from '../../types'

export function ClientMyBookings() {
  const { profileId, user } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [disputes, setDisputes] = useState<Record<number, DisputeResponse>>({})
  const [loading, setLoading] = useState(true)
  const [disputingId, setDisputingId] = useState<number | null>(null)
  const [disputeBookingId, setDisputeBookingId] = useState<number | null>(null)
  const [confirmation, setConfirmation] = useState<string | null>(null)

  useEffect(() => {
    if (!profileId) return
    bookingsApi.listForClient(profileId).then(async (list) => {
      setBookings(list)
      // Fetch dispute status for all confirmed bookings in parallel
      const resolved = await Promise.allSettled(
        list.filter(b => b.status === 'CONFIRMED').map(b =>
          disputesApi.getByBookingId(b.id).then(d => ({ bookingId: b.id, dispute: d }))
        )
      )
      const map: Record<number, DisputeResponse> = {}
      resolved.forEach(r => {
        if (r.status === 'fulfilled') {
          map[r.value.bookingId] = r.value.dispute
        }
      })
      setDisputes(map)
    }).finally(() => setLoading(false))
  }, [profileId])

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    setDisputingId(disputeBookingId)
    try {
      await disputesApi.raise({ bookingId: disputeBookingId, raisedByUserId: user.id, reason })
      setConfirmation('Dispute submitted - admin will review it.')
      setTimeout(() => setConfirmation(null), 3000)
    } finally {
      setDisputingId(null)
      setDisputeBookingId(null)
    }
  }

  return (
    <div>
      <TopHeader title="My Bookings" showBack={false} />
      <div className="px-5">
        {confirmation && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl px-4 py-3 mb-3">
            {confirmation}
          </div>
        )}
        {loading ? (
          <Spinner />
        ) : bookings.length === 0 ? (
          <EmptyState icon="📅" title="No bookings yet" description="Find a coach to book your first session." />
        ) : (
          <div className="space-y-3">
            {bookings.map((b) => {
              const dispute = disputes[b.id]
              return (
                <Card key={b.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">
                      {new Date(b.scheduledStart).toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}
                    </p>
                    <Badge tone={statusTone(b.status)}>{b.status}</Badge>
                  </div>
                  <p className="text-sm text-ink-500">
                    {new Date(b.scheduledStart).toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' })}
                    {' · '}
                    {b.sessionType === 'IN_PERSON' ? 'In Person' : 'Online'}
                  </p>
                  <p className="text-sm font-semibold text-teal-700 mt-1">EGP {b.price.toFixed(2)}</p>

                  {/* Dispute resolution notification */}
                  {dispute && dispute.resolvedAt && (
                    <div className={`mt-2 rounded-xl p-3 text-xs ${dispute.refundIssued ? 'bg-teal-50 border border-teal-100' : 'bg-amber-50 border border-amber-100'}`}>
                      <p className={`font-semibold ${dispute.refundIssued ? 'text-teal-700' : 'text-amber-700'}`}>
                        {dispute.refundIssued ? '✓ Dispute resolved — Refund issued' : '⚠️ Dispute resolved — No refund'}
                      </p>
                      {dispute.resolutionNotes && (
                        <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                      )}
                    </div>
                  )}

                  {/* Open dispute or report button */}
                  {b.status === 'CONFIRMED' && !dispute && (
                    <button
                      onClick={() => setDisputeBookingId(b.id)}
                      disabled={disputingId === b.id}
                      className="text-xs text-red-600 font-semibold mt-2"
                    >
                      Report a problem
                    </button>
                  )}
                  {b.status === 'CONFIRMED' && dispute && !dispute.resolvedAt && (
                    <p className="text-xs text-amber-600 font-medium mt-2">⏳ Dispute under review</p>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>

      <PromptModal
        open={disputeBookingId !== null}
        title="Report a problem"
        label="What went wrong with this session?"
        onCancel={() => setDisputeBookingId(null)}
        onConfirm={handleRaiseDispute}
      />
    </div>
  )
}
