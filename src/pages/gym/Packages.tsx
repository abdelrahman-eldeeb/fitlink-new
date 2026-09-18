import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router-dom'
import { ClipboardList, ChevronLeft } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PackageClientsList } from '../../components/PackageClientsList'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { packagesApi } from '../../api/packages'
import { ApiError } from '../../api/client'
import type {
  CoachProfileResponse, CoachPackageResponse, ClientPackageResponse, PackageType,
} from '../../types'

export function GymPackages() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const location = useLocation()
  const navigate = useNavigate()
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const { showToast } = useToast()
  // The open coach lives in the history entry, not in component state, so the
  // header's Back, the phone's Back and a refresh all agree: picking a coach
  // pushes an entry, and going back pops to the picker. Arriving from the
  // roster's "Generate package" button lands on that coach the same way.
  const selectedCoach = (location.state as { coach?: CoachProfileResponse } | null)?.coach ?? null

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
      showToast(t(received ? 'coach.packages.paymentConfirmed' : 'coach.packages.paymentRejected'))
      setPendingPayments(prev => prev.filter(p => p.id !== clientPackageId))
    } catch (err) {
      setPayError(err instanceof ApiError ? err.message : t('coach.packages.decisionFailed'))
    } finally {
      setPayBusyId(null)
    }
  }

  if (selectedCoach && profileId) {
    return (
      <CoachPackagesPanel
        gymId={profileId}
        coach={selectedCoach}
      />
    )
  }

  return (
    <div>
      <TopHeader title={t('coach.availability.packages')} subtitle={t('gym.packages.subtitle')} />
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
                    {p.clientName} · with {p.coachName} · {fmt.egp(p.pricePaid)} in cash
                  </p>
                  <div className="flex gap-2 mt-3">
                    <button disabled={payBusyId === p.id} onClick={() => handlePaymentDecision(p.id, true)}
                      className="flex-1 h-10 rounded-pill bg-brand-fill text-on-fill text-sm font-semibold
                                 disabled:opacity-60">
                      {payBusyId === p.id ? t('common.saving') : t('coach.packages.paymentReceived')}
                    </button>
                    <button disabled={payBusyId === p.id} onClick={() => handlePaymentDecision(p.id, false)}
                      className="flex-1 h-10 rounded-pill border border-ink-200 text-ink-700 text-sm
                                 font-semibold disabled:opacity-60">
                      {t('coach.packages.notPaid')}
                    </button>
                  </div>
                </Card>
              ))}
            </div>
          </div>
        )}

        {coaches.length === 0 ? (
          <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title={t('gym.myCoaches.empty')}
            description={t('gym.myCoaches.emptyHint')}
            action={{ label: t('gym.coaches.browse'), to: '/gym/browse-coaches' }} />
        ) : (
          <div className="space-y-2">
            {coaches.map(c => (
              <button key={c.id} onClick={() => navigate('/gym/packages', { state: { coach: c } })} className="w-full text-start">
                <Card className="flex items-center justify-between hover:shadow-card-md transition-shadow">
                  <div>
                    <p className="font-semibold text-ink-900">{c.fullName}</p>
                    {c.city && <p className="text-xs text-ink-500">{c.city}</p>}
                  </div>
                  <ChevronLeft className="w-4 h-4 text-ink-400 ltr:rotate-180" />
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
  gymId, coach,
}: {
  gymId: number
  coach: CoachProfileResponse
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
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
    // The gym's own shelf: the in-person packages it places for this coach.
    // BOTH cannot appear here — it is independent-coach only.
    packagesApi.listForCoach(coach.id).then(list =>
      setPackages(list.filter(p => p.deliveryMode === 'IN_PERSON')))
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
        deliveryMode: 'IN_PERSON',
      })
      showToast(t('coach.packages.created'))
      setName(''); setPrice('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.createFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleDeactivate(id: number) {
    setBusyId(id)
    try {
      await packagesApi.deactivate(id)
      showToast(t('coach.packages.deactivated'))
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.deactivateFailed'))
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      {/* Back pops to the picker; opened with no history it replaces this
          entry with the picker rather than leaving the packages screen. */}
      <TopHeader title={coach.fullName} subtitle={t('gym.packages.inPersonPackages')} backFallback="/gym/packages" />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">{t('coach.packages.newPackage')}</p>
          <form onSubmit={handleCreate} className="space-y-3">
            <TextField label={t('coach.packages.name')} required value={name} onChange={e => setName(e.target.value)}
              placeholder="10-Session Strength Bundle" />

            <div className="flex gap-2">
              {/* `pt`, not `t` — the loop variable used to shadow the translator. */}
              {(['SESSION_COUNT', 'TIME_BASED'] as PackageType[]).map(pt => (
                <button key={pt} type="button" onClick={() => setPackageType(pt)}
                  className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                    packageType === pt ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                  }`}>
                  {t(pt === 'SESSION_COUNT' ? 'coach.packages.sessionBundle' : 'coach.packages.timeBased')}
                </button>
              ))}
            </div>

            {packageType === 'SESSION_COUNT' ? (
              <TextField label={t('coach.packages.numberOfSessions')} type="number" min={1} required
                value={sessionCount} onChange={e => setSessionCount(e.target.value)} />
            ) : (
              <TextField label={t('coach.packages.durationDays')} type="number" min={1} required
                value={durationDays} onChange={e => setDurationDays(e.target.value)} />
            )}

            {/* Above zero, as the server requires: a package is always sold. */}
            <TextField label={t('coach.packages.priceEgp')} type="number" min="0.01" step="0.01" required
              value={price} onChange={e => setPrice(e.target.value)} placeholder="2000" />

            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? t('common.saving') : t('coach.packages.create')}
            </Button>
          </form>
        </Card>

        {/* The gym sees the same roster the coach does — it carries the gym's
            share of every one of these sales, so who is running out matters to
            them too. */}
        <div>
          <p className="font-semibold text-ink-900 mb-2">{t('packageClients.gymTitle')}</p>
          <PackageClientsList coachProfileId={coach.id} />
        </div>

        <div>
          <p className="font-semibold text-ink-900 mb-2">{t('gym.packages.inPersonPackages')}</p>
          {packages.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />}
              title={t('client.packages.empty')}
              description={t('gym.packages.emptyHint')} />
          ) : (
            <div className="space-y-2">
              {packages.map(p => (
                <Card key={p.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <p className="font-semibold text-ink-900">{p.name}</p>
                      <p className="text-xs text-ink-500">
                        {p.packageType === 'SESSION_COUNT'
                          ? t('client.packagePay.sessionCount', { count: p.sessionCount ?? 0 })
                          : t('client.packagePay.daysAccess', { count: p.durationDays ?? 0 })}
                      </p>
                      <p className="text-sm font-semibold text-brand mt-1">{fmt.egp(p.price)}</p>
                    </div>
                    {p.isActive ? (
                      <button onClick={() => handleDeactivate(p.id)} disabled={busyId === p.id}
                        className="py-2 -my-2 text-xs text-red-600 font-semibold">
                        {busyId === p.id ? t('common.saving') : t('coach.packages.deactivate')}
                      </button>
                    ) : (
                      <span className="text-xs text-ink-400 font-medium">{t('coach.packages.inactive')}</span>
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
