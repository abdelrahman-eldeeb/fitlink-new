import { useEffect, useState } from 'react'
import { Phone } from 'lucide-react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Spinner } from '../../components/Spinner'
import { LineChart } from '../../components/LineChart'
import { clientsApi } from '../../api/clients'
import { healthApi } from '../../api/health'
import type { ClientDetailResponse, HealthMetricResponse, HealthNoteResponse } from '../../types'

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
  const [client, setClient] = useState<ClientDetailResponse | null>(null)
  const [metrics, setMetrics] = useState<HealthMetricResponse[]>([])
  const [notes, setNotes] = useState<HealthNoteResponse[]>([])
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!clientProfileId) return
    Promise.all([
      clientsApi.getById(Number(clientProfileId)),
      healthApi.getProgressSeries(Number(clientProfileId)).catch(() => [] as HealthMetricResponse[]),
      healthApi.listNotes(Number(clientProfileId)).catch(() => [] as HealthNoteResponse[]),
    ]).then(([c, m, n]) => { setClient(c); setMetrics(m); setNotes(n) }).finally(() => setLoading(false))
  }, [clientProfileId])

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
