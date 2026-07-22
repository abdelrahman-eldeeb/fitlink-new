import { useEffect, useState } from 'react'
import { ClipboardList } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { coachesApi } from '../../api/coaches'
import { ApiError } from '../../api/client'
import type { CoachPackageResponse, PackageType } from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function CoachPackages() {
  const { profileId } = useAuth()
  const [packages, setPackages] = useState<CoachPackageResponse[]>([])
  const [isGymAffiliated, setIsGymAffiliated] = useState(false)
  const [name, setName] = useState('')
  const [packageType, setPackageType] = useState<PackageType>('SESSION_COUNT')
  const [onlineOnly, setOnlineOnly] = useState(false)
  const [sessionCount, setSessionCount] = useState('10')
  const [durationDays, setDurationDays] = useState('30')
  const [price, setPrice] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)

  function load() {
    if (!profileId) return
    packagesApi.listForCoach(profileId).then(setPackages)
    coachesApi.getById(profileId).then(c => setIsGymAffiliated(c.affiliatedGymId != null))
  }
  useEffect(load, [profileId])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    if (!profileId) return
    setSubmitting(true); setError(null)
    try {
      await packagesApi.create(profileId, {
        name,
        packageType,
        sessionCount: packageType === 'SESSION_COUNT' ? Number(sessionCount) : null,
        durationDays: packageType === 'TIME_BASED' ? Number(durationDays) : null,
        price: Number(price),
        // Gym-affiliated coaches can only place online packages themselves —
        // the gym places in-person ones on their behalf.
        isOnline: isGymAffiliated ? true : onlineOnly,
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
      <TopHeader title="Packages" subtitle="Sell session bundles or time-based access" />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        {isGymAffiliated && (
          <Card className="bg-teal-50 border border-teal-100">
            <p className="text-sm text-teal-700">
              You're affiliated with a gym, so you can only place online packages here.
              Your gym places in-person packages on your behalf.
            </p>
          </Card>
        )}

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

            {!isGymAffiliated && (
              <div className="flex gap-2">
                {[{ label: 'In-person', value: false }, { label: 'Online', value: true }].map(o => (
                  <button key={o.label} type="button" onClick={() => setOnlineOnly(o.value)}
                    className={`flex-1 h-10 rounded-pill text-sm font-medium border ${
                      onlineOnly === o.value ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-300 text-ink-700'
                    }`}>
                    {o.label}
                  </button>
                ))}
              </div>
            )}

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
          <p className="font-semibold text-ink-900 mb-2">Your packages</p>
          {packages.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-teal-600" />} title="No packages yet" />
          ) : (
            <div className="space-y-2">
              {packages.map(p => (
                <Card key={p.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <div className="flex items-center gap-2">
                        <p className="font-semibold text-ink-900">{p.name}</p>
                        <span className={`text-[10px] font-semibold px-1.5 py-0.5 rounded-pill ${
                          p.isOnline ? 'bg-teal-100 text-teal-700' : 'bg-ink-100 text-ink-600'
                        }`}>
                          {p.isOnline ? 'Online' : 'In-person'}
                        </span>
                      </div>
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
