import { useEffect, useState } from 'react'
import { useFormat } from '../lib/format'
import { useTranslation } from 'react-i18next'
import { CalendarClock } from 'lucide-react'
import { Button } from './Button'
import { Dialog } from './Dialog'
import { bookingsApi } from '../api/bookings'
import { rescheduleApi } from '../api/reschedule'
import { ApiError } from '../api/client'
import { OutstandingDebtModal } from './OutstandingDebtModal'
import { isUnpaidFeeError } from '../lib/blockingErrors'
import type { AvailabilitySlotResponse, BookingResponse, RescheduleRequestResponse, RescheduleRequester } from '../types'

/* Takes the locale-bound formatter rather than reaching for the browser's
   locale, so slot labels follow the language the user picked. */
function formatSlot(fmt: ReturnType<typeof useFormat>, date: string, start: string, end: string) {
  return `${fmt.date(`${date}T${start}`, { weekday: 'short', month: 'short', day: 'numeric' })} · ${start.slice(0, 5)}–${end.slice(0, 5)}`
}

/** US-60a/US-60b — request/approve/reject a new time for a confirmed
 *  booking. Reused on both the client and coach My Bookings pages;
 *  `myRole` and `myProfileId` say who's viewing it. */
export function RescheduleWidget({ booking, myRole, myProfileId, onChanged }: {
  booking: BookingResponse
  myRole: RescheduleRequester
  myProfileId: number
  onChanged?: () => void
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [pending, setPending] = useState<RescheduleRequestResponse | null>(null)
  const [feeBlocked, setFeeBlocked] = useState(false)
  const [pickerOpen, setPickerOpen] = useState(false)
  const [slots, setSlots] = useState<AvailabilitySlotResponse[]>([])
  const [busy, setBusy] = useState(false)
  const [error, setError] = useState<string | null>(null)

  function load() {
    rescheduleApi.listForBooking(booking.id).then(list => {
      setPending(list.find(r => r.status === 'PENDING') ?? null)
    }).catch(() => {})
  }
  useEffect(load, [booking.id])

  async function openPicker() {
    setError(null)
    try {
      const all = await bookingsApi.listUpcomingSlots(booking.coachProfileId)
      setSlots(all.filter(s => !s.isBooked))
      setPickerOpen(true)
    } catch {
      setError(t('reschedule.loadFailed'))
    }
  }

  async function handlePropose(slotId: number) {
    setBusy(true); setError(null)
    try {
      await rescheduleApi.propose(booking.id, {
        proposedSlotId: slotId, requestedBy: myRole, requesterProfileId: myProfileId,
      })
      setPickerOpen(false)
      load()
      onChanged?.()
    } catch (err) {
      // Only a client can be refused for owing money.
      if (isUnpaidFeeError(err)) { setPickerOpen(false); setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : t('reschedule.requestFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function handleApprove() {
    if (!pending) return
    setBusy(true); setError(null)
    try {
      await rescheduleApi.approve(pending.id, myProfileId, myRole,
        pending.priceDifference > 0 ? 'VISA' : undefined)
      load()
      onChanged?.()
    } catch (err) {
      // A client in debt can't accept a new time either (ClientDebtGuard).
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : t('reschedule.approveFailed'))
    } finally {
      setBusy(false)
    }
  }

  async function handleReject() {
    if (!pending) return
    setBusy(true); setError(null)
    try {
      await rescheduleApi.reject(pending.id, myProfileId, myRole)
      load()
      onChanged?.()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('reschedule.rejectFailed'))
    } finally {
      setBusy(false)
    }
  }

  return (
    <div>
      {error && <p className="text-xs text-red-600 mt-1">{error}</p>}

      {!pending && (
        <button onClick={openPicker} className="text-xs text-brand font-semibold inline-flex items-center gap-1 mt-2">
          <CalendarClock className="w-3.5 h-3.5" /> {t('reschedule.request')}
        </button>
      )}

      {pending && pending.requestedBy === myRole && (
        <p className="text-xs text-amber-600 font-medium mt-2">
          Reschedule proposed to {formatSlot(fmt, pending.proposedSlotDate, pending.proposedStartTime, pending.proposedEndTime)}
          {' — waiting for a response.'}
        </p>
      )}

      {pending && pending.requestedBy !== myRole && (
        <div className="mt-2 bg-amber-50 border border-amber-100 rounded-xl p-3">
          <p className="text-xs font-semibold text-amber-700">
            New time proposed: {formatSlot(fmt, pending.proposedSlotDate, pending.proposedStartTime, pending.proposedEndTime)}
            {' · '}{t(pending.proposedDeliveryMode === 'ONLINE' ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
          </p>
          {pending.priceDifference !== 0 && (
            <p className="text-xs text-amber-700 mt-0.5">
              {pending.priceDifference > 0
                ? `Costs EGP ${pending.priceDifference} more — approving takes card payment.`
                : `EGP ${Math.abs(pending.priceDifference)} comes back as credit.`}
            </p>
          )}
          <div className="flex gap-3 mt-2">
            <button onClick={handleApprove} disabled={busy} className="text-xs text-brand font-semibold">
              {busy ? t('common.saving') : t('reschedule.approve')}
            </button>
            <button onClick={handleReject} disabled={busy} className="text-xs text-red-600 font-semibold">
              {t('common.reject')}
            </button>
          </div>
        </div>
      )}

      {pickerOpen && (
        <Dialog label={t('reschedule.pickNewTime')} onClose={() => setPickerOpen(false)}
          className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-6 shadow-xl max-h-[70vh] overflow-y-auto">
            <p className="font-bold text-ink-900 mb-3">{t('reschedule.pickNewTime')}</p>
            {slots.length === 0 ? (
              <p className="text-sm text-ink-500">{t('reschedule.noOpenSlots')}</p>
            ) : (
              <div className="space-y-2">
                {slots.map(s => (
                  <button key={s.id} disabled={busy} onClick={() => handlePropose(s.id)}
                    className="w-full text-start px-4 py-3 rounded-xl border border-ink-200 text-sm font-medium text-ink-900
                               hover:border-border-brand hover:bg-surface-tint-1 transition-colors">
                    <span className="block">{formatSlot(fmt, s.slotDate, s.startTime, s.endTime)}</span>
                    {/* Mode is visible before proposing: switching between
                        online and in-person changes what the session costs. */}
                    <span className={`inline-block text-[11px] font-medium px-2 py-0.5 rounded-full mt-1 ${
                      s.deliveryMode === 'ONLINE'
                        ? 'text-brand bg-surface-tint-1'
                        : 'text-ink-600 bg-ink-100'
                    }`}>
                      {t(s.deliveryMode === 'ONLINE' ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
                    </span>
                  </button>
                ))}
              </div>
            )}
            <Button fullWidth variant="outline" className="mt-4" onClick={() => setPickerOpen(false)}>
              {t('common.cancel')}
            </Button>
          </div>
        </Dialog>
      )}
      <OutstandingDebtModal open={feeBlocked} onDismiss={() => setFeeBlocked(false)} />
    </div>
  )
}
