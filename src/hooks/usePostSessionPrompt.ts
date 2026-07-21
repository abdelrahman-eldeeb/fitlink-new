import { useEffect, useState } from 'react'
import { useAuth } from '../context/AuthContext'
import { bookingsApi } from '../api/bookings'
import { disputesApi } from '../api/admin'
import { ratingsApi } from '../api/ratings'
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
 * been marked completed or disputed yet. Lives at the layout level (not a
 * specific page) so it stays visible across navigation until the coach/
 * client presses one of its buttons - not just while they happen to be on
 * Home or My Bookings. Keyed to the same localStorage "done" set each
 * role's My Bookings page already uses for its own card-level actions, so
 * acknowledging it here won't leave a stale "Report a problem" available
 * there, and vice versa.
 */
export function usePostSessionPrompt(
  profileId: number | null,
  doneKey: string,
  listBookings: (profileId: number) => Promise<BookingResponse[]>,
  role: 'CLIENT' | 'COACH' = 'COACH',
) {
  const { user } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [promptBooking, setPromptBooking] = useState<BookingResponse | null>(null)
  const [disputeBookingId, setDisputeBookingId] = useState<number | null>(null)
  const [ratingBooking, setRatingBooking] = useState<BookingResponse | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [toast, setToast] = useState<string | null>(null)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  function reload() {
    if (!profileId) return
    listBookings(profileId).then(setBookings).catch(() => {})
  }

  useEffect(reload, [profileId])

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
      await bookingsApi.complete(bookingId, role)
      markDone(doneKey, bookingId)
      const completed = promptBooking
      setPromptBooking(null)
      showToast('Session marked as completed')
      // US-13a — only the client rates the coach; step into the rating
      // screen instead of just dismissing.
      if (role === 'CLIENT' && completed) {
        setRatingBooking(completed)
      }
      reload()
    } catch (e: any) {
      showToast(e?.message || 'Could not mark as completed.')
    } finally {
      setBusyId(null)
    }
  }

  async function submitRating(stars: number, reviewText: string) {
    if (!ratingBooking || !profileId) return
    setBusyId(`rate-${ratingBooking.id}`)
    try {
      await ratingsApi.submitCoachRating(ratingBooking.id, {
        clientProfileId: profileId, stars, reviewText: reviewText || null,
      })
      showToast('Thanks for your rating!')
      setRatingBooking(null)
    } catch (e: any) {
      showToast(e?.message || 'Could not submit rating.')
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
    ratingBooking, setRatingBooking,
    busyId, toast, role,
    handleComplete, handleRaiseDispute, submitRating,
  }
}
