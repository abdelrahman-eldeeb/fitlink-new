import { useEffect, useState } from 'react'
import { CalendarDays, Check, X } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Badge } from '../../components/Badge'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import { ApiError } from '../../api/client'
import type { ClassScheduleResponse } from '../../types'

type Tab = 'upcoming' | 'completed'

function classEnd(c: ClassScheduleResponse) { return new Date(`${c.classDate}T${c.endTime}`) }
function isPast(c: ClassScheduleResponse)   { return classEnd(c) < new Date() }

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
 *  them on. Upcoming ones can be accepted or declined; declining unassigns
 *  the coach server-side, so the class simply disappears from this list. */
export function CoachMyClasses() {
  const { profileId } = useAuth()
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [tab, setTab] = useState<Tab>('upcoming')
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState<number | null>(null)
  const [toast, setToast] = useState<string | null>(null)
  const [error, setError] = useState<string | null>(null)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    schedulesApi.listForCoach(profileId)
      .then(setClasses)
      .catch(() => setError('Could not load your classes.'))
      .finally(() => setLoading(false))
  }, [profileId])

  // A deactivated class is dead to the coach either way, so it never shows.
  const active = classes.filter(c => c.isActive !== false)
  const upcoming = active.filter(c => !isPast(c))
    .sort((a, b) => classEnd(a).getTime() - classEnd(b).getTime())
  const completed = active.filter(isPast)
  const shown = tab === 'upcoming' ? upcoming : completed

  async function handleAccept(c: ClassScheduleResponse) {
    if (!profileId) return
    setBusyId(c.id)
    setError(null)
    try {
      const updated = await schedulesApi.acceptAssignment(profileId, c.id)
      setClasses(prev => prev.map(x => (x.id === c.id ? updated : x)))
      showToast(`Accepted "${c.className}".`)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not accept this class.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleReject(c: ClassScheduleResponse) {
    if (!profileId) return
    setBusyId(c.id)
    setError(null)
    try {
      await schedulesApi.rejectAssignment(profileId, c.id)
      // Server cleared the assignment — drop it locally rather than refetching.
      setClasses(prev => prev.filter(x => x.id !== c.id))
      showToast(`Declined "${c.className}". Your gym has been notified.`)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not decline this class.')
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      <TopHeader title="My Classes" subtitle="Classes your gym assigned to you" showBack={false} />
      <div className="px-5 pb-6">

        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl
                          px-4 py-3 mb-3">{toast}</div>
        )}
        {error && (
          <div className="bg-red-50 border border-red-100 text-red-700 text-sm rounded-xl
                          px-4 py-3 mb-3">{error}</div>
        )}

        <div className="flex gap-2 mb-4">
          {(['upcoming', 'completed'] as Tab[]).map(t => (
            <button key={t} onClick={() => setTab(t)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                tab === t
                  ? 'bg-teal-600 text-white border-teal-600'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t === 'upcoming' ? `Upcoming${upcoming.length ? ` (${upcoming.length})` : ''}` : 'Completed'}
            </button>
          ))}
        </div>

        {loading ? (
          <Spinner />
        ) : shown.length === 0 ? (
          <EmptyState
            icon={<CalendarDays className="w-6 h-6 text-teal-600" />}
            title={tab === 'upcoming' ? 'No upcoming classes' : 'No completed classes'}
            description={tab === 'upcoming'
              ? 'Classes your gym assigns you will show up here to accept or decline.'
              : 'Classes you have run will be listed here.'}
          />
        ) : (
          <div className="space-y-3">
            {shown.map(c => {
              const pending = c.coachAssignmentStatus === 'PENDING'
              const busy = busyId === c.id
              return (
                <Card key={c.id}>
                  <div className="flex justify-between items-start gap-3">
                    <div className="min-w-0">
                      <p className="font-semibold text-ink-900 truncate">{c.className}</p>
                      <p className="text-xs text-ink-500 mt-0.5">{formatWhen(c)}</p>
                      {c.gymName && <p className="text-xs text-ink-500">{c.gymName}</p>}
                    </div>
                    <Badge tone={pending ? 'amber' : 'teal'}>
                      {pending ? 'Needs reply' : 'Accepted'}
                    </Badge>
                  </div>

                  <div className="flex gap-4 mt-2 text-xs text-ink-500">
                    <span>{c.totalSlots - c.availableSlots}/{c.totalSlots} booked</span>
                    <span>{formatEGP(c.priceEgp)}</span>
                  </div>

                  {tab === 'upcoming' && pending && (
                    <div className="flex gap-2 mt-3">
                      <button disabled={busy} onClick={() => handleAccept(c)}
                        className="flex-1 h-11 rounded-pill bg-teal-600 text-white text-sm
                                   font-semibold disabled:opacity-60 inline-flex items-center
                                   justify-center gap-1.5">
                        <Check className="w-4 h-4" /> {busy ? 'Saving…' : 'Accept'}
                      </button>
                      <button disabled={busy} onClick={() => handleReject(c)}
                        className="flex-1 h-11 rounded-pill border border-ink-200 text-ink-700
                                   text-sm font-semibold disabled:opacity-60 inline-flex
                                   items-center justify-center gap-1.5">
                        <X className="w-4 h-4" /> Decline
                      </button>
                    </div>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>
    </div>
  )
}
