import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { workingHoursApi, WorkingDayEntry, WorkingHoursResponse } from '../../api/workingHours'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { AvailabilitySlotResponse } from '../../types'

const DAYS = ['MONDAY','TUESDAY','WEDNESDAY','THURSDAY','FRIDAY','SATURDAY','SUNDAY']
const DAY_LABELS: Record<string,string> = {
  MONDAY:'Mon',TUESDAY:'Tue',WEDNESDAY:'Wed',THURSDAY:'Thu',
  FRIDAY:'Fri',SATURDAY:'Sat',SUNDAY:'Sun',
}

export function CoachAvailability() {
  const { profileId } = useAuth()
  const [workingHours, setWorkingHours] = useState<WorkingHoursResponse[]>([])
  const [upcomingSlots, setUpcomingSlots] = useState<AvailabilitySlotResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [saved, setSaved] = useState(false)

  // Local edit state per day - null means "not working that day"
  const [schedule, setSchedule] = useState<Record<string, { start: string; end: string; sph: number; max: number } | null>>(
    Object.fromEntries(DAYS.map(d => [d, null]))
  )

  function load() {
    if (!profileId) return
    Promise.all([
      workingHoursApi.get(profileId),
      bookingsApi.listOpenSlots(profileId),
    ]).then(([wh, slots]) => {
      setWorkingHours(wh)
      setUpcomingSlots(slots)
      // Populate the form with current saved hours
      const newSchedule: typeof schedule = Object.fromEntries(DAYS.map(d => [d, null]))
      wh.forEach(w => {
        newSchedule[w.dayOfWeek] = {
          start: w.startTime.slice(0,5),
          end: w.endTime.slice(0,5),
          sph: w.slotsPerHour,
          max: w.maxClientsPerSlot,
        }
      })
      setSchedule(newSchedule)
    }).finally(() => setLoading(false))
  }

  useEffect(load, [profileId])

  async function handleSave() {
    if (!profileId) return
    setSaving(true)
    setError(null)
    try {
      const days: WorkingDayEntry[] = Object.entries(schedule)
        .filter(([, v]) => v !== null)
        .map(([day, v]) => ({
          dayOfWeek: day,
          startTime: v!.start,
          endTime: v!.end,
          slotsPerHour: v!.sph,
          maxClientsPerSlot: v!.max,
        }))
      await workingHoursApi.set(profileId, days)
      setSaved(true)
      setTimeout(() => setSaved(false), 2500)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save working hours.')
    } finally {
      setSaving(false)
    }
  }

  function toggleDay(day: string, checked: boolean) {
    setSchedule(prev => ({
      ...prev,
      [day]: checked ? { start: '09:00', end: '17:00', sph: 1, max: 1 } : null,
    }))
  }

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="Availability" subtitle="Set working hours — slots are auto-generated" showBack={false} />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Weekly working hours</p>
          <div className="space-y-3">
            {DAYS.map(day => {
              const val = schedule[day]
              return (
                <div key={day}>
                  <label className="flex items-center gap-2 text-sm font-medium text-ink-900 mb-1">
                    <input
                      type="checkbox"
                      checked={val !== null}
                      onChange={(e) => toggleDay(day, e.target.checked)}
                      className="w-4 h-4"
                    />
                    {DAY_LABELS[day]}
                  </label>
                  {val && (
                    <div className="grid grid-cols-2 gap-2 pl-6">
                      <div>
                        <label className="text-xs text-ink-500">Start</label>
                        <input type="time" value={val.start}
                          onChange={(e) => setSchedule(p => ({...p,[day]:{...p[day]!,start:e.target.value}}))}
                          className="w-full h-9 px-2 rounded-lg border border-ink-300 text-sm outline-none" />
                      </div>
                      <div>
                        <label className="text-xs text-ink-500">End</label>
                        <input type="time" value={val.end}
                          onChange={(e) => setSchedule(p => ({...p,[day]:{...p[day]!,end:e.target.value}}))}
                          className="w-full h-9 px-2 rounded-lg border border-ink-300 text-sm outline-none" />
                      </div>
                      <div>
                        <label className="text-xs text-ink-500">Slots/hour</label>
                        <select value={val.sph}
                          onChange={(e) => setSchedule(p => ({...p,[day]:{...p[day]!,sph:Number(e.target.value)}}))}
                          className="w-full h-9 px-2 rounded-lg border border-ink-300 text-sm outline-none">
                          <option value={1}>1 (60 min)</option>
                          <option value={2}>2 (30 min)</option>
                          <option value={3}>3 (20 min)</option>
                          <option value={4}>4 (15 min)</option>
                        </select>
                      </div>
                      <div>
                        <label className="text-xs text-ink-500">Max clients/slot</label>
                        <input type="number" min={1} value={val.max}
                          onChange={(e) => setSchedule(p => ({...p,[day]:{...p[day]!,max:Number(e.target.value)}}))}
                          className="w-full h-9 px-2 rounded-lg border border-ink-300 text-sm outline-none" />
                      </div>
                    </div>
                  )}
                </div>
              )
            })}
          </div>
          <Button fullWidth className="mt-4" disabled={saving} onClick={handleSave}>
            {saved ? 'Saved ✓ — slots generated for next 4 weeks' : saving ? 'Saving…' : 'Save & Generate Slots'}
          </Button>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Upcoming open slots</p>
          {upcomingSlots.length === 0 ? (
            <EmptyState icon="🗓️" title="No open slots" description="Set your working hours above to generate them." />
          ) : (
            <div className="space-y-2">
              {upcomingSlots.slice(0,10).map(s => (
                <Card key={s.id} className="flex justify-between items-center">
                  <span className="text-sm font-medium text-ink-900">
                    {new Date(s.slotDate).toLocaleDateString(undefined,{weekday:'short',month:'short',day:'numeric'})}
                  </span>
                  <span className="text-sm text-ink-500">{s.startTime.slice(0,5)}–{s.endTime.slice(0,5)}</span>
                </Card>
              ))}
              {upcomingSlots.length > 10 && (
                <p className="text-xs text-ink-500 text-center">+{upcomingSlots.length-10} more slots</p>
              )}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
