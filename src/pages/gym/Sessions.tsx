import { useEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { CalendarClock, ChevronLeft, Check } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { bookingsApi } from '../../api/bookings'
import { workingHoursApi } from '../../api/workingHours'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, AvailabilitySlotResponse } from '../../types'

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']

interface DayState {
  enabled: boolean
  startTime: string
  endTime: string
}

export function GymSessions() {
  const { profileId } = useAuth()
  const location = useLocation()
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  // Arriving from gym/Coaches.tsx's "Book a session" button skips straight
  // to this coach's panel instead of the picker list below.
  const [selectedCoach, setSelectedCoach] = useState<CoachProfileResponse | null>(
    (location.state as { coach?: CoachProfileResponse } | null)?.coach ?? null
  )

  useEffect(() => {
    if (profileId) gymsApi.listAffiliatedCoaches(profileId).then(setCoaches)
  }, [profileId])

  if (selectedCoach) {
    return <CoachSessionsPanel coach={selectedCoach} onBack={() => setSelectedCoach(null)} />
  }

  return (
    <div>
      <TopHeader title="Book a Session" subtitle="Generate individual session slots for your affiliated coaches" />
      <div className="px-5 space-y-4 pb-6">
        {coaches.length === 0 ? (
          <EmptyState icon={<CalendarClock className="w-6 h-6 text-teal-600" />} title="No affiliated coaches yet"
            description="Affiliate a coach and their sessions show up here."
            action={{ label: 'Browse coaches', to: '/gym/browse-coaches' }} />
        ) : (
          <div className="space-y-2">
            {coaches.map(c => (
              <button key={c.id} onClick={() => setSelectedCoach(c)} className="w-full text-left">
                <Card className="flex items-center justify-between hover:shadow-card-md transition-shadow">
                  <div>
                    <p className="font-semibold text-ink-900">{c.fullName}</p>
                    {c.city && <p className="text-xs text-ink-500">{c.city}</p>}
                  </div>
                  <ChevronLeft className="w-4 h-4 text-ink-400 rotate-180" />
                </Card>
              </button>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}

function CoachSessionsPanel({ coach, onBack }: { coach: CoachProfileResponse; onBack: () => void }) {
  const [days, setDays] = useState<Record<string, DayState>>(
    Object.fromEntries(DAYS.map(d => [d, { enabled: false, startTime: '09:00', endTime: '17:00' }]))
  )
  const [slots, setSlots] = useState<AvailabilitySlotResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)
  const { showToast } = useToast()

  /* The weekly-hours form and the open-slot list are separate regions fed by
     separate endpoints — one Promise.all meant a failure in either silently
     emptied both. */
  function loadHours() {
    workingHoursApi.get(coach.id).then(hours => {
      if (hours.length === 0) return
      setDays(prev => {
        const next = { ...prev }
        hours.forEach(h => {
          next[h.dayOfWeek] = { enabled: true, startTime: h.startTime.slice(0, 5), endTime: h.endTime.slice(0, 5) }
        })
        return next
      })
    }).catch(() => {})
  }

  function loadSlots() {
    bookingsApi.listOpenSlots(coach.id).then(setSlots).catch(() => {})
  }

  function load() {
    loadHours()
    loadSlots()
  }
  useEffect(load, [coach.id])

  async function handleSave() {
    setSaving(true); setError(null)
    try {
      const entries = Object.entries(days)
        .filter(([, d]) => d.enabled)
        .map(([dayOfWeek, d]) => ({
          dayOfWeek, startTime: d.startTime, endTime: d.endTime,
          slotsPerHour: 1, maxClientsPerSlot: 1,
        }))
      await workingHoursApi.set(coach.id, entries)
      showToast('Working hours saved')
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save opening hours.')
    } finally {
      setSaving(false)
    }
  }

  return (
    <div>
      <TopHeader title={coach.fullName} subtitle="Opening hours for individual sessions" />
      <div className="px-5 space-y-4 pb-6">
        <button onClick={onBack} className="flex items-center gap-1 text-sm font-semibold text-teal-600">
          <ChevronLeft className="w-4 h-4" /> All coaches
        </button>

        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-1">Opening hours</p>
          <p className="text-xs text-ink-500 mb-3">
            Saving generates bookable session slots for {coach.fullName} over the next 4 weeks, the
            same way a coach sets their own availability.
          </p>
          <div className="space-y-3">
            {DAYS.map(day => (
              <div key={day} className="flex items-center gap-3">
                <button type="button" onClick={() => setDays(prev => ({
                  ...prev, [day]: { ...prev[day], enabled: !prev[day].enabled },
                }))}
                  className={`w-24 h-11 rounded-pill text-xs font-semibold border flex-shrink-0 ${
                    days[day].enabled ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-300 text-ink-500'
                  }`}>
                  {day.slice(0, 3)}
                </button>
                <input type="time" value={days[day].startTime} disabled={!days[day].enabled}
                  onChange={e => setDays(prev => ({ ...prev, [day]: { ...prev[day], startTime: e.target.value } }))}
                  className="flex-1 h-9 px-2 rounded-xl border border-ink-200 text-sm outline-none
                             focus:border-teal-500 disabled:opacity-40" />
                <span className="text-ink-400 text-xs">–</span>
                <input type="time" value={days[day].endTime} disabled={!days[day].enabled}
                  onChange={e => setDays(prev => ({ ...prev, [day]: { ...prev[day], endTime: e.target.value } }))}
                  className="flex-1 h-9 px-2 rounded-xl border border-ink-200 text-sm outline-none
                             focus:border-teal-500 disabled:opacity-40" />
              </div>
            ))}
          </div>
          <Button fullWidth className="mt-4" loading={saving} onClick={handleSave}>
            {saved
              ? <span className="inline-flex items-center justify-center gap-1.5"><Check className="w-4 h-4" /> Saved</span>
              : saving ? 'Saving…' : 'Save & Generate Slots'}
          </Button>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Upcoming slots</p>
          {slots.length === 0 ? (
            <EmptyState icon={<CalendarClock className="w-6 h-6 text-teal-600" />} title="No open slots yet" />
          ) : (
            <div className="space-y-2">
              {slots.slice(0, 20).map(s => (
                <Card key={s.id} className="flex justify-between items-center py-3">
                  <p className="text-sm font-medium text-ink-900">
                    {new Date(s.slotDate).toLocaleDateString(undefined, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    })}
                  </p>
                  <p className="text-xs text-ink-500">{s.startTime.slice(0, 5)} – {s.endTime.slice(0, 5)}</p>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
