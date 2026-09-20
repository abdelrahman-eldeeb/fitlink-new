import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Hourglass, Bell } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { waitlistApi } from '../../api/waitlist'
import { sessionTypesApi } from '../../api/sessionTypes'
import { ApiError } from '../../api/client'
import { OutstandingDebtModal } from '../../components/OutstandingDebtModal'
import { isUnpaidFeeError } from '../../lib/blockingErrors'
import type { WaitlistEntryResponse } from '../../types'

function formatDate(fmt: ReturnType<typeof useFormat>, d: string | null) {
  if (!d) return ''
  return fmt.date(d, { weekday: 'short', month: 'short', day: 'numeric' })
}

function Countdown({ expiresAt }: { expiresAt: string }) {
  const { t: tr } = useTranslation()
  const [now, setNow] = useState(Date.now())
  const { showToast } = useToast()
  useEffect(() => {
    const id = setInterval(() => setNow(Date.now()), 1000)
    return () => clearInterval(id)
  }, [])
  const remainingMs = new Date(expiresAt).getTime() - now
  if (remainingMs <= 0) return <span className="text-red-600 font-semibold">{tr('client.waitlist.expired')}</span>
  const mins = Math.floor(remainingMs / 60000)
  const secs = Math.floor((remainingMs % 60000) / 1000)
  return (
    <span className="text-amber-600 font-semibold">
      {tr('client.waitlist.timeLeft', { time: `${mins}:${String(secs).padStart(2, '0')}` })}
    </span>
  )
}

export function ClientWaitlist() {
  const { t: tr } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const navigate = useNavigate()
  const [entries, setEntries] = useState<WaitlistEntryResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [feeBlocked, setFeeBlocked] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [confirmingSlotEntry, setConfirmingSlotEntry] = useState<WaitlistEntryResponse | null>(null)
  const [sessionType, setSessionType] = useState<'INDIVIDUAL' | 'ONLINE'>('INDIVIDUAL')
  const [prices, setPrices] = useState<Record<string, number>>({})
  const [confirming, setConfirming] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)
  const { showToast } = useToast()

  function load() {
    if (!profileId) return
    waitlistApi.listForClient(profileId).then(setEntries)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : tr('client.waitlist.loadFailed')))
      .finally(() => setLoading(false))
  }

  useEffect(load, [profileId])

  // Poll periodically so a freshly-broadcast offer (or someone else claiming
  // it first) shows up without the client needing to manually refresh.
  useEffect(() => {
    const id = setInterval(load, 15000)
    return () => clearInterval(id)
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [profileId])

  async function openSlotConfirm(entry: WaitlistEntryResponse) {
    if (!entry.coachProfileId) return
    setConfirmingSlotEntry(entry)
    setSessionType('INDIVIDUAL')
    try {
      const pricing = await sessionTypesApi.getCoachPricing(entry.coachProfileId)
      const map: Record<string, number> = {}
      pricing.forEach(p => {
        const key = p.sessionTypeName.toLowerCase().includes('online') ? 'ONLINE' : 'INDIVIDUAL'
        map[key] = p.priceEgp
      })
      setPrices(map)
    } catch {
      setPrices({})
    }
  }

  async function handleConfirmSlot() {
    if (!confirmingSlotEntry || !profileId) return
    setConfirming(true); setError(null)
    try {
      await waitlistApi.confirmSlotOffer(confirmingSlotEntry.id, profileId, {
        sessionType,
        price: prices[sessionType] ?? 0,
      })
      showToast(tr('client.waitlist.slotConfirmed'))
      setConfirmingSlotEntry(null)
      load()
      navigate('/client/bookings')
    } catch (err) {
      if (isUnpaidFeeError(err)) { setConfirmingSlotEntry(null); setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : tr('client.waitlist.confirmFailed'))
      setConfirmingSlotEntry(null)
      load()
    } finally {
      setConfirming(false)
    }
  }

  async function handleConfirmClass(entry: WaitlistEntryResponse) {
    if (!profileId) return
    setBusyId(entry.id); setError(null)
    try {
      await waitlistApi.confirmClassOffer(entry.id, profileId, null)
      showToast(tr('client.waitlist.spotConfirmed'))
      load()
      navigate('/client/bookings')
    } catch (err) {
      if (isUnpaidFeeError(err)) { setFeeBlocked(true); return }
      setError(err instanceof ApiError ? err.message : tr('client.waitlist.confirmFailed'))
      load()
    } finally {
      setBusyId(null)
    }
  }

  async function handleLeave(entryId: number) {
    if (!profileId) return
    setBusyId(entryId)
    try {
      await waitlistApi.leave(entryId, profileId)
      showToast(tr('client.waitlist.left'))
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : tr('client.waitlist.leaveFailed'))
    } finally {
      setBusyId(null)
    }
  }

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title={tr('client.profile.waitlist.title')} subtitle={tr('client.profile.waitlist.subtitle')} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  const offers = entries.filter(e => e.status === 'OFFERED')
  const waiting = entries.filter(e => e.status === 'WAITING')

  function targetLabel(e: WaitlistEntryResponse) {
    return e.targetType === 'COACH_SLOT'
      ? `${e.coachName} · ${formatDate(fmt, e.slotDate)} · ${e.startTime?.slice(0, 5)}–${e.endTime?.slice(0, 5)}`
      : `${tr('client.waitlist.classAtGym', { className: e.className, gymName: e.gymName })} · ${formatDate(fmt, e.classDate)} · ${e.classStartTime?.slice(0, 5)}`
  }

  return (
    <div>
      <TopHeader title={tr('client.profile.waitlist.title')} subtitle={tr('client.profile.waitlist.subtitle')} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); load() }} />}
      <div className="px-5 space-y-4 pb-8">
        {error && (
          <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3">
            {error}
          </div>
        )}

        {confirmingSlotEntry && (
          <Dialog label={tr('client.waitlist.confirmSpot')} onClose={() => setConfirmingSlotEntry(null)}
            className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
            <div className="bg-surface rounded-card w-full p-6 shadow-xl">
              <p className="font-bold text-ink-900 mb-1">{tr('client.waitlist.confirmSpot')}</p>
              <p className="text-sm text-ink-500 mb-4">{targetLabel(confirmingSlotEntry)}</p>
              <p className="text-xs font-medium text-ink-600 mb-2">{tr('client.waitlist.sessionType')}</p>
              <div className="flex gap-2 mb-4">
                {(['INDIVIDUAL', 'ONLINE'] as const).map(t => (
                  <button key={t} onClick={() => setSessionType(t)}
                    className={`flex-1 py-2.5 rounded-xl border-2 text-sm font-semibold transition-colors ${
                      sessionType === t ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-ink-200 text-ink-700'
                    }`}>
                    {tr(t === 'INDIVIDUAL' ? 'client.waitlist.individual' : 'deliveryMode.online')}
                    {prices[t] != null && <span className="block text-xs font-normal">{fmt.egp(prices[t])}</span>}
                  </button>
                ))}
              </div>
              <div className="flex gap-3">
                <Button fullWidth variant="outline" onClick={() => setConfirmingSlotEntry(null)}>{tr('common.cancel')}</Button>
                <Button fullWidth disabled={confirming} onClick={handleConfirmSlot}>
                  {confirming ? tr('client.waitlist.confirming') : tr('client.waitlist.confirmBooking')}
                </Button>
              </div>
            </div>
          </Dialog>
        )}

        <div>
          <p className="font-bold text-ink-900 mb-3 inline-flex items-center gap-1.5">
            <Bell className="w-4 h-4 text-amber-600" /> {tr('client.waitlist.activeOffers')}
          </p>
          {offers.length === 0 ? (
            <p className="text-sm text-ink-500">{tr('client.waitlist.noOffers')}</p>
          ) : (
            <div className="space-y-2">
              {offers.map(e => (
                <Card key={e.id} className="border-amber-200 bg-amber-50">
                  <p className="text-sm font-semibold text-ink-900">{targetLabel(e)}</p>
                  <p className="text-xs mt-1">
                    {tr('client.waitlist.spotOpened')} {e.offerExpiresAt && <Countdown expiresAt={e.offerExpiresAt} />}
                  </p>
                  <Button
                    fullWidth className="mt-3 h-10" disabled={busyId === e.id}
                    onClick={() => e.targetType === 'COACH_SLOT' ? openSlotConfirm(e) : handleConfirmClass(e)}
                  >
                    {busyId === e.id ? tr('client.waitlist.confirming') : tr('client.waitlist.claimSpot')}
                  </Button>
                </Card>
              ))}
            </div>
          )}
        </div>

        <div>
          <p className="font-bold text-ink-900 mb-3 inline-flex items-center gap-1.5">
            <Hourglass className="w-4 h-4 text-ink-500" /> {tr('client.waitlist.waiting')}
          </p>
          {waiting.length === 0 ? (
            <EmptyState icon={<Hourglass className="w-6 h-6 text-brand" />} title={tr('client.waitlist.empty')}
              description={tr('client.waitlist.emptyHint')}
              action={{ label: tr('client.memberships.browseGyms'), to: '/client/explore?tab=gyms' }} />
          ) : (
            <div className="space-y-2">
              {waiting.map(e => (
                <Card key={e.id} className="flex justify-between items-center">
                  <p className="text-sm font-medium text-ink-900">{targetLabel(e)}</p>
                  <button onClick={() => handleLeave(e.id)} disabled={busyId === e.id}
                    className="text-xs text-red-600 font-semibold flex-shrink-0 ms-2">
                    {busyId === e.id ? '…' : tr('client.waitlist.leave')}
                  </button>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
      <OutstandingDebtModal open={feeBlocked} onDismiss={() => setFeeBlocked(false)} />
    </div>
  )
}
