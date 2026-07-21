import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { bookingsApi } from '../api/bookings'
import { disputesApi } from '../api/admin'
import type { BookingResponse } from '../types'

function isPast(str: string) { return new Date(str) < new Date() }

function getDone(key: string): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(key) ?? '[]')) }
  catch { return new Set() }
}
function markDone(key: string, id: number) {
  const s = getDone(key); s.add(id)
  localStorage.setItem(key, JSON.stringify([...s]))
}

/**
 * "How did your session go?" prompt for a session that ended but hasn't
 * been marked completed or disputed yet. Shared between the client and
 * coach Home pages (and mirrors the same logic each role's My Bookings
 * page already has, keyed to the same localStorage "done" set so a
 * session acknowledged on Home won't re-prompt on My Bookings or vice
 * versa).
 */
export function usePostSessionPrompt(bookings: BookingResponse[], doneKey: string, reload: () => void) {
  const { user } = useAuth()
  const [promptBooking, setPromptBooking] = useState<BookingResponse | null>(null)
  const [disputeBookingId, setDisputeBookingId] = useState<number | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [toast, setToast] = useState<string | null>(null)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  useEffect(() => {
    const done = getDone(doneKey)
    const needsPrompt = bookings.find(
      (b) => b.status === 'CONFIRMED' && isPast(b.scheduledEnd) && !done.has(b.id)
    )
    setPromptBooking(needsPrompt ?? null)
  }, [bookings, doneKey])

  async function handleComplete(bookingId: number) {
    setBusyId(`complete-${bookingId}`)
    try {
      await bookingsApi.complete(bookingId)
      markDone(doneKey, bookingId)
      setPromptBooking(null)
      showToast('Session marked as completed ✓')
      reload()
    } catch (e: any) {
      showToast(e?.message || 'Could not mark as completed.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleRaiseDispute(reason: string) {
    if (!user || disputeBookingId === null) return
    const id = disputeBookingId
    setDisputeBookingId(null)
    markDone(doneKey, id)
    if (promptBooking?.id === id) setPromptBooking(null)
    try {
      await disputesApi.raise({ bookingId: id, raisedByUserId: user.id, reason })
      showToast('Issue reported.')
      reload()
    } catch {
      showToast('Could not submit issue.')
    }
  }

  return {
    promptBooking, setPromptBooking,
    disputeBookingId, setDisputeBookingId,
    busyId, toast,
    handleComplete, handleRaiseDispute,
  }
}
