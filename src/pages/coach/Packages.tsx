import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { ClipboardList } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { InPersonPausedNotice } from '../../components/InPersonPausedNotice'
import { EmptyState } from '../../components/EmptyState'
import { CollapsibleSection } from '../../components/CollapsibleSection'
import { PackageClientsList } from '../../components/PackageClientsList'
import { ConfirmModal } from '../../components/ConfirmModal'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { coachesApi } from '../../api/coaches'
import { certificationsApi } from '../../api/certifications'
import { ApiError } from '../../api/client'
import type {
  CoachPackageResponse, ClientPackageResponse, PackageType, NutritionEligibilityResponse,
} from '../../types'
import {
  deliveryLabelKey, hasOnlineComponent, type PackageDelivery,
} from '../../lib/packageDelivery'

export function CoachPackages() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [packages, setPackages] = useState<CoachPackageResponse[]>([])
  const { showToast } = useToast()
  const [newOpen, setNewOpen] = useState(false)
  const [isGymAffiliated, setIsGymAffiliated] = useState(false)
  const [name, setName] = useState('')
  const [packageType, setPackageType] = useState<PackageType>('SESSION_COUNT')
  const [delivery, setDelivery] = useState<PackageDelivery>('IN_PERSON')
  const [includesDietPlan, setIncludesDietPlan] = useState(false)
  /** Null until the eligibility call lands; the toggle only appears for a coach
   *  whose nutrition certificate has been approved, since the server refuses
   *  the flag from anyone else. */
  const [nutrition, setNutrition] = useState<NutritionEligibilityResponse | null>(null)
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
      showToast(t(received ? 'coach.packages.paymentConfirmed' : 'coach.packages.paymentRejected'))
      setPendingPayments(prev => prev.filter(p => p.id !== clientPackageId))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.decisionFailed'))
    } finally {
      setPayBusyId(null)
    }
  }

  function load() {
    if (!profileId) return
    packagesApi.listForCoach(profileId).then(setPackages)
    packagesApi.listPendingPaymentsForCoach(profileId).then(setPendingPayments).catch(() => {})
    coachesApi.getById(profileId).then(c => setIsGymAffiliated(c.affiliatedGymId != null))
    certificationsApi.nutritionEligibility(profileId).then(setNutrition).catch(() => {})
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
        // the gym places in-person ones on their behalf, and BOTH is not open
        // to them at all (the server refuses it).
        deliveryMode: isGymAffiliated ? 'ONLINE' : delivery,
        includesDietPlan,
      })
      showToast(t('coach.packages.created'))
      setName(''); setPrice(''); setIncludesDietPlan(false)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.createFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  async function handleReactivate(id: number) {
    setBusyId(id)
    try {
      await packagesApi.reactivate(id)
      showToast(t('coach.packages.reactivated'))
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('coach.packages.reactivateFailed'))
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
      showToast(t('coach.packages.deleted'))
      load()
    } catch (err) {
      // Refusal because clients already bought it is the interesting case, and
      // the server's message is the one that says what to do instead.
      setDeletePkg(null)
      setError(err instanceof ApiError ? err.message : t('coach.packages.deleteFailed'))
    } finally {
      setDeleting(false)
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
      <TopHeader title={t('coach.availability.packages')} subtitle={t('coach.packages.subtitle')} />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}
        <InPersonPausedNotice />

        {isGymAffiliated && (
          <Card className="bg-surface-tint-1 border border-border-brand-subtle">
            <p className="text-sm text-brand">
              You're affiliated with a gym, so you can only place online packages here.
              Your gym places in-person packages on your behalf.
            </p>
          </Card>
        )}


        <CollapsibleSection title={`${t('coach.packages.cashPayments')}${pendingPayments.length ? ` (${pendingPayments.length})` : ''}`}>
          <div className="pt-3">
            {pendingPayments.length === 0 ? (
              <p className="text-sm text-ink-500">
                {t('coach.packages.noCashWaiting')}
              </p>
            ) : (
              <div className="space-y-2">
                {pendingPayments.map(p => (
                  <Card key={p.id} className="border-amber-200 bg-amber-50">
                    <p className="font-semibold text-ink-900">{p.packageName}</p>
                    <p className="text-xs text-ink-500 mt-0.5">
                      {t('coach.packages.clientPaidCash', { name: p.clientName, amount: fmt.egp(Number(p.pricePaid)) })}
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
            )}
          </div>
        </CollapsibleSection>

        <CollapsibleSection title={t('coach.packages.newPackage')} open={newOpen} onOpenChange={setNewOpen}>
          <form onSubmit={handleCreate} className="space-y-3 pt-3">
            <TextField label={t('coach.packages.name')} required value={name} onChange={e => setName(e.target.value)}
              placeholder={t('coach.packages.namePlaceholder')} />

            <div className="flex gap-2">
              {/* Both shapes sell online as well as in person — a session
                  bundle is what makes an online package comparable on price to
                  an in-person one. (`pt`, not `t`: the loop variable used to
                  shadow the translator.) */}
              {(['SESSION_COUNT', 'TIME_BASED'] as PackageType[]).map(pt => (
                <button key={pt} type="button"
                  onClick={() => setPackageType(pt)}
                  className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                    packageType === pt ? 'bg-brand-fill text-on-fill border-border-brand'
                      : 'border-ink-300 text-ink-700'
                  }`}>
                  {t(pt === 'SESSION_COUNT' ? 'coach.packages.sessionBundle' : 'coach.packages.timeBased')}
                </button>
              ))}
            </div>

            {/* Three options, and only for an independent coach. "Both" sells
                one pool of credits the client spends either way, session by
                session — which a gym-affiliated coach cannot offer, because
                their in-person packages belong to the gym. */}
            {!isGymAffiliated && (
              <div className="flex gap-2">
                {(['IN_PERSON', 'ONLINE', 'BOTH'] as PackageDelivery[]).map(mode => (
                  <button key={mode} type="button" onClick={() => setDelivery(mode)}
                    className={`flex-1 h-11 px-2 rounded-pill text-xs font-medium border ${
                      delivery === mode ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                    }`}>
                    {t(deliveryLabelKey(mode))}
                  </button>
                ))}
              </div>
            )}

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

            {/* Only offered to a coach who is actually cleared to write diet
                plans — the alternative is a checkbox that always fails on
                submit. Uncertified coaches see where their certificate stands
                on the Diet plans screen instead. */}
            {nutrition?.canApplyDietPlans && (
              <label className="flex items-start gap-2 text-sm text-ink-700">
                <input type="checkbox" checked={includesDietPlan}
                  onChange={e => setIncludesDietPlan(e.target.checked)}
                  className="w-4 h-4 mt-0.5" />
                <span>
                  {t('coach.packages.includesDietPlan')}
                  <span className="block text-xs text-ink-500">
                    {t('coach.packages.includesDietPlanHint')}
                  </span>
                </span>
              </label>
            )}

            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? t('common.saving') : t('coach.packages.create')}
            </Button>
          </form>
        </CollapsibleSection>

        {/* Who is actually holding these packages, and how much of each is
            left — the renewal conversation lives next to the offerings that
            produced it rather than on a separate screen. */}
        {profileId && (
          <CollapsibleSection title={t('packageClients.title')}>
            <div className="pt-3">
              <PackageClientsList coachProfileId={profileId} />
            </div>
          </CollapsibleSection>
        )}

        <CollapsibleSection title={t('coach.packages.yours')}>
          <div className="pt-3">
          {packages.length === 0 ? (
            <EmptyState icon={<ClipboardList className="w-6 h-6 text-brand" />} title={t('client.packages.empty')}
              action={{ label: t('coach.packages.createOne'), onClick: () => setNewOpen(true) }} />
          ) : (
            <div className="space-y-2">
              {packages.map(p => (
                <Card key={p.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <div className="flex items-center gap-2">
                        <p className="font-semibold text-ink-900">{p.name}</p>
                        <span className={`text-[10px] font-semibold px-1.5 py-0.5 rounded-pill ${
                          hasOnlineComponent(p.deliveryMode, p.isOnline)
                            ? 'bg-surface-tint-2 text-brand' : 'bg-ink-100 text-ink-600'
                        }`}>
                          {t(deliveryLabelKey(p.deliveryMode, p.isOnline))}
                        </span>
                      </div>
                      <p className="text-xs text-ink-500">
                        {p.packageType === 'SESSION_COUNT'
                          ? t('client.packagePay.sessionCount', { count: p.sessionCount ?? 0 })
                          : t('client.packagePay.daysAccess', { count: p.durationDays ?? 0 })}
                      </p>
                      <p className="text-sm font-semibold text-brand mt-1">{fmt.egp(Number(p.price))}</p>
                    </div>
                    <div className="text-end flex-shrink-0">
                      {p.isActive ? (
                        <button onClick={() => handleDeactivate(p.id)} disabled={busyId === p.id}
                          className="text-xs text-red-600 font-semibold">
                          {busyId === p.id ? t('common.saving') : t('coach.packages.deactivate')}
                        </button>
                      ) : (
                        <>
                          <span className="block text-xs text-ink-400 font-medium">{t('coach.packages.inactive')}</span>
                          <button onClick={() => handleReactivate(p.id)} disabled={busyId === p.id}
                            className="text-xs text-brand font-semibold mt-0.5">
                            {busyId === p.id ? t('common.saving') : t('coach.packages.reactivate')}
                          </button>
                        </>
                      )}
                      {/* Deactivate pauses sales; this is for one you never
                          want back on the list. */}
                      <button onClick={() => setDeletePkg(p)} disabled={busyId === p.id}
                        className="block ms-auto text-xs text-ink-400 font-semibold mt-2">
                        {t('common.delete')}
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
        title={t('coach.packages.deleteTitle', { name: deletePkg?.name ?? '' })}
        message={t('coach.packages.deleteMessage')}
        confirmLabel={t('common.delete')}
        destructive
        busy={deleting}
        onCancel={() => setDeletePkg(null)}
        onConfirm={handleDelete}
      />
    </div>
  )
}
