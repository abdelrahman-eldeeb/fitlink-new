import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi } from '../../api/schedules'
import { ApiError } from '../../api/client'
import type { ClassScheduleResponse } from '../../types'

export function GymClasses() {
  const { profileId } = useAuth()
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [className, setClassName] = useState('')
  const [classDate, setClassDate] = useState('')
  const [startTime, setStartTime] = useState('')
  const [endTime, setEndTime] = useState('')
  const [totalSlots, setTotalSlots] = useState('10')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  // For inline slot editing
  const [editingId, setEditingId] = useState<number | null>(null)
  const [editSlots, setEditSlots] = useState('')

  function load() {
    if (profileId) schedulesApi.listUpcoming(profileId).then(setClasses)
  }
  useEffect(load, [profileId])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSubmitting(true)
    setError(null)
    try {
      await schedulesApi.createClass(profileId, {
        className,
        classDate,
        startTime: `${startTime}:00`,
        endTime: `${endTime}:00`,
        totalSlots: Number(totalSlots),
        coachProfileId: null,
      })
      setClassName(''); setClassDate(''); setStartTime(''); setEndTime(''); setTotalSlots('10')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create class.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleUpdateSlots(classId: number) {
    setError(null)
    try {
      await schedulesApi.updateTotalSlots(classId, Number(editSlots))
      setEditingId(null)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update slots.')
    }
  }

  return (
    <div>
      <TopHeader title="Classes" subtitle="Schedule and track attendance" showBack={false} />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Schedule a class</p>
          <form onSubmit={handleCreate} className="space-y-3">
            <TextField label="Class name" required value={className} onChange={(e) => setClassName(e.target.value)} placeholder="Morning HIIT" />
            <TextField label="Date" type="date" required value={classDate} onChange={(e) => setClassDate(e.target.value)} />
            <div className="grid grid-cols-2 gap-3">
              <TextField label="Start time" type="time" required value={startTime} onChange={(e) => setStartTime(e.target.value)} />
              <TextField label="End time" type="time" required value={endTime} onChange={(e) => setEndTime(e.target.value)} />
            </div>
            <TextField label="Total slots" type="number" min={1} required value={totalSlots} onChange={(e) => setTotalSlots(e.target.value)} />
            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Creating…' : 'Create Class'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">Upcoming classes</p>
          {classes.length === 0 ? (
            <EmptyState icon="🗂️" title="No classes scheduled" />
          ) : (
            <div className="space-y-2">
              {classes.map((c) => (
                <Card key={c.id}>
                  <div className="flex justify-between items-center">
                    <div>
                      <p className="font-semibold text-ink-900">{c.className}</p>
                      <p className="text-xs text-ink-500">
                        {new Date(c.classDate).toLocaleDateString(undefined, { weekday: 'short', month: 'short', day: 'numeric' })}
                        {' · '}
                        {c.startTime.slice(0, 5)} - {c.endTime.slice(0, 5)}
                      </p>
                    </div>
                    <div className="text-right">
                      <p className="text-sm font-semibold text-ink-900">{c.availableSlots}/{c.totalSlots}</p>
                      <button
                        onClick={() => { setEditingId(c.id); setEditSlots(String(c.totalSlots)) }}
                        className="text-xs text-teal-700 font-semibold"
                      >
                        Edit slots
                      </button>
                    </div>
                  </div>
                  {editingId === c.id && (
                    <div className="flex items-center gap-2 mt-3 pt-3 border-t border-ink-100">
                      <input
                        type="number"
                        min={1}
                        value={editSlots}
                        onChange={(e) => setEditSlots(e.target.value)}
                        className="w-20 h-9 px-2 rounded-lg border border-ink-300 text-sm outline-none"
                      />
                      <Button className="h-9 px-3" onClick={() => handleUpdateSlots(c.id)}>Save</Button>
                      <button onClick={() => setEditingId(null)} className="text-xs text-ink-500">Cancel</button>
                    </div>
                  )}
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
