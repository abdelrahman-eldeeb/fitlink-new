import { useEffect, useState } from 'react'
import {
  LineChart, Line, XAxis, YAxis, CartesianGrid,
  Tooltip, ResponsiveContainer,
} from 'recharts'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { TextField, SelectField, TextArea } from '../../components/Fields'
import { useAuth } from '../../context/AuthContext'
import { healthApi } from '../../api/health'
import { ApiError } from '../../api/client'
import type { HealthMetricResponse, HealthNoteResponse, ActivityLevel, NoteType } from '../../types'

// ── Weight chart ──────────────────────────────────────────────────────────────

function WeightChart({ metrics }: { metrics: HealthMetricResponse[] }) {
  if (metrics.length < 2) return null        // need at least 2 points for a line

  const data = [...metrics]
    .sort((a, b) => new Date(a.recordedAt).getTime() - new Date(b.recordedAt).getTime())
    .map(m => ({
      date: new Date(m.recordedAt).toLocaleDateString(undefined, {
        month: 'short', day: 'numeric',
      }),
      weight: m.weightKg,
    }))

  const weights = data.map(d => d.weight)
  const min = Math.floor(Math.min(...weights) - 2)
  const max = Math.ceil(Math.max(...weights) + 2)

  return (
    <Card>
      <p className="font-semibold text-ink-900 mb-4">Weight Over Time</p>
      <ResponsiveContainer width="100%" height={180}>
        <LineChart data={data} margin={{ top: 4, right: 8, left: -20, bottom: 0 }}>
          <CartesianGrid strokeDasharray="3 3" stroke="#F1F5F9" />
          <XAxis
            dataKey="date"
            tick={{ fontSize: 11, fill: '#94A3B8' }}
            tickLine={false}
            axisLine={false}
          />
          <YAxis
            domain={[min, max]}
            tick={{ fontSize: 11, fill: '#94A3B8' }}
            tickLine={false}
            axisLine={false}
            tickFormatter={v => `${v}`}
          />
          <Tooltip
            contentStyle={{ borderRadius: 12, border: 'none', boxShadow: '0 4px 20px rgba(0,0,0,.1)' }}
            formatter={(v: number) => [`${v} kg`, 'Weight']}
          />
          <Line
            type="monotone"
            dataKey="weight"
            stroke="#00C4CC"
            strokeWidth={2.5}
            dot={{ r: 4, fill: '#00C4CC', strokeWidth: 0 }}
            activeDot={{ r: 6 }}
          />
        </LineChart>
      </ResponsiveContainer>
    </Card>
  )
}

// ── Component ─────────────────────────────────────────────────────────────────

const ACTIVITY_LABELS: Record<ActivityLevel, string> = {
  SEDENTARY:        'Sedentary',
  LIGHTLY_ACTIVE:   'Lightly active',
  MODERATELY_ACTIVE:'Moderately active',
  VERY_ACTIVE:      'Very active',
  EXTRA_ACTIVE:     'Extra active',
}

export function ClientHealth() {
  const { profileId } = useAuth()

  const [metrics, setMetrics] = useState<HealthMetricResponse[]>([])
  const [notes,   setNotes]   = useState<HealthNoteResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [toast,   setToast]   = useState<string | null>(null)
  const [error,   setError]   = useState<string | null>(null)

  // Log metrics form
  const [showMetricForm, setShowMetricForm] = useState(false)
  const [weightKg,       setWeightKg]       = useState('')
  const [heightCm,       setHeightCm]       = useState('')
  const [fitnessGoal,    setFitnessGoal]    = useState('')
  const [activityLevel,  setActivityLevel]  = useState<ActivityLevel | ''>('')
  const [medicalInfo,    setMedicalInfo]    = useState('')
  const [savingMetric,   setSavingMetric]   = useState(false)

  // Add note form
  const [showNoteForm,    setShowNoteForm]    = useState(false)
  const [noteType,        setNoteType]        = useState<NoteType>('INJURY')
  const [noteDescription, setNoteDescription] = useState('')
  const [notePdf,         setNotePdf]         = useState<File | null>(null)
  const [savingNote,      setSavingNote]      = useState(false)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  async function load() {
    if (!profileId) return
    const [m, n] = await Promise.all([
      healthApi.listMetrics(profileId).catch(() => [] as HealthMetricResponse[]),
      healthApi.listNotes(profileId).catch(() => [] as HealthNoteResponse[]),
    ])
    setMetrics(m)
    setNotes(n)
    setLoading(false)
  }

  useEffect(() => { load() }, [profileId])

  async function handleLogMetric(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSavingMetric(true); setError(null)
    try {
      await healthApi.logMetric(profileId, {
        weightKg: parseFloat(weightKg),
        heightCm: parseFloat(heightCm),
        fitnessGoal:   fitnessGoal || null,
        activityLevel: (activityLevel as ActivityLevel) || null,
        medicalInfo:   medicalInfo || null,
      })
      setWeightKg(''); setHeightCm(''); setFitnessGoal('')
      setActivityLevel(''); setMedicalInfo('')
      setShowMetricForm(false)
      showToast('Metrics logged ✓')
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save metrics.')
    } finally { setSavingMetric(false) }
  }

  async function readPdfAsBase64(file: File): Promise<string> {
    return new Promise((res, rej) => {
      const r = new FileReader()
      r.onload  = () => res((r.result as string).split(',')[1])
      r.onerror = rej
      r.readAsDataURL(file)
    })
  }

  async function handleAddNote(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSavingNote(true); setError(null)
    try {
      const pdfAttachment = notePdf ? await readPdfAsBase64(notePdf) : undefined
      await healthApi.addNote(profileId, {
        noteType,
        description: noteDescription,
        pdfAttachment,
      })
      setNoteDescription(''); setNotePdf(null)
      setShowNoteForm(false)
      showToast('Note added ✓')
      await load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save note.')
    } finally { setSavingNote(false) }
  }

  const latest = metrics.length > 0
    ? [...metrics].sort((a, b) =>
        new Date(b.recordedAt).getTime() - new Date(a.recordedAt).getTime())[0]
    : null

  return (
    <div>
      <TopHeader title="My Progress" showBack={false} />
      <div className="px-5 pb-8 space-y-5">

        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl px-4 py-3">
            {toast}
          </div>
        )}
        {error && <ErrorBanner message={error} />}

        {loading ? <Spinner /> : (
          <>
            {/* Weight graph — only shown when there are 2+ entries */}
            <WeightChart metrics={metrics} />

            {/* Latest stats */}
            {latest && (
              <Card>
                <p className="font-semibold text-ink-900 mb-3">Current Stats</p>
                <div className="grid grid-cols-3 gap-3 text-center">
                  <StatBox label="Weight" value={`${latest.weightKg} kg`} />
                  <StatBox label="Height" value={`${latest.heightCm} cm`} />
                  <StatBox label="BMR"    value={`${latest.bmr} kcal`} />
                </div>
                {latest.activityLevel && (
                  <p className="text-xs text-ink-500 mt-2">
                    Activity: {ACTIVITY_LABELS[latest.activityLevel as ActivityLevel]}
                  </p>
                )}
                {latest.fitnessGoal && (
                  <p className="text-xs text-ink-500">Goal: {latest.fitnessGoal}</p>
                )}
              </Card>
            )}

            {/* Log new metrics */}
            <section>
              <div className="flex justify-between items-center mb-3">
                <p className="font-bold text-ink-900">Health Metrics</p>
                <button
                  onClick={() => setShowMetricForm(v => !v)}
                  className="text-sm font-semibold text-teal-600"
                >
                  {showMetricForm ? 'Cancel' : '+ Log today'}
                </button>
              </div>

              {showMetricForm && (
                <Card>
                  <form onSubmit={handleLogMetric} className="space-y-3">
                    <div className="grid grid-cols-2 gap-3">
                      <TextField label="Weight (kg)" type="number" step="0.1" required
                        value={weightKg} onChange={e => setWeightKg(e.target.value)} placeholder="70.5" />
                      <TextField label="Height (cm)" type="number" step="0.1" required
                        value={heightCm} onChange={e => setHeightCm(e.target.value)} placeholder="175" />
                    </div>
                    <TextField label="Fitness goal (optional)"
                      value={fitnessGoal} onChange={e => setFitnessGoal(e.target.value)}
                      placeholder="Lose 5 kg by March" />
                    <SelectField label="Activity level (optional)"
                      value={activityLevel} onChange={e => setActivityLevel(e.target.value as ActivityLevel)}>
                      <option value="">Select…</option>
                      {Object.entries(ACTIVITY_LABELS).map(([k, v]) => (
                        <option key={k} value={k}>{v}</option>
                      ))}
                    </SelectField>
                    <TextArea label="Medical info (optional)"
                      value={medicalInfo} onChange={e => setMedicalInfo(e.target.value)}
                      placeholder="Any conditions or medications relevant to your training" />
                    <Button type="submit" fullWidth disabled={savingMetric}>
                      {savingMetric ? 'Saving…' : 'Log Metrics'}
                    </Button>
                  </form>
                </Card>
              )}

              {metrics.length === 0 && !showMetricForm && (
                <EmptyState icon="📊" title="No metrics yet"
                  description="Log your first entry to start tracking progress." />
              )}
            </section>

            {/* Health notes */}
            <section>
              <div className="flex justify-between items-center mb-3">
                <p className="font-bold text-ink-900">Health Notes</p>
                <button
                  onClick={() => setShowNoteForm(v => !v)}
                  className="text-sm font-semibold text-teal-600"
                >
                  {showNoteForm ? 'Cancel' : '+ Add note'}
                </button>
              </div>

              {showNoteForm && (
                <Card>
                  <form onSubmit={handleAddNote} className="space-y-3">
                    <SelectField label="Type" value={noteType}
                      onChange={e => setNoteType(e.target.value as NoteType)}>
                      <option value="INJURY">Injury</option>
                      <option value="MEDICAL">Medical</option>
                    </SelectField>
                    <TextArea label="Description" required
                      value={noteDescription} onChange={e => setNoteDescription(e.target.value)}
                      placeholder={noteType === 'INJURY'
                        ? 'Mild lower back strain, avoid heavy deadlifts'
                        : 'Allergic to penicillin'} />
                    <label className="block">
                      <span className="text-sm font-medium text-ink-700 mb-1.5 block">
                        Attach PDF (optional)
                      </span>
                      <input type="file" accept=".pdf"
                        onChange={e => setNotePdf(e.target.files?.[0] ?? null)}
                        className="text-sm text-ink-700" />
                      {notePdf && <p className="text-xs text-teal-700 mt-1">✓ {notePdf.name}</p>}
                    </label>
                    <Button type="submit" fullWidth disabled={savingNote}>
                      {savingNote ? 'Saving…' : 'Add Note'}
                    </Button>
                  </form>
                </Card>
              )}

              {notes.length === 0 && !showNoteForm ? (
                <EmptyState icon="📝" title="No notes yet" />
              ) : (
                <div className="space-y-2">
                  {notes.map(n => (
                    <Card key={n.id}>
                      <div className="flex justify-between items-start mb-1">
                        <span className={`text-xs font-semibold px-2 py-0.5 rounded-full ${
                          n.noteType === 'INJURY'
                            ? 'bg-red-50 text-red-600'
                            : 'bg-blue-50 text-blue-600'
                        }`}>
                          {n.noteType}
                        </span>
                        <span className="text-xs text-ink-400">
                          {new Date(n.recordedAt).toLocaleDateString()}
                        </span>
                      </div>
                      <p className="text-sm text-ink-700 mt-2">{n.description}</p>
                      {(n as any).pdfAttachment && (
                        <a
                          href={`data:application/pdf;base64,${(n as any).pdfAttachment}`}
                          download={`health-note-${n.id}.pdf`}
                          className="text-xs text-teal-700 font-semibold mt-1 inline-block"
                        >
                          📎 Download attachment
                        </a>
                      )}
                    </Card>
                  ))}
                </div>
              )}
            </section>
          </>
        )}
      </div>
    </div>
  )
}

function StatBox({ label, value }: { label: string; value: string }) {
  return (
    <div className="bg-ink-50 rounded-2xl p-3">
      <p className="text-lg font-bold text-ink-900">{value}</p>
      <p className="text-xs text-ink-500 mt-0.5">{label}</p>
    </div>
  )
}
