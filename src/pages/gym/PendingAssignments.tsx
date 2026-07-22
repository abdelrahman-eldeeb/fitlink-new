import { useEffect, useState } from 'react'
import { Shuffle, Check } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { ClientPackageResponse, BookingResponse, CoachPackageResponse } from '../../types'

export function GymPendingAssignments() {
  const { profileId } = useAuth()
  const [packages, setPackages] = useState<ClientPackageResponse[]>([])
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [gymPackages, setGymPackages] = useState<CoachPackageResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [assigningPackage, setAssigningPackage] = useState<ClientPackageResponse | null>(null)

  function load() {
    if (!profileId) return
    packagesApi.listPendingAssignmentsForGym(profileId).then(setPackages).catch(() => {})
    bookingsApi.listPendingAssignmentsForGym(profileId).then(setBookings).catch(() => {})
    packagesApi.listGymUsePackages(profileId).then(setGymPackages).catch(() => {})
  }
  useEffect(load, [profileId])

  async function handleAssignPackage(coachPackageId: number) {
    if (!assigningPackage) return
    setBusyId(`pkg-${assigningPackage.id}`)
    try {
      await packagesApi.assignCoach(assigningPackage.id, { coachPackageId })
      setAssigningPackage(null)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not assign a coach.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleConfirmBooking(bookingId: number) {
    setBusyId(`booking-${bookingId}`)
    try {
      await bookingsApi.confirmAssignment(bookingId)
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
                  <Button className="h-9 px-4 text-sm mt-2" disabled={busyId === `pkg-${p.id}`}
                    onClick={() => setAssigningPackage(p)}>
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
                  <p className="text-xs text-ink-500">
                    with coach #{b.coachProfileId} ·{' '}
                    {new Date(b.scheduledStart).toLocaleString(undefined, {
                      weekday: 'short', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit',
                    })}
                  </p>
                  <Button className="h-9 px-4 text-sm mt-2" disabled={busyId === `booking-${b.id}`}
                    onClick={() => handleConfirmBooking(b.id)}>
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
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl max-h-[80vh] overflow-y-auto">
            <p className="font-bold text-ink-900 mb-3">Assign a coach for {assigningPackage.packageName}</p>
            <div className="space-y-2 mb-4">
              {gymPackages.map(gp => (
                <button key={gp.id} onClick={() => handleAssignPackage(gp.id)}
                  disabled={busyId === `pkg-${assigningPackage.id}`}
                  className="w-full text-left p-3 rounded-xl border border-ink-200 hover:border-teal-500 hover:bg-teal-50">
                  <p className="text-sm font-medium text-ink-900">Coach #{gp.coachProfileId} — {gp.name}</p>
                  <p className="text-xs text-ink-500">
                    {gp.packageType === 'SESSION_COUNT' ? `${gp.sessionCount} sessions` : `${gp.durationDays} days access`}
                  </p>
                </button>
              ))}
            </div>
            <Button fullWidth variant="outline" onClick={() => setAssigningPackage(null)}>Cancel</Button>
          </div>
        </div>
      )}
    </div>
  )
}
