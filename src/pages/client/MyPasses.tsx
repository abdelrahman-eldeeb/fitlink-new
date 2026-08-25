import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { QrCode } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { QrPassCard } from '../../components/QrPassCard'
import { qrApi } from '../../api/qr'
import { membershipsApi } from '../../api/memberships'
import { ApiError } from '../../api/client'
import { useAuth } from '../../context/AuthContext'
import type { MyQrResponse, ClientMembershipResponse } from '../../types'

/**
 * Everything the client shows at a desk.
 *
 * Two kinds of thing sit here. Settlement codes — a session, a class place, a
 * package — are issued once when the purchase is made and last minutes; the
 * scan releases the money to whoever earned it, or confirms cash was handed
 * over. Membership entry passes are different: they are minted on demand and
 * rotate every minute, because a membership is scanned again every time the
 * client walks in and a pass that lasted a month would just be a shareable key.
 */
export function MyPasses() {
  const { t } = useTranslation()
  const { user, profileId } = useAuth()
  const [passes, setPasses] = useState<MyQrResponse[]>([])
  const [memberships, setMemberships] = useState<ClientMembershipResponse[]>([])
  const [entryPasses, setEntryPasses] = useState<Record<number, MyQrResponse>>({})
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    if (!user || profileId == null) return
    Promise.all([qrApi.mine(user.id), membershipsApi.listForClient(profileId)])
      .then(([qr, ms]) => {
        // Membership credentials are minted on demand below, so they are
        // filtered out here rather than shown as a stale leftover from a
        // previous visit.
        setPasses(qr.filter(p => p.purpose !== 'MEMBERSHIP'))
        setMemberships(ms.filter(m => new Date(m.expiresAt) > new Date()))
      })
      .catch(err => setError(err instanceof ApiError ? err.message : 'Could not load your passes.'))
      .finally(() => setLoading(false))
  }, [user, profileId])

  const mintEntry = useCallback(async (membershipId: number) => {
    if (!user) throw new Error('not signed in')
    const pass = await qrApi.entryPass(user.id, membershipId)
    setEntryPasses(prev => ({ ...prev, [membershipId]: pass }))
    return pass
  }, [user])

  // One pass per live membership, minted as the screen opens.
  useEffect(() => {
    memberships.forEach(m => {
      if (!entryPasses[m.id]) void mintEntry(m.id).catch(() => {})
    })
  }, [memberships, entryPasses, mintEntry])

  if (loading) return (
    <div>
      <TopHeader title={t('client.passes.title', 'My passes')} showBack={false} />
      <div className="px-5 pt-1"><SkeletonList rows={2} /></div>
    </div>
  )

  const nothing = passes.length === 0 && memberships.length === 0

  return (
    <div>
      <TopHeader
        title={t('client.passes.title', 'My passes')}
        subtitle={t('client.passes.subtitle', 'Show these to be scanned')}
        showBack={false} />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {nothing ? (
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
                    ? <QrPassCard pass={pass} onRefresh={() => mintEntry(m.id)}
                        caption={t('client.passes.entryCaption', 'Scanned at the door · +10 points each visit')} />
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
                <QrPassCard pass={p} />
              </Card>
            ))}
          </div>
        )}
      </div>
    </div>
  )
}
