import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Phone, Check } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { BmrSummary } from '../../components/BmrSummary'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { CoachMyHealth } from '../../components/CoachMyHealth'
import { Button } from '../../components/Button'
import { LineChart } from '../../components/LineChart'
import { StatusBadge } from '../../components/Badge'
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
      <span className="text-xs font-medium text-ink-900 text-end max-w-[65%]">{value}</span>
    </div>
  )
}

export function CoachClientDetail() {
  const { t } = useTranslation()
  const fmt = useFormat()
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
    [clientProfileId], null as ClientDetailResponse | null, t('coach.clientDetail.loadFailed'),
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
    t('coach.clientDetail.healthFailed'),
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
    t('coach.clientDetail.sessionsFailed'),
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
      setInquiryError(err instanceof ApiError ? err.message : t('coach.clientDetail.inquiryFailed'))
    }
  }

  async function handleSaveNote(bookingId: number) {
    if (!profileId) return
    setSavingNoteId(bookingId); setNoteError(null)
    try {
      await bookingsApi.saveSessionNote(bookingId, profileId, noteDrafts[bookingId] ?? '')
      showToast(t('coach.clientDetail.noteSaved'))
      setEditingNoteId(null)
    } catch (err) {
      setNoteError(err instanceof ApiError ? err.message : t('coach.clientDetail.noteFailed'))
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
      showToast(t('coach.clientDetail.annotationAdded'))
      setAnnotationsByMetric(prev => ({ ...prev, [metricId]: [saved, ...(prev[metricId] ?? [])] }))
      setAddingAnnotationForMetricId(null)
      setAnnotationText('')
    } catch (err) {
      setAnnotationError(err instanceof ApiError ? err.message : t('coach.clientDetail.annotationFailed'))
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

  // The server's word on whether this coach may write here (a class they
  // teach reads only, and only until it ends); the guard refuses regardless.
  const readOnly = client.readOnly === true
  const canAnnotate = isPackagedClient && !readOnly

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

        {readOnly && (
          <Card>
            <p className="font-semibold text-ink-900">{t('coach.clientDetail.viewOnly')}</p>
            <p className="text-xs text-ink-500 mt-0.5">{t('coach.clientDetail.viewOnlyHint')}</p>
          </Card>
        )}

        {inquiryError && (
          <div className="bg-red-50 text-red-700 text-xs rounded-xl px-4 py-3">
            {inquiryError}
          </div>
        )}

        {/* Inquiries are for reaching out to prospective clients only - once
            someone has actually trained with this coach or holds a package
            with them, there's nothing left to "introduce". */}
        {completedBookings.length === 0 && !isPackagedClient && (
          <Card className="flex items-center justify-between">
            <div>
              <p className="font-semibold text-ink-900">{t('coach.clientDetail.introduce')}</p>
              <p className="text-xs text-ink-500 mt-0.5">{t('coach.clientDetail.introduceHint')}</p>
            </div>
            {myInquiry ? (
              <StatusBadge status={myInquiry.status} />
            ) : (
              <Button className="h-11 px-4 text-sm flex-shrink-0" onClick={() => setSendingInquiry(true)}>
                {t('coach.clientDetail.sendInquiry')}
              </Button>
            )}
          </Card>
        )}

        {client.phoneNumber && (
          <Card>
            <p className="font-semibold text-ink-900 mb-2">{t('coach.clientDetail.contact')}</p>
            <a href={`tel:${client.phoneNumber}`} className="py-1 -my-1 text-sm font-semibold text-brand inline-flex items-center gap-1.5">
              <Phone className="w-4 h-4" /> {client.phoneNumber}
            </a>
          </Card>
        )}

        <CollapsibleSection title={t('coach.clientDetail.about')}>
          <InfoRow label={t('auth.field.gender')} value={client.gender ? t(`gender.${client.gender}`, { defaultValue: client.gender }) : null} />
          <InfoRow label={t('auth.field.dateOfBirth')} value={client.dateOfBirth
            ? fmt.date(client.dateOfBirth, { year: 'numeric', month: 'long', day: 'numeric' })
            : null} />
          {/* Training Background folded in here rather than sitting in its own
              section. Clients can name several of each, so these are lists —
              the singular fields below are the fallback for older profiles. */}
          <InfoRow label={t('coach.clientDetail.trainedWith')}
            value={client.previousTrainers?.map(t => t.name).join(', ') || null} />
          <InfoRow label={t('coach.clientDetail.trainsAt')}
            value={client.trainingGyms?.map(g => g.name).join(', ') || null} />
        </CollapsibleSection>

        <CollapsibleSection title={t('client.profile.myProgress.title')}>
          <div className="pt-3">
          <SectionBody section={healthSection} rows={2}>
          {metrics.length === 0 ? (
            <p className="text-sm text-ink-500">{t('coach.clientDetail.noMetrics')}</p>
          ) : (
            <>
              <Card>
                <p className="text-xs font-semibold text-ink-500 uppercase mb-2">{t('client.workouts.weightKg')}</p>
                <LineChart
                  points={[...metrics]
                    .sort((a, b) => new Date(a.recordedAt).getTime() - new Date(b.recordedAt).getTime())
                    .map((m) => ({
                      label: fmt.date(m.recordedAt, { month: 'short', day: 'numeric' }),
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
                <div className="bg-red-50 text-red-700 text-xs rounded-xl px-4 py-3 mt-2">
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
                            <p className="text-xs text-ink-500">{fmt.date(m.recordedAt)}</p>
                          </div>
                        </div>

                        {annotations.length > 0 && (
                          <div className="mt-2 pt-2 border-t border-ink-100 space-y-1.5">
                            {annotations.map(a => (
                              <div key={a.id} className="bg-surface-tint-1 rounded-xl px-3 py-2">
                                <p className="text-xs text-ink-700">{a.text}</p>
                                <p className="text-[10px] text-ink-500 mt-0.5">
                                  {a.coachFullName} · {fmt.date(a.createdAt)}
                                </p>
                              </div>
                            ))}
                          </div>
                        )}

                        {canAnnotate && (
                          adding ? (
                            <div className="mt-2 pt-2 border-t border-ink-100">
                              <textarea
                                value={annotationText}
                                onChange={e => setAnnotationText(e.target.value)}
                                placeholder={t('coach.clientDetail.annotationPlaceholder')}
                                rows={2}
                                autoFocus
                                className="w-full px-3 py-2 rounded-xl border border-line text-sm outline-none
                                           focus:border-border-brand resize-none"
                              />
                              <div className="flex gap-2 mt-2">
                                <Button variant="ghost" className="flex-1 h-11 text-xs"
                                  onClick={() => { setAddingAnnotationForMetricId(null); setAnnotationText('') }}>
                                  {t('common.cancel')}
                                </Button>
                                <Button className="flex-1 h-11 text-xs" disabled={savingAnnotation || !annotationText.trim()}
                                  onClick={() => handleAddAnnotation(m.id)}>
                                  {savingAnnotation ? t('common.saving') : t('common.save')}
                                </Button>
                              </div>
                            </div>
                          ) : (
                            <button
                              className="text-xs font-semibold text-brand mt-2"
                              onClick={() => { setAddingAnnotationForMetricId(m.id); setAnnotationText(''); setAnnotationError(null) }}>
                              {t('coach.clientDetail.addAnnotation')}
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

        {/* What the client's WHOOP measured, if they share it with this coach
            — the server decides (a session ahead or a live package). */}
        <CollapsibleSection title={t('client.myHealth.title')}>
          <div className="pt-3"><CoachMyHealth clientProfileId={client.id} /></div>
        </CollapsibleSection>

        {completedBookings.length > 0 && (
          <CollapsibleSection title={t('coach.clientDetail.sessionNotes')}>
            <div className="pt-3">
            <p className="text-xs text-ink-500 mb-2">
              {t('coach.clientDetail.notesHint')}
            </p>
            {noteError && (
              <div className="bg-red-50 text-red-700 text-xs rounded-xl px-4 py-3 mb-2">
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
                      <button className="w-full flex justify-between items-center text-start"
                        onClick={() => {
                          setSelectedNoteBookingId(selected ? null : b.id)
                          setEditingNoteId(null)
                        }}>
                        <div>
                          <p className="text-xs font-semibold text-ink-500 uppercase">
                            {fmt.date(b.scheduledStart, {
                              weekday: 'short', month: 'short', day: 'numeric',
                            })}
                          </p>
                          <p className="text-xs text-ink-500 mt-0.5">
                            {editable ? t(hasNote ? 'coach.clientDetail.noteAddedEditable' : 'coach.clientDetail.noNoteEditable')
                              : t(hasNote ? 'coach.clientDetail.noteAdded' : 'coach.clientDetail.noNoteClosed')}
                          </p>
                        </div>
                        <span className="text-xs text-brand font-semibold">{t(selected ? 'coach.clientDetail.hide' : 'coach.clientDetail.open')}</span>
                      </button>

                      {selected && (
                        <div className="mt-3 pt-3 border-t border-ink-100">
                          {editing ? (
                            <>
                              <textarea
                                value={noteDrafts[b.id] ?? ''}
                                onChange={e => setNoteDrafts(prev => ({ ...prev, [b.id]: e.target.value }))}
                                placeholder={t('coach.clientDetail.notePlaceholder')}
                                rows={3}
                                autoFocus
                                className="w-full px-3 py-2 rounded-xl border border-line text-sm outline-none
                                           focus:border-border-brand resize-none"
                              />
                              <Button className="w-full h-11 text-sm mt-2" disabled={savingNoteId === b.id}
                                onClick={() => handleSaveNote(b.id)}>
                                {savingNoteId === b.id ? t('common.saving') : (
                                  <span className="inline-flex items-center justify-center gap-1.5">
                                    <Check className="w-3.5 h-3.5" /> {t('coach.clientDetail.saveNote')}
                                  </span>
                                )}
                              </Button>
                            </>
                          ) : (
                            <>
                              <p className="text-sm text-ink-700 bg-ink-100 rounded-xl px-3 py-2">
                                {hasNote ? noteDrafts[b.id] : t('coach.clientDetail.noNoteForSession')}
                              </p>
                              {editable && (
                                <Button variant="outline" className="w-full h-11 text-sm mt-2"
                                  onClick={() => setEditingNoteId(b.id)}>
                                  {t('common.edit')}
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
          <CollapsibleSection title={t('coach.clientDetail.healthNotes')}>
            <div className="space-y-2 pt-3">
              {notes.map((n) => (
                <Card key={n.id}>
                  <div className="flex justify-between items-start">
                    <span className={`text-xs font-semibold px-2 py-0.5 rounded-pill ${
                      n.noteType === 'INJURY' ? 'bg-red-100 text-red-700' : 'bg-amber-100 text-amber-700'
                    }`}>
                      {t(`healthNote.${n.noteType}`, { defaultValue: n.noteType })}
                    </span>
                    <span className="text-xs text-ink-500">
                      {fmt.date(n.recordedAt)}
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
        title={t('coach.clientDetail.inquiryTitle', { name: client.fullName })}
        label={t('coach.clientDetail.inquiryLabel')}
        onCancel={() => setSendingInquiry(false)}
        onConfirm={handleSendInquiry}
      />
    </div>
  )
}
