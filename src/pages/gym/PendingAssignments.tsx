import { useEffect, useState } from 'react'
import { Shuffle, Check } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { bookingsApi } from '../../api/bookings'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { ClientPackageResponse, BookingResponse, CoachPackageResponse, CoachProfileResponse } from '../../types'

export function GymPendingAssignments() {
  const { profileId } = useAuth()
  const [packages, setPackages] = useState<ClientPackageResponse[]>([])
  const { showToast } = useToast()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [gymPackages, setGymPackages] = useState<CoachPackageResponse[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [assigningPackage, setAssigningPackage] = useState<ClientPackageResponse | null>(null)
  const [packageCoachChoice, setPackageCoachChoice] = useState('')
  const [bookingCoachChoice, setBookingCoachChoice] = useState<Record<number, string>>({})

  function coachName(coachProfileId: number) {
    return coaches.find(c => c.id === coachProfileId)?.fullName ?? `Coach #${coachProfileId}`
  }

  function load() {
    if (!profileId) return
    packagesApi.listPendingAssignmentsForGym(profileId).then(setPackages).catch(() => {})
    bookingsApi.listPendingAssignmentsForGym(profileId).then(setBookings).catch(() => {})
    packagesApi.listGymUsePackages(profileId).then(setGymPackages).catch(() => {})
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches).catch(() => {})
  }
  useEffect(load, [profileId])

  async function handleAssignPackage() {
    if (!assigningPackage || !packageCoachChoice) return
    setBusyId(`pkg-${assigningPackage.id}`)
    try {
      await packagesApi.assignCoach(assigningPackage.id, { coachPackageId: Number(packageCoachChoice) })
      showToast('Coach assigned')
      setAssigningPackage(null)
      setPackageCoachChoice('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not assign a coach.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleConfirmBooking(booking: BookingResponse) {
    const chosen = bookingCoachChoice[booking.id]
    const chosenId = chosen ? Number(chosen) : booking.coachProfileId
    setBusyId(`booking-${booking.id}`)
    setError(null)
    try {
      if (chosenId === booking.coachProfileId) {
        await bookingsApi.confirmAssignment(booking.id)
      } else {
        await bookingsApi.reassignCoach(booking.id, chosenId)
      }
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not confirm.')
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      <TopHeader title="Random Assignments" subtitle="Clients who let you pick their coach" showBack={false} />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <div>
          <p className="font-semibold text-ink-900 mb-2">Packages</p>
          {packages.length === 0 ? (
            <EmptyState icon={<Shuffle className="w-6 h-6 text-teal-600" />} title="No pending package assignments" />
          ) : (
            <div className="space-y-2">
              {packages.map(p => (
                <Card key={p.id}>
                  <p className="font-semibold text-ink-900">{p.packageName}</p>
                  <p className="text-xs text-ink-500">
                    Currently defaults to {p.coachName} · {p.sessionsRemaining ?? '∞'} sessions
                  </p>
                  <Button className="h-11 px-4 text-sm mt-2" disabled={busyId === `pkg-${p.id}`}
                    onClick={() => { setAssigningPackage(p); setPackageCoachChoice('') }}>
                    Assign a coach
                  </Button>
                </Card>
              ))}
            </div>
          )}
        </div>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Sessions</p>
          {bookings.length === 0 ? (
            <EmptyState icon={<Shuffle className="w-6 h-6 text-teal-600" />} title="No pending session assignments" />
          ) : (
            <div className="space-y-2">
              {bookings.map(b => (
                <Card key={b.id}>
                  <p className="font-semibold text-ink-900">{b.clientFullName}</p>
                  <p className="text-xs text-ink-500 mb-2">
                    Currently {coachName(b.coachProfileId)} ·{' '}
                    {new Date(b.scheduledStart).toLocaleString(undefined, {
                      weekday: 'short', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit',
                    })}
                  </p>
                  <SelectField label="Coach" value={bookingCoachChoice[b.id] ?? String(b.coachProfileId)}
                    onChange={e => setBookingCoachChoice(prev => ({ ...prev, [b.id]: e.target.value }))}>
                    {coaches.map(c => <option key={c.id} value={c.id}>{c.fullName}</option>)}
                  </SelectField>
                  <Button className="h-11 px-4 text-sm mt-2" disabled={busyId === `booking-${b.id}`}
                    onClick={() => handleConfirmBooking(b)}>
                    {busyId === `booking-${b.id}` ? 'Confirming…' : (
                      <span className="inline-flex items-center justify-center gap-1.5">
                        <Check className="w-4 h-4" /> Confirm
                      </span>
                    )}
                  </Button>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>

      {assigningPackage && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-3">Assign a coach for {assigningPackage.packageName}</p>
            <SelectField label="Coach" value={packageCoachChoice}
              onChange={e => setPackageCoachChoice(e.target.value)}>
              <option value="">Choose a coach…</option>
              {gymPackages.map(gp => (
                <option key={gp.id} value={gp.id}>{coachName(gp.coachProfileId)} — {gp.name}</option>
              ))}
            </SelectField>
            <div className="flex gap-3 mt-4">
              <Button fullWidth variant="outline"
                onClick={() => { setAssigningPackage(null); setPackageCoachChoice('') }}>
                Cancel
              </Button>
              <Button fullWidth disabled={!packageCoachChoice || busyId === `pkg-${assigningPackage.id}`}
                onClick={handleAssignPackage}>
                {busyId === `pkg-${assigningPackage.id}` ? 'Saving…' : 'Confirm'}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
