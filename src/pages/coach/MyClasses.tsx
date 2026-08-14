import { useEffect, useState } from 'react'
import { CalendarDays } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import type { ClassScheduleResponse } from '../../types'

type Tab = 'upcoming' | 'pending' | 'completed'

function classStart(c: ClassScheduleResponse) { return new Date(`${c.classDate}T${c.startTime}`) }
function classEnd(c: ClassScheduleResponse)   { return new Date(`${c.classDate}T${c.endTime}`) }
function isPast(c: ClassScheduleResponse)     { return classEnd(c) < new Date() }
/** Started but not finished — the class the coach is standing in right now.
 *  Same definition the client's bookings page uses for its Pending tab. */
function isOngoing(c: ClassScheduleResponse) {
  const now = new Date()
  return classStart(c) <= now && classEnd(c) > now
}

function formatEGP(price: number | null) {
  return price == null ? 'Free' : `EGP ${Number(price).toFixed(2)}`
}

function formatWhen(c: ClassScheduleResponse) {
  const date = new Date(`${c.classDate}T${c.startTime}`)
  return `${date.toLocaleDateString(undefined, {
    weekday: 'short', month: 'short', day: 'numeric',
  })} · ${c.startTime}–${c.endTime}`
}

/** US-57d — a gym-affiliated coach's own view of the classes their gym put
 *  them on. Assignment is immediate: there is nothing to accept or decline,
 *  so this is a schedule to read rather than a queue to answer. A coach who
 *  can't take a class takes it up with the gym, which reassigns it. */
export function CoachMyClasses({ embedded = false }: { embedded?: boolean } = {}) {
  const { profileId } = useAuth()
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [tab, setTab] = useState<Tab>('upcoming')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)


  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    schedulesApi.listForCoach(profileId)
      .then(setClasses)
      .catch(() => setError('Could not load your classes.'))
      .finally(() => setLoading(false))
  }, [profileId])

  /* A deactivated class is dead to the coach either way, so it never shows.
     The three tabs partition the rest by the clock: not started, running now,
     finished. Upcoming used to include a class already in progress, which put
     the one happening right now at the bottom of a list of future ones. */
  const active = classes.filter(c => c.isActive !== false)
  const upcoming = active.filter(c => !isPast(c) && !isOngoing(c))
    .sort((a, b) => classEnd(a).getTime() - classEnd(b).getTime())
  const ongoing = active.filter(isOngoing)
    .sort((a, b) => classEnd(a).getTime() - classEnd(b).getTime())
  const completed = active.filter(isPast)
  const shown = tab === 'upcoming' ? upcoming : tab === 'pending' ? ongoing : completed

  return (
    <div>
      {!embedded && (
        <TopHeader title="My Classes" subtitle="Classes your gym assigned to you" showBack={false} />
      )}
      <div className={embedded ? '' : 'px-5 pb-6'}>

        {error && (
          <div className="bg-red-50 border border-red-100 text-red-700 text-sm rounded-xl
                          px-4 py-3 mb-3">{error}</div>
        )}

        <div className="flex gap-2 mb-4">
          {(['upcoming', 'pending', 'completed'] as Tab[]).map(t => (
            <button key={t} onClick={() => setTab(t)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                tab === t
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t === 'upcoming' ? `Upcoming${upcoming.length ? ` (${upcoming.length})` : ''}`
                : t === 'pending' ? `Pending${ongoing.length ? ` (${ongoing.length})` : ''}`
                : 'Completed'}
            </button>
          ))}
        </div>

        {loading ? (
          <SkeletonList rows={3} />
        ) : shown.length === 0 ? (
          <EmptyState
            icon={<CalendarDays className="w-6 h-6 text-brand" />}
            title={tab === 'upcoming' ? 'No upcoming classes'
              : tab === 'pending' ? 'No ongoing classes'
              : 'No completed classes'}
            description={tab === 'upcoming'
              ? 'Classes your gym assigns you will show up here.'
              : tab === 'pending'
                ? 'A class you are in the middle of running shows here until it ends.'
                : 'Classes you have run will be listed here.'}
          />
        ) : (
          <div className="space-y-3">
            {shown.map(c => {
              return (
                <Card key={c.id}>
                  {/* No status badge: every class here is one the gym put this
                      coach on, and there is nothing for them to answer. */}
                  <div className="min-w-0">
                    <p className="font-semibold text-ink-900 truncate">{c.className}</p>
                    <p className="text-xs text-ink-500 mt-0.5">{formatWhen(c)}</p>
                    {c.gymName && <p className="text-xs text-ink-500">{c.gymName}</p>}
                  </div>

                  <div className="flex gap-4 mt-2 text-xs text-ink-500">
                    <span>{c.totalSlots - c.availableSlots}/{c.totalSlots} booked</span>
                    <span>{formatEGP(c.priceEgp)}</span>
                  </div>

                </Card>
              )
            })}
          </div>
        )}
      </div>
    </div>
  )
}
