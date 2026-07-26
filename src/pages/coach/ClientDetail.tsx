import { useEffect, useState } from 'react'
import { Phone, Check } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner } from '../../components/Spinner'
import { LineChart } from '../../components/LineChart'
import { useAuth } from '../../context/AuthContext'
import { clientsApi } from '../../api/clients'
import { healthApi } from '../../api/health'
import { bookingsApi } from '../../api/bookings'
import { ApiError } from '../../api/client'
import type { ClientDetailResponse, HealthMetricResponse, HealthNoteResponse, BookingResponse } from '../../types'

function InfoRow({ label, value }: { label: string; value: string | null | undefined }) {
  if (!value) return null
  return (
    <div className="flex justify-between py-2 border-b border-ink-100 last:border-0">
      <span className="text-xs text-ink-500">{label}</span>
      <span className="text-xs font-medium text-ink-900 text-right max-w-[65%]">{value}</span>
    </div>
  )
}

export function CoachClientDetail() {
  const { clientProfileId } = useParams()
  const { profileId } = useAuth()
  const [client, setClient] = useState<ClientDetailResponse | null>(null)
  const [metrics, setMetrics] = useState<HealthMetricResponse[]>([])
  const [notes, setNotes] = useState<HealthNoteResponse[]>([])
  const [completedBookings, setCompletedBookings] = useState<BookingResponse[]>([])
  const [noteDrafts, setNoteDrafts] = useState<Record<number, string>>({})
  const [savingNoteId, setSavingNoteId] = useState<number | null>(null)
  const [noteError, setNoteError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [selectedNoteBookingId, setSelectedNoteBookingId] = useState<number | null>(null)
  const [editingNoteId, setEditingNoteId] = useState<number | null>(null)

  function isNoteEditable(booking: BookingResponse) {
    return Date.now() < new Date(booking.scheduledEnd).getTime() + 24 * 60 * 60 * 1000
  }

  useEffect(() => {
    if (!clientProfileId || !profileId) return
    Promise.all([
      clientsApi.getById(Number(clientProfileId)),
      healthApi.getProgressSeries(Number(clientProfileId)).catch(() => [] as HealthMetricResponse[]),
      healthApi.listNotes(Number(clientProfileId)).catch(() => [] as HealthNoteResponse[]),
      bookingsApi.listForCoach(profileId).catch(() => [] as BookingResponse[]),
    ]).then(async ([c, m, n, bookings]) => {
      setClient(c); setMetrics(m); setNotes(n)
      const completed = bookings.filter(
        b => b.clientProfileId === Number(clientProfileId) && b.status === 'COMPLETED'
      )
      setCompletedBookings(completed)

      const drafts: Record<number, string> = {}
      await Promise.all(completed.map(b =>
        bookingsApi.getSessionNote(b.id, profileId)
          .then(note => { drafts[b.id] = note.noteText })
          .catch(() => {})
      ))
      setNoteDrafts(drafts)
    }).finally(() => setLoading(false))
  }, [clientProfileId, profileId])

  async function handleSaveNote(bookingId: number) {
    if (!profileId) return
    setSavingNoteId(bookingId); setNoteError(null)
    try {
      await bookingsApi.saveSessionNote(bookingId, profileId, noteDrafts[bookingId] ?? '')
      setEditingNoteId(null)
    } catch (err) {
      setNoteError(err instanceof ApiError ? err.message : 'Could not save note.')
    } finally {
      setSavingNoteId(null)
    }
  }

  if (loading) return <Spinner />
  if (!client) return null

  return (
    <div>
      <TopHeader title={client.fullName} />
      <div className="px-5 space-y-4 pb-8">

        <Card className="flex items-center gap-4">
          <div className="w-16 h-16 rounded-full bg-teal-100 flex items-center justify-center
                          text-2xl font-bold text-teal-700 flex-shrink-0">
            {client.fullName.charAt(0)}
          </div>
          <div className="flex-1 min-w-0">
            <p className="font-bold text-ink-900 text-lg">{client.fullName}</p>
          </div>
        </Card>

        {client.phoneNumber && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">Contact</p>
            <a href={`tel:${client.phoneNumber}`} className="text-sm font-semibold text-teal-700 inline-flex items-center gap-1.5">
              <Phone className="w-4 h-4" /> {client.phoneNumber}
            </a>
          </Card>
        )}

        <Card>
          <p className="font-semibold text-ink-900 mb-2">About</p>
          <InfoRow label="Gender" value={client.gender ? client.gender.charAt(0).toUpperCase() + client.gender.slice(1) : null} />
          <InfoRow label="Date of birth" value={client.dateOfBirth
            ? new Date(client.dateOfBirth).toLocaleDateString(undefined, {
                year: 'numeric', month: 'long', day: 'numeric' })
            : null} />
        </Card>

        {(client.previousCoachName || client.previousTrainerOther || client.trainsAtGymName || client.trainsAtGymOther) && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">Training Background</p>
            <InfoRow label="Trained previously with" value={client.previousCoachName ?? client.previousTrainerOther} />
            <InfoRow label="Trains in" value={client.trainsAtGymName ?? client.trainsAtGymOther} />
          </Card>
        )}

        <div>
          <p className="font-semibold text-ink-900 mb-2">My Progress</p>
          {metrics.length === 0 ? (
            <Card><p className="text-sm text-ink-500">No health metrics logged yet.</p></Card>
          ) : (
            <>
              <Card>
                <p className="text-xs font-semibold text-ink-500 uppercase mb-2">Weight (kg)</p>
                <LineChart
                  points={[...metrics]
                    .sort((a, b) => new Date(a.recordedAt).getTime() - new Date(b.recordedAt).getTime())
                    .map((m) => ({
                      label: new Date(m.recordedAt).toLocaleDateString(undefined, { month: 'short', day: 'numeric' }),
                      value: m.weightKg,
                    }))}
                />
              </Card>
              <div className="space-y-2 mt-2">
                {[...metrics]
                  .sort((a, b) => new Date(b.recordedAt).getTime() - new Date(a.recordedAt).getTime())
                  .map((m) => (
                    <Card key={m.id} className="flex justify-between items-center">
                      <div>
                        <p className="text-sm font-medium text-ink-900">{m.weightKg} kg · {m.heightCm} cm</p>
                        <p className="text-xs text-ink-500">{new Date(m.recordedAt).toLocaleDateString()}</p>
                      </div>
                      <span className="text-sm font-bold text-teal-700">{m.bmr} BMR</span>
                    </Card>
                  ))}
              </div>
            </>
          )}
        </div>

        {completedBookings.length > 0 && (
          <div>
            <p className="font-semibold text-ink-900 mb-2">Session Notes</p>
            <p className="text-xs text-ink-500 mb-2">
              Private — only visible to you. Notes can only be added or edited within a day of the session.
            </p>
            {noteError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mb-2">
                {noteError}
              </div>
            )}
            <div className="space-y-2">
              {completedBookings
                .sort((a, b) => new Date(b.scheduledStart).getTime() - new Date(a.scheduledStart).getTime())
                .map(b => {
                  const selected = selectedNoteBookingId === b.id
                  const editable = isNoteEditable(b)
                  const hasNote = Boolean(noteDrafts[b.id]?.trim())
                  const editing = editingNoteId === b.id
                  return (
                    <Card key={b.id}>
                      <button className="w-full flex justify-between items-center text-left"
                        onClick={() => {
                          setSelectedNoteBookingId(selected ? null : b.id)
                          setEditingNoteId(null)
                        }}>
                        <div>
                          <p className="text-xs font-semibold text-ink-500 uppercase">
                            {new Date(b.scheduledStart).toLocaleDateString(undefined, {
                              weekday: 'short', month: 'short', day: 'numeric',
                            })}
                          </p>
                          <p className="text-xs text-ink-400 mt-0.5">
                            {editable ? (hasNote ? 'Note added — editable' : 'No note yet — editable')
                              : (hasNote ? 'Note added' : 'No note — window closed')}
                          </p>
                        </div>
                        <span className="text-xs text-teal-600 font-semibold">{selected ? 'Hide ↑' : 'Open →'}</span>
                      </button>

                      {selected && (
                        <div className="mt-3 pt-3 border-t border-ink-100">
                          {editing ? (
                            <>
                              <textarea
                                value={noteDrafts[b.id] ?? ''}
                                onChange={e => setNoteDrafts(prev => ({ ...prev, [b.id]: e.target.value }))}
                                placeholder="Add a private note about this session…"
                                rows={3}
                                autoFocus
                                className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                                           focus:border-teal-500 resize-none"
                              />
                              <Button className="w-full h-9 text-sm mt-2" disabled={savingNoteId === b.id}
                                onClick={() => handleSaveNote(b.id)}>
                                {savingNoteId === b.id ? 'Saving…' : (
                                  <span className="inline-flex items-center justify-center gap-1.5">
                                    <Check className="w-3.5 h-3.5" /> Save note
                                  </span>
                                )}
                              </Button>
                            </>
                          ) : (
                            <>
                              <p className="text-sm text-ink-700 bg-ink-50 rounded-xl px-3 py-2">
                                {hasNote ? noteDrafts[b.id] : 'No note was added for this session.'}
                              </p>
                              {editable && (
                                <Button variant="outline" className="w-full h-9 text-sm mt-2"
                                  onClick={() => setEditingNoteId(b.id)}>
                                  Edit
                                </Button>
                              )}
                            </>
                          )}
                        </div>
                      )}
                    </Card>
                  )
                })}
            </div>
          </div>
        )}

        {notes.length > 0 && (
          <div>
            <p className="font-semibold text-ink-900 mb-2">Health Notes</p>
            <div className="space-y-2">
              {notes.map((n) => (
                <Card key={n.id}>
                  <div className="flex justify-between items-start">
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                      n.noteType === 'INJURY' ? 'bg-red-100 text-red-700' : 'bg-amber-100 text-amber-700'
                    }`}>
                      {n.noteType}
                    </span>
                    <span className="text-xs text-ink-500">
                      {new Date(n.recordedAt).toLocaleDateString()}
                    </span>
                  </div>
                  <p className="text-sm text-ink-700 mt-2">{n.description}</p>
                </Card>
              ))}
            </div>
          </div>
        )}
      </div>
    </div>
  )
}
