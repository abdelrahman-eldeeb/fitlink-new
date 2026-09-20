import { useCallback, useEffect, useState } from 'react'
import { Check, Shuffle } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '../../components/Button'
import { SelectField } from '../../components/Fields'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { useFormat } from '../../lib/format'
import { bookingsApi } from '../../api/bookings'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { BookingResponse, CoachProfileResponse } from '../../types'

/**
 * A suspended gym still picks the coach for package sessions waiting for one
 * (owner decision 2026-09-20: a paid package gets finished), including a coach
 * whose in-person selling the suspension paused. The server lets a suspended
 * gym reach exactly these calls and shows it package sessions only
 * (SuspendedAccountAccess, BookingController), so this renders nothing unless
 * there is one to assign.
 */
export function SuspendedGymPackageSessions() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const { showToast } = useToast()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [choice, setChoice] = useState<Record<number, string>>({})
  const [busyId, setBusyId] = useState<number | null>(null)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    if (!profileId) return
    bookingsApi.listPendingAssignmentsForGym(profileId)
      .then(setBookings)
      .catch(() => setError(t('auth.suspended.staff.packageSessionsFailed')))
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches).catch(() => {})
  }, [profileId, t])

  useEffect(() => { load() }, [load])

  async function assign(booking: BookingResponse) {
    const chosen = choice[booking.id] ? Number(choice[booking.id]) : booking.coachProfileId
    setBusyId(booking.id)
    setError(null)
    try {
      if (chosen === booking.coachProfileId) await bookingsApi.confirmAssignment(booking.id)
      else await bookingsApi.reassignCoach(booking.id, chosen)
      showToast(t('auth.suspended.staff.sessionAssigned'))
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.assignments.confirmFailed'))
    } finally {
      setBusyId(null)
    }
  }

  if (bookings.length === 0 && !error) return null

  return (
    <div className="bg-surface border border-ink-100 rounded-2xl px-4 py-4 text-start space-y-3">
      <div>
        <p className="text-sm font-semibold text-ink-900 inline-flex items-center gap-1.5">
          <Shuffle className="w-4 h-4 text-brand" /> {t('auth.suspended.staff.packageSessions')}
        </p>
        <p className="text-xs text-ink-500 mt-1">{t('auth.suspended.staff.packageSessionsHint')}</p>
      </div>
      {error && (
        <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3" role="alert">
          {error}
        </div>
      )}
      {bookings.map(b => {
        const selected = choice[b.id] ?? String(b.coachProfileId)
        const keeping = Number(selected) === b.coachProfileId
        return (
          <div key={b.id} className="border-t border-ink-100 pt-3">
            <p className="text-sm font-semibold text-ink-900">{b.clientFullName}</p>
            <p className="text-xs text-ink-500 mb-2">
              {fmt.date(b.scheduledStart, {
                weekday: 'short', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit',
              })}
            </p>
            <SelectField label={t('gym.assignments.coach')} value={selected}
              onChange={e => setChoice(prev => ({ ...prev, [b.id]: e.target.value }))}>
              {!coaches.some(c => c.id === b.coachProfileId) && (
                <option value={b.coachProfileId}>{`#${b.coachProfileId}`}</option>
              )}
              {coaches.map(c => <option key={c.id} value={c.id}>{c.fullName}</option>)}
            </SelectField>
            <Button className="h-11 px-4 text-sm mt-2" fullWidth loading={busyId === b.id}
              disabled={busyId !== null} onClick={() => assign(b)}>
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" />
                {keeping ? t('auth.suspended.staff.keepCoach') : t('auth.suspended.staff.moveToCoach')}
              </span>
            </Button>
          </div>
        )
      })}
    </div>
  )
}
