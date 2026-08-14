import { useEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { ClipboardList, ChevronLeft } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { packagesApi } from '../../api/packages'
import { ApiError } from '../../api/client'
import type {
  CoachProfileResponse, CoachPackageResponse, ClientPackageResponse, PackageType,
} from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function GymPackages() {
  const { profileId } = useAuth()
  const location = useLocation()
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const { showToast } = useToast()
  // Arriving from gym/Coaches.tsx's "Generate package" button skips straight
  // to this coach's panel instead of the picker list below.
  const [selectedCoach, setSelectedCoach] = useState<CoachProfileResponse | null>(
    (location.state as { coach?: CoachProfileResponse } | null)?.coach ?? null
  )

  // Cash purchases across every coach at this gym — the gym settles those,
  // so they live on the gym-wide view rather than inside one coach's panel.
  const [pendingPayments, setPendingPayments] = useState<ClientPackageResponse[]>([])
  const [payBusyId, setPayBusyId] = useState<number | null>(null)
  const [payError, setPayError] = useState<string | null>(null)

  useEffect(() => {
    if (!profileId) return
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches)
    packagesApi.listPendingPaymentsForGym(profileId).then(setPendingPayments).catch(() => {})
  }, [profileId])

  /** Confirming activates the client's package; rejecting voids the purchase. */
  async function handlePaymentDecision(clientPackageId: number, received: boolean) {
    setPayBusyId(clientPackageId)
    setPayError(null)
    try {
      if (received) await packagesApi.confirmPayment(clientPackageId)
      else await packagesApi.rejectPayment(clientPackageId)
      showToast(received ? 'Payment confirmed' : 'Payment rejected')
      setPendingPayments(prev => prev.filter(p => p.id !== clientPackageId))
    } catch (err) {
      setPayError(err instanceof ApiError ? err.message : 'Could not record that decision.')
    } finally {
      setPayBusyId(null)
    }
  }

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
        {payError && <ErrorBanner message={payError} />}

        {pendingPayments.length > 0 && (
          <div>
            <p className="font-semibold text-ink-900 mb-2">
              Cash payments to confirm ({pendingPayments.length})
            </p>
            <div className="space-y-2">
              {pendingPayments.map(p => (
                <Card key={p.id} className="border-amber-200 bg-amber-50">
                  <p className="font-semibold text-ink-900">{p.packageName}</p>
                  <p className="text-xs text-ink-500 mt-0.5">
                    {p.clientName} · with {p.coachName} · {formatEGP(p.pricePaid)} in cash
                  </p>
                  <div className="flex gap-2 mt-3">
                    <button disabled={payBusyId === p.id} onClick={() => handlePaymentDecision(p.id, true)}
                      className="flex-1 h-10 rounded-pill bg-brand-fill text-on-fill text-sm font-semibold
                                 disabled:opacity-60">
                      {payBusyId === p.id ? 'Saving…' : 'Payment received'}
                    </button>
                    <button disabled={payBusyId === p.id} onClick={() => handlePaymentDecision(p.id, false)}
                      className="flex-1 h-10 rounded-pill border border-ink-200 text-ink-700 text-sm
                                 font-semibold disabled:opacity-60">
                      Not paid
                    </button>
                  </div>
                </Card>
              ))}
            </div>
          </div>
        )}

        {coaches.length === 0 ? (
          <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title="No affiliated coaches yet"
            description="Affiliate a coach and their sessions show up here."
            action={{ label: 'Browse coaches', to: '/gym/browse-coaches' }} />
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
  const { showToast } = useToast()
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
      showToast('Package created')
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
      showToast('Package deactivated')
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
        <button onClick={onBack} className="flex items-center gap-1 text-sm font-semibold text-brand">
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
                  className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                    packageType === t ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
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

            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? 'Saving…' : 'Create Package'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">In-person packages</p>
          {packages.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />}
              title="No packages yet"
              description="Create one above and this coach can start selling it." />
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
                      <p className="text-sm font-semibold text-brand mt-1">{formatEGP(p.price)}</p>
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
