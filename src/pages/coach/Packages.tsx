import { useEffect, useState } from 'react'
import { ClipboardList } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { ConfirmModal } from '../../components/ConfirmModal'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { coachesApi } from '../../api/coaches'
import { ApiError } from '../../api/client'
import type { CoachPackageResponse, ClientPackageResponse, PackageType } from '../../types'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function CoachPackages() {
  const { profileId } = useAuth()
  const [packages, setPackages] = useState<CoachPackageResponse[]>([])
  const { showToast } = useToast()
  const [newOpen, setNewOpen] = useState(false)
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
  const [deletePkg, setDeletePkg] = useState<CoachPackageResponse | null>(null)
  const [deleting, setDeleting] = useState(false)

  const [pendingPayments, setPendingPayments] = useState<ClientPackageResponse[]>([])
  const [payBusyId, setPayBusyId] = useState<number | null>(null)

  /** Confirming activates the client's package; rejecting voids the purchase. */
  async function handlePaymentDecision(clientPackageId: number, received: boolean) {
    setPayBusyId(clientPackageId)
    try {
      if (received) await packagesApi.confirmPayment(clientPackageId)
      else await packagesApi.rejectPayment(clientPackageId)
      showToast(received ? 'Payment confirmed' : 'Payment rejected')
      setPendingPayments(prev => prev.filter(p => p.id !== clientPackageId))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not record that decision.')
    } finally {
      setPayBusyId(null)
    }
  }

  function load() {
    if (!profileId) return
    packagesApi.listForCoach(profileId).then(setPackages)
    packagesApi.listPendingPaymentsForCoach(profileId).then(setPendingPayments).catch(() => {})
    coachesApi.getById(profileId).then(c => setIsGymAffiliated(c.affiliatedGymId != null))
  }
  useEffect(load, [profileId])

  // Anything a coach places here is online when they're gym-affiliated (the gym
  // places their in-person packages instead), otherwise it follows the toggle.
  const isOnlinePackage = isGymAffiliated || onlineOnly

  // Online coaching is sold as a period of access, never a session tally — the
  // backend rejects the combination, so keep the form from offering it.
  useEffect(() => {
    if (isOnlinePackage) setPackageType('TIME_BASED')
  }, [isOnlinePackage])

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
      showToast('Package created')
      setName(''); setPrice('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create package.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleReactivate(id: number) {
    setBusyId(id)
    try {
      await packagesApi.reactivate(id)
      showToast('Package back on sale')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reactivate.')
    } finally {
      setBusyId(null)
    }
  }

  async function handleDelete() {
    if (deletePkg === null) return
    setDeleting(true)
    setError(null)
    try {
      await packagesApi.delete(deletePkg.id)
      setDeletePkg(null)
      showToast('Package deleted')
      load()
    } catch (err) {
      // Refusal because clients already bought it is the interesting case, and
      // the server's message is the one that says what to do instead.
      setDeletePkg(null)
      setError(err instanceof ApiError ? err.message : 'Could not delete that package.')
    } finally {
      setDeleting(false)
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
      <TopHeader title="Packages" subtitle="Sell session bundles or time-based access" />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        {isGymAffiliated && (
          <Card className="bg-surface-tint-1 border border-border-brand-subtle">
            <p className="text-sm text-brand">
              You're affiliated with a gym, so you can only place online packages here.
              Your gym places in-person packages on your behalf.
            </p>
          </Card>
        )}


        <CollapsibleSection title={`Cash Payments${pendingPayments.length ? ` (${pendingPayments.length})` : ''}`}>
          <div className="pt-3">
            {pendingPayments.length === 0 ? (
              <p className="text-sm text-ink-500">
                Nothing waiting. A package bought with cash lands here and only activates
                once you confirm the money arrived.
              </p>
            ) : (
              <div className="space-y-2">
                {pendingPayments.map(p => (
                  <Card key={p.id} className="border-amber-200 bg-amber-50">
                    <p className="font-semibold text-ink-900">{p.packageName}</p>
                    <p className="text-xs text-ink-500 mt-0.5">
                      {p.clientName} · EGP {Number(p.pricePaid).toFixed(2)} in cash
                      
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
            )}
          </div>
        </CollapsibleSection>

        <CollapsibleSection title="New package" open={newOpen} onOpenChange={setNewOpen}>
          <form onSubmit={handleCreate} className="space-y-3 pt-3">
            <TextField label="Package name" required value={name} onChange={e => setName(e.target.value)}
              placeholder="10-Session Strength Bundle" />

            <div className="flex gap-2">
              {(['SESSION_COUNT', 'TIME_BASED'] as PackageType[]).map(t => {
                const locked = isOnlinePackage && t === 'SESSION_COUNT'
                return (
                  <button key={t} type="button" disabled={locked}
                    onClick={() => setPackageType(t)}
                    className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                      packageType === t ? 'bg-brand-fill text-on-fill border-border-brand'
                        : locked ? 'border-ink-200 text-ink-400'
                        : 'border-ink-300 text-ink-700'
                    }`}>
                    {t === 'SESSION_COUNT' ? 'Session bundle' : 'Time-based'}
                  </button>
                )
              })}
            </div>
            {isOnlinePackage && (
              <p className="text-xs text-ink-500 -mt-1">
                Online packages are time-based only — clients buy a period of access.
              </p>
            )}

            {!isGymAffiliated && (
              <div className="flex gap-2">
                {[{ label: 'In-person', value: false }, { label: 'Online', value: true }].map(o => (
                  <button key={o.label} type="button" onClick={() => setOnlineOnly(o.value)}
                    className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                      onlineOnly === o.value ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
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

            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? 'Saving…' : 'Create Package'}
            </Button>
          </form>
        </CollapsibleSection>

        <CollapsibleSection title="Your packages">
          <div className="pt-3">
          {packages.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title="No packages yet"
              action={{ label: 'Create a package', onClick: () => setNewOpen(true) }} />
          ) : (
            <div className="space-y-2">
              {packages.map(p => (
                <Card key={p.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <div className="flex items-center gap-2">
                        <p className="font-semibold text-ink-900">{p.name}</p>
                        <span className={`text-[10px] font-semibold px-1.5 py-0.5 rounded-pill ${
                          p.isOnline ? 'bg-surface-tint-2 text-brand' : 'bg-ink-100 text-ink-600'
                        }`}>
                          {p.isOnline ? 'Online' : 'In-person'}
                        </span>
                      </div>
                      <p className="text-xs text-ink-500">
                        {p.packageType === 'SESSION_COUNT'
                          ? `${p.sessionCount} sessions`
                          : `${p.durationDays} days access`}
                      </p>
                      <p className="text-sm font-semibold text-brand mt-1">{formatEGP(p.price)}</p>
                    </div>
                    <div className="text-right flex-shrink-0">
                      {p.isActive ? (
                        <button onClick={() => handleDeactivate(p.id)} disabled={busyId === p.id}
                          className="text-xs text-red-600 font-semibold">
                          {busyId === p.id ? 'Saving…' : 'Deactivate'}
                        </button>
                      ) : (
                        <>
                          <span className="block text-xs text-ink-400 font-medium">Inactive</span>
                          <button onClick={() => handleReactivate(p.id)} disabled={busyId === p.id}
                            className="text-xs text-brand font-semibold mt-0.5">
                            {busyId === p.id ? 'Saving…' : 'Reactivate'}
                          </button>
                        </>
                      )}
                      {/* Deactivate pauses sales; this is for one you never
                          want back on the list. */}
                      <button onClick={() => setDeletePkg(p)} disabled={busyId === p.id}
                        className="block ml-auto text-xs text-ink-400 font-semibold mt-2">
                        Delete
                      </button>
                    </div>
                  </div>
                </Card>
              ))}
            </div>
          )}
          </div>
        </CollapsibleSection>
      </div>

      <ConfirmModal
        open={deletePkg !== null}
        title={`Delete "${deletePkg?.name ?? ''}"?`}
        message="This removes the package for good — it can't be reactivated later. Clients who already bought it aren't affected, and a package that has ever sold can't be deleted at all."
        confirmLabel="Delete"
        destructive
        busy={deleting}
        onCancel={() => setDeletePkg(null)}
        onConfirm={handleDelete}
      />
    </div>
  )
}
