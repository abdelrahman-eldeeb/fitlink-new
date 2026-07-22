import { useEffect, useState } from 'react'
import { ClipboardList, ChevronLeft } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { packagesApi } from '../../api/packages'
import { ApiError } from '../../api/client'
import type { CoachProfileResponse, CoachPackageResponse, PackageType } from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function GymPackages() {
  const { profileId } = useAuth()
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [selectedCoach, setSelectedCoach] = useState<CoachProfileResponse | null>(null)

  useEffect(() => {
    if (profileId) gymsApi.listAffiliatedCoaches(profileId).then(setCoaches)
  }, [profileId])

  if (selectedCoach && profileId) {
    return (
      <CoachPackagesPanel
        gymId={profileId}
        coach={selectedCoach}
        onBack={() => setSelectedCoach(null)}
      />
    )
  }

  return (
    <div>
      <TopHeader title="Packages" subtitle="Place in-person packages for your affiliated coaches" />
      <div className="px-5 space-y-4 pb-6">
        {coaches.length === 0 ? (
          <EmptyState icon={<ClipboardList className="w-6 h-6 text-teal-600" />} title="No affiliated coaches yet" />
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

function CoachPackagesPanel({
  gymId, coach, onBack,
}: {
  gymId: number
  coach: CoachProfileResponse
  onBack: () => void
}) {
  const [packages, setPackages] = useState<CoachPackageResponse[]>([])
  const [name, setName] = useState('')
  const [packageType, setPackageType] = useState<PackageType>('SESSION_COUNT')
  const [sessionCount, setSessionCount] = useState('10')
  const [durationDays, setDurationDays] = useState('30')
  const [price, setPrice] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)

  function load() {
    packagesApi.listForCoach(coach.id).then(list => setPackages(list.filter(p => !p.isOnline)))
  }
  useEffect(load, [coach.id])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true); setError(null)
    try {
      await packagesApi.createForGymCoach(gymId, coach.id, {
        name,
        packageType,
        sessionCount: packageType === 'SESSION_COUNT' ? Number(sessionCount) : null,
        durationDays: packageType === 'TIME_BASED' ? Number(durationDays) : null,
        price: Number(price),
        isOnline: false,
      })
      setName(''); setPrice('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create package.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleDeactivate(id: number) {
    setBusyId(id)
    try {
      await packagesApi.deactivate(id)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not deactivate.')
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      <TopHeader title={coach.fullName} subtitle="In-person packages" />
      <div className="px-5 space-y-4 pb-6">
        <button onClick={onBack} className="flex items-center gap-1 text-sm font-semibold text-teal-600">
          <ChevronLeft className="w-4 h-4" /> All coaches
        </button>

        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">New package</p>
          <form onSubmit={handleCreate} className="space-y-3">
            <TextField label="Package name" required value={name} onChange={e => setName(e.target.value)}
              placeholder="10-Session Strength Bundle" />

            <div className="flex gap-2">
              {(['SESSION_COUNT', 'TIME_BASED'] as PackageType[]).map(t => (
                <button key={t} type="button" onClick={() => setPackageType(t)}
                  className={`flex-1 h-10 rounded-pill text-sm font-medium border ${
                    packageType === t ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-300 text-ink-700'
                  }`}>
                  {t === 'SESSION_COUNT' ? 'Session bundle' : 'Time-based'}
                </button>
              ))}
            </div>

            {packageType === 'SESSION_COUNT' ? (
              <TextField label="Number of sessions" type="number" min={1} required
                value={sessionCount} onChange={e => setSessionCount(e.target.value)} />
            ) : (
              <TextField label="Access duration (days)" type="number" min={1} required
                value={durationDays} onChange={e => setDurationDays(e.target.value)} />
            )}

            <TextField label="Price (EGP)" type="number" min={0} step="0.01" required
              value={price} onChange={e => setPrice(e.target.value)} placeholder="2000" />

            <Button type="submit" fullWidth disabled={submitting}>
              {submitting ? 'Saving…' : 'Create Package'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">In-person packages</p>
          {packages.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-teal-600" />} title="No packages yet" />
          ) : (
            <div className="space-y-2">
              {packages.map(p => (
                <Card key={p.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <p className="font-semibold text-ink-900">{p.name}</p>
                      <p className="text-xs text-ink-500">
                        {p.packageType === 'SESSION_COUNT'
                          ? `${p.sessionCount} sessions`
                          : `${p.durationDays} days access`}
                      </p>
                      <p className="text-sm font-semibold text-teal-700 mt-1">{formatEGP(p.price)}</p>
                    </div>
                    {p.isActive ? (
                      <button onClick={() => handleDeactivate(p.id)} disabled={busyId === p.id}
                        className="text-xs text-red-600 font-semibold">
                        {busyId === p.id ? 'Saving…' : 'Deactivate'}
                      </button>
                    ) : (
                      <span className="text-xs text-ink-400 font-medium">Inactive</span>
                    )}
                  </div>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
