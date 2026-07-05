import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Badge } from '../../components/Badge'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import type { ClassScheduleResponse } from '../../types'

export function GymClasses() {
  const { profileId } = useAuth()
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [toast, setToast] = useState<string | null>(null)
  const [creating, setCreating] = useState(false)

  // Form fields
  const [className, setClassName]   = useState('')
  const [classDate, setClassDate]   = useState('')
  const [startTime, setStartTime]   = useState('')
  const [endTime, setEndTime]       = useState('')
  const [totalSlots, setTotalSlots] = useState('10')
  const [priceEgp, setPriceEgp]     = useState('')   // ← new: class price

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  async function load() {
    if (!profileId) return
    setLoading(true)
    try {
      const list = await schedulesApi.listUpcoming(profileId)
      setClasses(list)
    } finally { setLoading(false) }
  }

  useEffect(() => { load() }, [profileId])

  async function handleCreate() {
    if (!profileId || !className || !classDate || !startTime || !endTime || !totalSlots) return
    setCreating(true); setError(null)
    try {
      await schedulesApi.createClass(profileId, {
        className,
        classDate,
        startTime,
        endTime,
        totalSlots: parseInt(totalSlots),
        coachProfileId: null,
        priceEgp: priceEgp ? parseFloat(priceEgp) : 0,
      })
      // Reset form
      setClassName(''); setClassDate(''); setStartTime('')
      setEndTime(''); setTotalSlots('10'); setPriceEgp('')
      showToast('Class scheduled ✓')
      await load()
    } catch (e: any) {
      setError(e?.message || 'Could not create class.')
    } finally {
      setCreating(false)
    }
  }

  return (
    <div>
      <TopHeader title="Classes" showBack={false} />
      <div className="px-5 space-y-6 pb-8">

        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl px-4 py-3">
            {toast}
          </div>
        )}
        {error && <ErrorBanner message={error} />}

        {/* Create class form */}
        <section>
          <p className="font-bold text-ink-900 mb-3">Schedule a Class</p>
          <Card>
            <div className="space-y-3">
              <div>
                <label className="text-xs font-medium text-ink-700 mb-1 block">Class name</label>
                <input
                  value={className}
                  onChange={e => setClassName(e.target.value)}
                  placeholder="e.g. HIIT, Yoga, Spinning"
                  className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none
                             focus:border-teal-500"
                />
              </div>

              <div>
                <label className="text-xs font-medium text-ink-700 mb-1 block">Date</label>
                <input
                  type="date"
                  value={classDate}
                  onChange={e => setClassDate(e.target.value)}
                  min={new Date().toISOString().slice(0, 10)}
                  className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none
                             focus:border-teal-500"
                />
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">Start</label>
                  <input type="time" value={startTime} onChange={e => setStartTime(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none
                               focus:border-teal-500" />
                </div>
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">End</label>
                  <input type="time" value={endTime} onChange={e => setEndTime(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none
                               focus:border-teal-500" />
                </div>
              </div>

              <div className="grid grid-cols-2 gap-3">
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">Total slots</label>
                  <input
                    type="number"
                    min="1"
                    value={totalSlots}
                    onChange={e => setTotalSlots(e.target.value)}
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none
                               focus:border-teal-500"
                  />
                </div>
                <div>
                  <label className="text-xs font-medium text-ink-700 mb-1 block">
                    Price (EGP)
                  </label>
                  <input
                    type="number"
                    min="0"
                    step="0.01"
                    value={priceEgp}
                    onChange={e => setPriceEgp(e.target.value)}
                    placeholder="0.00"
                    className="w-full h-10 px-3 rounded-xl border border-ink-200 text-sm outline-none
                               focus:border-teal-500"
                  />
                </div>
              </div>

              <Button
                fullWidth
                disabled={creating || !className || !classDate || !startTime || !endTime}
                onClick={handleCreate}
              >
                {creating ? 'Scheduling…' : 'Schedule Class'}
              </Button>
            </div>
          </Card>
        </section>

        {/* Upcoming classes */}
        <section>
          <p className="font-bold text-ink-900 mb-3">Upcoming Classes</p>
          {loading ? <Spinner /> : classes.length === 0 ? (
            <EmptyState icon="📅" title="No classes scheduled" />
          ) : (
            <div className="space-y-2">
              {classes.map(c => (
                <Card key={c.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{c.className}</p>
                    <Badge tone={c.availableSlots > 0 ? 'teal' : 'amber'}>
                      {c.availableSlots}/{c.totalSlots} open
                    </Badge>
                  </div>
                  <p className="text-sm text-ink-500">
                    {new Date(c.classDate).toLocaleDateString(undefined, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    })}
                    {' · '}{String(c.startTime).slice(0, 5)} – {String(c.endTime).slice(0, 5)}
                  </p>
                  {c.priceEgp != null && parseFloat(String(c.priceEgp)) > 0 && (
                    <p className="text-sm font-semibold text-teal-700 mt-1">
                      EGP {parseFloat(String(c.priceEgp)).toFixed(2)}
                    </p>
                  )}
                </Card>
              ))}
            </div>
          )}
        </section>
      </div>
    </div>
  )
}
