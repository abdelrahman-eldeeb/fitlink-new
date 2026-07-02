import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import { ApiError } from '../../api/client'
import type { ClassScheduleResponse, GymResponse } from '../../types'

export function ClientGymDetail() {
  const { gymId } = useParams()
  const { profileId } = useAuth()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [registeringId, setRegisteringId] = useState<number | null>(null)

  useEffect(() => {
    if (!gymId) return
    gymsApi.getById(Number(gymId)).then(setGym)
    schedulesApi.listUpcoming(Number(gymId)).then(setClasses)
  }, [gymId])

  async function handleRegister(classScheduleId: number) {
    if (!profileId) return
    setRegisteringId(classScheduleId)
    setError(null)
    try {
      await schedulesApi.register(classScheduleId, { clientProfileId: profileId })
      const refreshed = await schedulesApi.listUpcoming(Number(gymId))
      setClasses(refreshed)
    } catch (err) {
      // A FULL class is a real, expected 409 here - the backend even
      // records the attempt for demand tracking, this isn't a bug.
      setError(err instanceof ApiError ? err.message : 'Could not register for this class.')
    } finally {
      setRegisteringId(null)
    }
  }

  if (!gym) return <Spinner />

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle={gym.city} />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        <p className="font-semibold text-ink-900 mt-4 mb-2">Upcoming Classes</p>
        {classes.length === 0 ? (
          <EmptyState icon="🗂️" title="No upcoming classes" />
        ) : (
          <div className="space-y-3">
            {classes.map((c) => (
              <Card key={c.id}>
                <div className="flex justify-between items-start">
                  <div>
                    <p className="font-semibold text-ink-900">{c.className}</p>
                    <p className="text-xs text-ink-500">
                      {new Date(c.classDate).toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}
                      {' · '}
                      {c.startTime.slice(0, 5)} - {c.endTime.slice(0, 5)}
                    </p>
                  </div>
                  <span className="text-xs font-semibold text-ink-500">
                    {c.availableSlots}/{c.totalSlots} open
                  </span>
                </div>
                <Button
                  fullWidth
                  className="mt-3 h-10"
                  disabled={c.availableSlots <= 0 || registeringId === c.id}
                  onClick={() => handleRegister(c.id)}
                >
                  {c.availableSlots <= 0 ? 'Class Full' : registeringId === c.id ? 'Registering…' : 'Register'}
                </Button>
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
