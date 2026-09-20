import { useCallback, useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { QrCode, ShieldCheck } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { QrPassCard } from '../../components/QrPassCard'
import { OutstandingDebtModal } from '../../components/OutstandingDebtModal'
import { isUnpaidFeeError } from '../../lib/blockingErrors'
import { qrApi } from '../../api/qr'
import { membershipsApi } from '../../api/memberships'
import { packagesApi } from '../../api/packages'
import { useFormat } from '../../lib/format'
import { isScannablePackage } from '../../lib/passes'
import { ApiError } from '../../api/client'
import { useAuth } from '../../context/AuthContext'
import type { MyQrResponse, ClientMembershipResponse, ClientPackageResponse } from '../../types'

/**
 * Everything the client shows at a desk.
 *
 * Two kinds of thing sit here. Settlement codes — a session, a class place, a
 * package — are issued once when the purchase is made and last minutes; the
 * scan confirms the visit — which is what lets admin send the held card money
 * to whoever earned it — or confirms cash was handed over. Membership entry passes are different: they are minted on demand and
 * rotate every minute, because a membership is scanned again every time the
 * client walks in and a pass that lasted a month would just be a shareable key.
 */
export function MyPasses() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user, profileId } = useAuth()
  const [passes, setPasses] = useState<MyQrResponse[]>([])
  const [memberships, setMemberships] = useState<ClientMembershipResponse[]>([])
  const [packages, setPackages] = useState<ClientPackageResponse[]>([])
  const [entryPasses, setEntryPasses] = useState<Record<number, MyQrResponse>>({})
  const [packagePasses, setPackagePasses] = useState<Record<number, MyQrResponse>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  // A client who owes money is refused every pass and code (ClientDebtGuard):
  // the codes come off the screen and the debt dialog explains where to pay.
  const [owes, setOwes] = useState(false)
  const [debtDialog, setDebtDialog] = useState(false)
  const onPassError = useCallback((err: unknown) => {
    if (!isUnpaidFeeError(err)) return
    setOwes(prev => {
      if (!prev) setDebtDialog(true)
      return true
    })
  }, [])

  // Draws already on their way. StrictMode runs each effect twice on mount, and
  // two draws for one pass revoke each other's code — the second answered 500.
  const drawing = useRef(new Set<string>())
  const drawOnce = useCallback((key: string, draw: () => Promise<unknown>) => {
    if (drawing.current.has(key)) return
    drawing.current.add(key)
    void draw().catch(onPassError).finally(() => { drawing.current.delete(key) })
  }, [onPassError])

  useEffect(() => {
    if (!user || profileId == null) return
    Promise.all([
      qrApi.mine(user.id),
      membershipsApi.listForClient(profileId),
      packagesApi.listForClient(profileId),
    ])
      .then(([qr, ms, pk]) => {
        // Membership and package passes are minted on demand below, on this
        // device, so they are filtered out here rather than shown as a stale
        // leftover (the server leaves them out of the list as well).
        setPasses(qr.filter(p => p.purpose !== 'MEMBERSHIP' && p.purpose !== 'PACKAGE'))
        setMemberships(ms.filter(m => new Date(m.expiresAt) > new Date()))
        setPackages(pk.filter(isScannablePackage))
      })
      .catch(err => {
        // In debt the list itself is refused (owner, 2026-09-19): the notice
        // and the debt dialog take its place, not a load error.
        if (isUnpaidFeeError(err)) { onPassError(err); return }
        setError(err instanceof ApiError ? err.message : t('client.passes.loadFailed'))
      })
      .finally(() => setLoading(false))
  }, [user, profileId, onPassError])

  const mintEntry = useCallback(async (membershipId: number) => {
    if (!user) throw new Error('not signed in')
    const pass = await qrApi.entryPass(user.id, membershipId)
    setEntryPasses(prev => ({ ...prev, [membershipId]: pass }))
    return pass
  }, [user])

  // One pass per live membership, minted as the screen opens.
  useEffect(() => {
    memberships.forEach(m => {
      if (!entryPasses[m.id]) drawOnce(`membership-${m.id}`, () => mintEntry(m.id))
    })
  }, [memberships, entryPasses, mintEntry, drawOnce])

  const mintPackage = useCallback(async (clientPackageId: number) => {
    if (!user) throw new Error('not signed in')
    const pass = await qrApi.packagePass(user.id, clientPackageId)
    setPackagePasses(prev => ({ ...prev, [clientPackageId]: pass }))
    return pass
  }, [user])

  // The same for each package that can be scanned right now.
  useEffect(() => {
    packages.forEach(p => {
      if (!packagePasses[p.id]) drawOnce(`package-${p.id}`, () => mintPackage(p.id))
    })
  }, [packages, packagePasses, mintPackage, drawOnce])

  if (loading) return (
    <div>
      <TopHeader title={t('client.passes.title', 'My passes')} />
      <div className="px-5 pt-1"><SkeletonList rows={2} /></div>
    </div>
  )

  const nothing = passes.length === 0 && memberships.length === 0 && packages.length === 0

  return (
    <div>
      <TopHeader
        title={t('client.passes.title', 'My passes')}
        subtitle={t('client.passes.subtitle', 'Show these to be scanned')} />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        <OutstandingDebtModal open={debtDialog} onDismiss={() => setDebtDialog(false)} />
        {owes && (
          <div role="alert" className="rounded-card border border-amber-200 bg-amber-50 px-4 py-3 mt-1">
            <p className="text-sm font-semibold text-ink-900">{t('client.debt.title')}</p>
            <p className="text-xs text-ink-700 mt-1">{t('client.passes.debtBlocked')}</p>
            <Link to="/client/credit" className="inline-block mt-2 text-xs font-semibold text-brand">
              {t('client.debt.pay')}
            </Link>
          </div>
        )}
        {/* Who scans, and with what. The code is plain text to any other
            camera, so this is the whole of what a client needs to know. */}
        {!nothing && !owes && (
          <div className="flex items-start gap-2.5 rounded-card bg-surface-tint-1 px-4 py-3 mt-1">
            <ShieldCheck className="w-4 h-4 text-brand flex-shrink-0 mt-0.5" />
            <div>
              <p className="text-xs text-ink-700">{t('client.passes.instruction')}</p>
              <p className="text-xs font-semibold text-ink-900 mt-1">{t('client.passes.inAppOnly')}</p>
            </div>
          </div>
        )}
        {owes ? null : nothing ? (
          <EmptyState icon={<QrCode className="w-6 h-6 text-brand" />}
                      title={t('client.passes.empty', 'Nothing to show yet')} />
        ) : (
          <div className="space-y-3 mt-3">
            {memberships.map(m => {
              const pass = entryPasses[m.id]
              return (
                <Card key={`m-${m.id}`}>
                  <p className="text-xs font-semibold text-ink-700 mb-3">
                    {t('client.passes.gymEntry', 'Gym entry')}
                  </p>
                  {pass
                    ? <QrPassCard pass={pass} onRefresh={() => mintEntry(m.id)} onError={onPassError}
                        caption={t('client.passes.entryCaption', 'Scanned at the door · +10 points each visit')} />
                    : <div className="py-8"><SkeletonList rows={1} /></div>}
                </Card>
              )
            })}
            {packages.map(p => {
              const pass = packagePasses[p.id]
              return (
                <Card key={`p-${p.id}`}>
                  <p className="text-xs font-semibold text-ink-700 mb-3">
                    {t('client.passes.packageVisit')}
                  </p>
                  {pass
                    ? <QrPassCard pass={pass} onRefresh={() => mintPackage(p.id)} onError={onPassError}
                        caption={p.sessionsRemaining != null
                          ? t('client.passes.packageSessionsLeft', { count: p.sessionsRemaining })
                          : p.expiresAt
                            ? t('client.passes.packageUntil', { date: fmt.date(p.expiresAt) })
                            : undefined} />
                    : <div className="py-8"><SkeletonList rows={1} /></div>}
                </Card>
              )
            })}
            {passes.map(p => (
              <Card key={p.publicId}>
                <p className="text-xs font-semibold text-ink-700 mb-3">
                  {p.settlementMode === 'CONFIRM_CASH'
                    ? t('client.passes.payAtDesk', 'Pay at the desk')
                    : t('client.passes.checkIn', 'Check in')}
                </p>
                <QrPassCard pass={p} onError={onPassError} />
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
