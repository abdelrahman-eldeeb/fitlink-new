import { useEffect, useState } from 'react'
import { Phone, Check } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { BmrSummary } from '../../components/BmrSummary'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { Button } from '../../components/Button'
import { LineChart } from '../../components/LineChart'
import { Badge, statusTone } from '../../components/Badge'
import { PromptModal } from '../../components/PromptModal'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { SectionBody } from '../../components/SectionBody'
import { useToast } from '../../components/Toast'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { clientsApi } from '../../api/clients'
import { healthApi } from '../../api/health'
import { bookingsApi } from '../../api/bookings'
import { packagesApi } from '../../api/packages'
import { inquiriesApi, InquiryResponse } from '../../api/inquiries'
import { ApiError } from '../../api/client'
import type {
  ClientDetailResponse, HealthMetricResponse, HealthMetricAnnotationResponse, HealthNoteResponse, BookingResponse,
} from '../../types'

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
  const [noteDrafts, setNoteDrafts] = useState<Record<number, string>>({})
  const { showToast } = useToast()
  const [savingNoteId, setSavingNoteId] = useState<number | null>(null)
  const [noteError, setNoteError] = useState<string | null>(null)
  const [selectedNoteBookingId, setSelectedNoteBookingId] = useState<number | null>(null)
  const [editingNoteId, setEditingNoteId] = useState<number | null>(null)
  const [myInquiry, setMyInquiry] = useState<InquiryResponse | null>(null)
  const [sendingInquiry, setSendingInquiry] = useState(false)
  const [inquiryError, setInquiryError] = useState<string | null>(null)

  // US-57b — annotations on this client's health metrics, only addable
  // while they hold an active package with this coach.
  const [isPackagedClient, setIsPackagedClient] = useState(false)
  const [annotationsByMetric, setAnnotationsByMetric] = useState<Record<number, HealthMetricAnnotationResponse[]>>({})
  const [addingAnnotationForMetricId, setAddingAnnotationForMetricId] = useState<number | null>(null)
  const [annotationText, setAnnotationText] = useState('')
  const [savingAnnotation, setSavingAnnotation] = useState(false)
  const [annotationError, setAnnotationError] = useState<string | null>(null)

  function isNoteEditable(booking: BookingResponse) {
    return Date.now() < new Date(booking.scheduledEnd).getTime() + 24 * 60 * 60 * 1000
  }

  /* The client is the subject; their health history and this coach's session
     notes are supporting regions. All five endpoints — plus two per-row fan-outs
     over every completed session and every metric — used to sit behind one
     Promise.all, so the client's name waited on all of it. */
  const clientSection = useSection(
    () => (clientProfileId ? clientsApi.getById(Number(clientProfileId)) : null),
    [clientProfileId], null as ClientDetailResponse | null, 'Could not load this client.',
  )

  const healthSection = useSection(
    () => {
      if (!clientProfileId) return null
      const id = Number(clientProfileId)
      return Promise.all([
        healthApi.getProgressSeries(id),
        healthApi.listNotes(id),
      ]).then(async ([metrics, notes]) => {
        const annotations: Record<number, HealthMetricAnnotationResponse[]> = {}
        await Promise.all(metrics.map(metric =>
          healthApi.listMetricAnnotations(metric.id)
            .then(list => { annotations[metric.id] = list })
            .catch(() => {})
        ))
        return { metrics, notes, annotations }
      })
    },
    [clientProfileId],
    {
      metrics: [] as HealthMetricResponse[],
      notes: [] as HealthNoteResponse[],
      annotations: {} as Record<number, HealthMetricAnnotationResponse[]>,
    },
    'Could not load this client\'s health history.',
  )

  const sessionsSection = useSection(
    () => {
      if (!clientProfileId || !profileId) return null
      const id = Number(clientProfileId)
      return bookingsApi.listForCoach(profileId).then(async bookings => {
        const completed = bookings.filter(b => b.clientProfileId === id && b.status === 'COMPLETED')
        const drafts: Record<number, string> = {}
        await Promise.all(completed.map(b =>
          bookingsApi.getSessionNote(b.id, profileId)
            .then(note => { drafts[b.id] = note.noteText })
            .catch(() => {})
        ))
        return { completed, drafts }
      })
    },
    [clientProfileId, profileId],
    { completed: [] as BookingResponse[], drafts: {} as Record<number, string> },
    'Could not load your sessions with this client.',
  )

  const client = clientSection.data
  const metrics = healthSection.data.metrics
  const notes = healthSection.data.notes
  const completedBookings = sessionsSection.data.completed

  // Session-note drafts start from what the server has, then become local edits.
  useEffect(() => { setNoteDrafts(sessionsSection.data.drafts) }, [sessionsSection.data.drafts])
  useEffect(() => { setAnnotationsByMetric(healthSection.data.annotations) }, [healthSection.data.annotations])

  useEffect(() => {
    // Gates the "send an inquiry" affordance — never a reason to hold the page.
    if (!clientProfileId || !profileId) return
    packagesApi.listClientsForCoach(profileId).then(packageClients => {
      const now = new Date()
      setIsPackagedClient(packageClients.some(p =>
        p.clientProfileId === Number(clientProfileId)
        && (p.sessionsRemaining == null || p.sessionsRemaining > 0)
        && (p.expiresAt == null || new Date(p.expiresAt) > now)
      ))
    }).catch(() => {})

    inquiriesApi.listForCoach(profileId).then(inquiries => {
      setMyInquiry(inquiries.find(i => i.clientProfileId === Number(clientProfileId)) ?? null)
    }).catch(() => {})
  }, [clientProfileId, profileId])

  async function handleSendInquiry(message: string) {
    if (!profileId || !clientProfileId) return
    setSendingInquiry(false)
    setInquiryError(null)
    try {
      const inquiry = await inquiriesApi.send(profileId, Number(clientProfileId), message)
      setMyInquiry(inquiry)
    } catch (err) {
      setInquiryError(err instanceof ApiError ? err.message : 'Could not send inquiry.')
    }
  }

  async function handleSaveNote(bookingId: number) {
    if (!profileId) return
    setSavingNoteId(bookingId); setNoteError(null)
    try {
      await bookingsApi.saveSessionNote(bookingId, profileId, noteDrafts[bookingId] ?? '')
      showToast('Note saved')
      setEditingNoteId(null)
    } catch (err) {
      setNoteError(err instanceof ApiError ? err.message : 'Could not save note.')
    } finally {
      setSavingNoteId(null)
    }
  }

  async function handleAddAnnotation(metricId: number) {
    if (!profileId || !annotationText.trim()) return
    setSavingAnnotation(true); setAnnotationError(null)
    try {
      const saved = await healthApi.addMetricAnnotation(metricId, {
        coachProfileId: profileId, text: annotationText.trim(),
      })
      showToast('Note added')
      setAnnotationsByMetric(prev => ({ ...prev, [metricId]: [saved, ...(prev[metricId] ?? [])] }))
      setAddingAnnotationForMetricId(null)
      setAnnotationText('')
    } catch (err) {
      setAnnotationError(err instanceof ApiError ? err.message : 'Could not save annotation.')
    } finally {
      setSavingAnnotation(false)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (clientSection.loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-4"><Skeleton className="h-5 w-40 rounded-full" /><SkeletonList rows={3} /></div>
    </div>
  )
  if (clientSection.error) return (
    <div>
      <TopHeader title="" showBack />
      <ErrorBanner message={clientSection.error} onRetry={clientSection.reload} />
    </div>
  )
  if (!client) return null

  // Newest entry drives the BMR summary, same as the client's own page.
  const latestMetric = [...metrics].sort(
    (a, b) => new Date(b.recordedAt).getTime() - new Date(a.recordedAt).getTime()
  )[0] ?? null

  return (
    <div>
      <TopHeader title={client.fullName} />
      <div className="px-5 space-y-4 pb-8">

        <Card className="flex items-center gap-4">
          <div className="w-16 h-16 rounded-full bg-surface-tint-2 flex items-center justify-center
                          text-2xl font-bold text-brand flex-shrink-0">
            {client.fullName.charAt(0)}
          </div>
          <div className="flex-1 min-w-0">
            <p className="font-bold text-ink-900 text-lg">{client.fullName}</p>
          </div>
        </Card>

        {inquiryError && (
          <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3">
            {inquiryError}
          </div>
        )}

        {/* Inquiries are for reaching out to prospective clients only - once
            someone has actually trained with this coach or holds a package
            with them, there's nothing left to "introduce". */}
        {completedBookings.length === 0 && !isPackagedClient && (
          <Card className="flex items-center justify-between">
            <div>
              <p className="font-semibold text-ink-900">Introduce your services</p>
              <p className="text-xs text-ink-500 mt-0.5">Send a short inquiry message to this client.</p>
            </div>
            {myInquiry ? (
              <Badge tone={statusTone(myInquiry.status)}>{myInquiry.status}</Badge>
            ) : (
              <Button className="h-11 px-4 text-sm flex-shrink-0" onClick={() => setSendingInquiry(true)}>
                Send Inquiry
              </Button>
            )}
          </Card>
        )}

        {client.phoneNumber && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">Contact</p>
            <a href={`tel:${client.phoneNumber}`} className="text-sm font-semibold text-brand inline-flex items-center gap-1.5">
              <Phone className="w-4 h-4" /> {client.phoneNumber}
            </a>
          </Card>
        )}

        <CollapsibleSection title="About">
          <InfoRow label="Gender" value={client.gender ? client.gender.charAt(0).toUpperCase() + client.gender.slice(1) : null} />
          <InfoRow label="Date of birth" value={client.dateOfBirth
            ? new Date(client.dateOfBirth).toLocaleDateString(undefined, {
                year: 'numeric', month: 'long', day: 'numeric' })
            : null} />
          {/* Training Background folded in here rather than sitting in its own
              section. Clients can name several of each, so these are lists —
              the singular fields below are the fallback for older profiles. */}
          <InfoRow label="Trained with"
            value={client.previousTrainers?.map(t => t.name).join(', ') || null} />
          <InfoRow label="Trains at"
            value={client.trainingGyms?.map(g => g.name).join(', ') || null} />
        </CollapsibleSection>

        <CollapsibleSection title="My Progress">
          <div className="pt-3">
          <SectionBody section={healthSection} rows={2}>
          {metrics.length === 0 ? (
            <p className="text-sm text-ink-500">No health metrics logged yet.</p>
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
              {latestMetric && (
                <div className="mt-2">
                  <BmrSummary bmr={latestMetric.bmr} activityLevel={latestMetric.activityLevel}
                    audience="COACH" />
                </div>
              )}

              {annotationError && (
                <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mt-2">
                  {annotationError}
                </div>
              )}
              <div className="space-y-2 mt-2">
                {[...metrics]
                  .sort((a, b) => new Date(b.recordedAt).getTime() - new Date(a.recordedAt).getTime())
                  .map((m) => {
                    const annotations = annotationsByMetric[m.id] ?? []
                    const adding = addingAnnotationForMetricId === m.id
                    return (
                      <Card key={m.id}>
                        <div className="flex justify-between items-center">
                          <div>
                            <p className="text-sm font-medium text-ink-900">{m.weightKg} kg · {m.heightCm} cm</p>
                            <p className="text-xs text-ink-500">{new Date(m.recordedAt).toLocaleDateString()}</p>
                          </div>
                        </div>

                        {annotations.length > 0 && (
                          <div className="mt-2 pt-2 border-t border-ink-100 space-y-1.5">
                            {annotations.map(a => (
                              <div key={a.id} className="bg-surface-tint-1 rounded-xl px-3 py-2">
                                <p className="text-xs text-ink-700">{a.text}</p>
                                <p className="text-[10px] text-ink-400 mt-0.5">
                                  {a.coachFullName} · {new Date(a.createdAt).toLocaleDateString()}
                                </p>
                              </div>
                            ))}
                          </div>
                        )}

                        {isPackagedClient && (
                          adding ? (
                            <div className="mt-2 pt-2 border-t border-ink-100">
                              <textarea
                                value={annotationText}
                                onChange={e => setAnnotationText(e.target.value)}
                                placeholder="Add context or insight on this entry…"
                                rows={2}
                                autoFocus
                                className="w-full px-3 py-2 rounded-xl border border-ink-200 text-sm outline-none
                                           focus:border-border-brand resize-none"
                              />
                              <div className="flex gap-2 mt-2">
                                <Button variant="ghost" className="flex-1 h-11 text-xs"
                                  onClick={() => { setAddingAnnotationForMetricId(null); setAnnotationText('') }}>
                                  Cancel
                                </Button>
                                <Button className="flex-1 h-11 text-xs" disabled={savingAnnotation || !annotationText.trim()}
                                  onClick={() => handleAddAnnotation(m.id)}>
                                  {savingAnnotation ? 'Saving…' : 'Save'}
                                </Button>
                              </div>
                            </div>
                          ) : (
                            <button
                              className="text-xs font-semibold text-brand mt-2"
                              onClick={() => { setAddingAnnotationForMetricId(m.id); setAnnotationText(''); setAnnotationError(null) }}>
                              + Add annotation
                            </button>
                          )
                        )}
                      </Card>
                    )
                  })}
              </div>
            </>
          )}
          </SectionBody>
          </div>
        </CollapsibleSection>

        {completedBookings.length > 0 && (
          <CollapsibleSection title="Session Notes">
            <div className="pt-3">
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
                        <span className="text-xs text-brand font-semibold">{selected ? 'Hide ↑' : 'Open →'}</span>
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
                                           focus:border-border-brand resize-none"
                              />
                              <Button className="w-full h-11 text-sm mt-2" disabled={savingNoteId === b.id}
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
                                <Button variant="outline" className="w-full h-11 text-sm mt-2"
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
          </CollapsibleSection>
        )}

        {notes.length > 0 && (
          <CollapsibleSection title="Health Notes">
            <div className="space-y-2 pt-3">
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
          </CollapsibleSection>
        )}
      </div>

      <PromptModal
        open={sendingInquiry}
        title={`Send inquiry to ${client.fullName}`}
        label="Message (briefly introduce your services)"
        onCancel={() => setSendingInquiry(false)}
        onConfirm={handleSendInquiry}
      />
    </div>
  )
}
