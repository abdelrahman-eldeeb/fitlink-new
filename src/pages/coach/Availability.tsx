import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { sessionTypesApi } from '../../api/sessionTypes'
import type { PricingResponse } from '../../api/sessionTypes'
import type { AvailabilitySlotResponse, SessionTypeResponse } from '../../types'

function isIndividualSessionType(name: string) {
  return name.toLowerCase().includes('individual')
}

// ── helpers ───────────────────────────────────────────────────────────────────

function todayStr()       { return new Date().toISOString().slice(0, 10) }
function currentTimeStr() {
  const n = new Date()
  return `${String(n.getHours()).padStart(2,'0')}:${String(n.getMinutes()).padStart(2,'0')}`
}

// ── Component ─────────────────────────────────────────────────────────────────

export function CoachAvailability() {
  const { profileId } = useAuth()
  const [slots, setSlots]           = useState<AvailabilitySlotResponse[]>([])
  const [loading, setLoading]       = useState(true)
  const [error, setError]           = useState<string | null>(null)
  const [toast, setToast]           = useState<string | null>(null)
  const [upcomingDate, setUpcomingDate] = useState('')

  const [slotDate, setSlotDate]     = useState('')
  const [startTime, setStartTime]   = useState('')
  const [endTime, setEndTime]       = useState('')
  const [addingSlot, setAddingSlot] = useState(false)

  const [sessionTypes, setSessionTypes]   = useState<SessionTypeResponse[]>([])
  const [prices, setPrices]               = useState<Record<number, string>>({})
  const [savingPrices, setSavingPrices]   = useState(false)
  const [gymAffiliated, setGymAffiliated] = useState(false)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  async function loadAll() {
    if (!profileId) return
    setLoading(true)
    try {
      const [slotList, types, existing, coach] = await Promise.all([
        bookingsApi.listOpenSlots(profileId),
        sessionTypesApi.listActive('COACH'),
        sessionTypesApi.getCoachPricing(profileId).catch(() => [] as PricingResponse[]),
        coachesApi.getById(profileId),
      ])
      setSlots(slotList)
      setSessionTypes(types)
      setGymAffiliated(coach.affiliatedGymId != null)
      const map: Record<number, string> = {}
      types.forEach(t => {
        const found = existing.find(p => p.sessionTypeId === t.id)
        map[t.id] = found ? String(found.priceEgp) : ''
      })
      setPrices(map)
    } finally { setLoading(false) }
  }

  useEffect(() => { loadAll() }, [profileId])

  // Upcoming Slots — group by the dates slots were actually generated for,
  // so browsing them is a date dropdown + the times within that date
  // instead of one long flat list.
  const upcomingDates = [...new Set(slots.map(s => String(s.slotDate)))].sort()
  useEffect(() => {
    if (upcomingDates.length === 0) { setUpcomingDate(''); return }
    if (!upcomingDates.includes(upcomingDate)) setUpcomingDate(upcomingDates[0])
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [slots])
  const slotsForUpcomingDate = slots
    .filter(s => String(s.slotDate) === upcomingDate)
    .sort((a, b) => a.startTime.localeCompare(b.startTime))

  // Minimum time is now if the selected date is today
  const isToday = slotDate === todayStr()
  const minTime = isToday ? currentTimeStr() : '00:00'

  async function handleAddSlot() {
    if (!profileId || !slotDate || !startTime || !endTime) return
    setError(null)

    // Past-time guard
    if (isToday && startTime <= currentTimeStr()) {
      setError(`Start time must be after the current time (${currentTimeStr()}).`)
      return
    }
    if (endTime <= startTime) {
      setError('End time must be after start time.')
      return
    }

    setAddingSlot(true)
    try {
      await bookingsApi.createSlot(profileId, { slotDate, startTime, endTime })
      setSlotDate(''); setStartTime(''); setEndTime('')
      showToast('Slot added.')
      await loadAll()
    } catch (e: any) { setError(e?.message || 'Could not add slot.') }
    finally { setAddingSlot(false) }
  }

  async function handleSavePricing() {
    if (!profileId) return
    setSavingPrices(true)
    try {
      const entries = sessionTypes
        .filter(t => !(gymAffiliated && isIndividualSessionType(t.name)))
        .filter(t => prices[t.id] && parseFloat(prices[t.id]) > 0)
        .map(t => ({ sessionTypeId: t.id, priceEgp: parseFloat(prices[t.id]) }))
      await sessionTypesApi.saveCoachPricing(profileId, entries)
      showToast('Pricing saved')
    } catch (e: any) { setError(e?.message || 'Could not save pricing.') }
    finally { setSavingPrices(false) }
  }

  return (
    <div>
      <TopHeader title="Availability & Pricing" showBack={false} />
      <div className="px-5 space-y-6 pb-8">

        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl px-4 py-3">
            {toast}
          </div>
        )}
        {error && <ErrorBanner message={error} />}

        {/* Session Pricing */}
        {sessionTypes.length > 0 && (
          <section>
            <p className="font-bold text-ink-900 mb-3">Session Pricing</p>
            <Card>
              <p className="text-xs text-ink-500 mb-3">
                Set your price per session type. Clients will see this before booking.
              </p>
              <div className="space-y-3">
                {sessionTypes.map(t => {
                  const gymSet = gymAffiliated && isIndividualSessionType(t.name)
                  return (
                    <div key={t.id} className="flex items-center gap-3">
                      <span className="text-sm text-ink-700 flex-1">
                        {t.name}
                        {gymSet && <span className="block text-xs text-ink-400">Set by your gym</span>}
                      </span>
                      {gymSet ? (
                        <span className="text-sm font-medium text-ink-500">
                          {prices[t.id] ? `EGP ${prices[t.id]}` : 'Not set yet'}
                        </span>
                      ) : (
                        <>
                          <span className="text-xs text-ink-400">EGP</span>
                          <input type="number" min="0" step="0.01"
                            value={prices[t.id] ?? ''}
                            onChange={e => setPrices(p => ({ ...p, [t.id]: e.target.value }))}
                            placeholder="0.00"
                            className="w-24 h-9 px-2 text-right rounded-xl border border-ink-200 text-sm outline-none focus:border-teal-500" />
                        </>
                      )}
                    </div>
                  )
                })}
              </div>
              <Button fullWidth className="mt-4" disabled={savingPrices} onClick={handleSavePricing}>
                {savingPrices ? 'Saving…' : 'Save Pricing'}
              </Button>
            </Card>
          </section>
        )}

        {/* Add Slot */}
        <section>
          <p className="font-bold text-ink-900 mb-3">Add Availability Slot</p>
          <Card>
            <div className="space-y-3">
              <div>
                <label className="text-xs font-medium text-ink-700 mb-1 block">Date</label>
                <input type="date" value={slotDate}
                  onChange={e => { setSlotDate(e.target.value); setStartTime(''); setEndTime('') }}
                  min={todayStr()}
                  className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-teal-500" />
              </div>
              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">
                    Start{isToday && <span className="text-ink-400"> (after {currentTimeStr()})</span>}
                  </label>
                  <input type="time" value={startTime} min={minTime}
                    onChange={e => setStartTime(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-teal-500" />
                </div>
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">End</label>
                  <input type="time" value={endTime}
                    min={startTime || minTime}
                    onChange={e => setEndTime(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none focus:border-teal-500" />
                </div>
              </div>
              <Button fullWidth disabled={addingSlot || !slotDate || !startTime || !endTime}
                onClick={handleAddSlot}>
                {addingSlot ? 'Adding…' : 'Add Slot'}
              </Button>
            </div>
          </Card>
        </section>

        {/* Upcoming Slots — pick a date, then see the times generated for it */}
        <section>
          <p className="font-bold text-ink-900 mb-3">Upcoming Slots</p>
          {loading ? <Spinner /> : slots.length === 0 ? (
            <p className="text-sm text-ink-500">No open slots — add one above.</p>
          ) : (
            <>
              <select
                value={upcomingDate}
                onChange={e => setUpcomingDate(e.target.value)}
                className="w-full h-10 px-3 mb-3 rounded-xl border border-ink-200 text-sm bg-white outline-none focus:border-teal-500"
              >
                {upcomingDates.map(d => (
                  <option key={d} value={d}>
                    {new Date(d).toLocaleDateString(undefined, {
                      weekday: 'long', month: 'short', day: 'numeric',
                    })}
                  </option>
                ))}
              </select>

              <div className="space-y-2">
                {slotsForUpcomingDate.map(s => (
                  <Card key={s.id} className="flex justify-between items-center py-3">
                    <p className="text-sm font-medium text-ink-900">
                      {s.startTime.slice(0,5)} – {s.endTime.slice(0,5)}
                    </p>
                    <span className="text-xs font-medium text-teal-600 bg-teal-50 px-2 py-1 rounded-full">
                      Open
                    </span>
                  </Card>
                ))}
              </div>
            </>
          )}
        </section>
      </div>
    </div>
  )
}
