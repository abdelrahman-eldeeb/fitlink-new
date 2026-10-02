import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Hourglass, Bell, BadgePercent, CalendarClock, Dumbbell, Users } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Button, buttonClass } from '../../components/Button'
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
      <div className="px-5 space-y-6 pb-8">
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

        {/* The hero: what a waitlist is for. The photo is the owner's draft
            artwork (public/img/waitlist-hero.jpg); the icon sits where the
            draft placed it. */}
        <div className="relative w-full overflow-hidden rounded-[24px] bg-ink-900 fl-fade-in" style={{ aspectRatio: '824 / 512' }}>
          <img src="/img/waitlist-hero.jpg" alt="" className="absolute inset-0 w-full h-full object-cover" />
          <div className="absolute inset-0 bg-gradient-to-t from-black/75 via-black/25 to-transparent" aria-hidden />
          <span className="absolute w-14 h-14 rounded-full bg-surface-tint-1 text-brand flex items-center justify-center shadow-card"
            style={{ left: '16.2%', top: '55.6%', transform: 'translate(-50%, -50%)' }} aria-hidden>
            <Hourglass className="w-6 h-6" />
          </span>
          <div className="absolute inset-x-5 bottom-4 text-start">
            <p className="text-[22px] font-bold text-white leading-tight">{tr('trainee.waitlist.heroTitle')}</p>
            <p className="text-sm text-white/85 mt-1">{tr('trainee.waitlist.heroSub')}</p>
          </div>
        </div>

        <section>
          <h2 className="font-bold text-ink-900 mb-2.5 inline-flex items-center gap-2">
            <Bell className="w-[18px] h-[18px] text-amber-600" /> {tr('client.waitlist.activeOffers')}
          </h2>
          {offers.length === 0 ? (
            <div className="flex items-center gap-3 rounded-2xl border border-ink-100 px-4 py-3.5">
              <span className="w-10 h-10 rounded-xl bg-surface-tint-1 text-brand flex items-center justify-center shrink-0" aria-hidden>
                <BadgePercent className="w-5 h-5" />
              </span>
              <span className="min-w-0">
                <span className="block text-sm font-medium text-ink-900">{tr('client.waitlist.noOffers')}</span>
                <span className="block text-xs text-ink-500 mt-0.5">{tr('trainee.waitlist.offersHint')}</span>
              </span>
            </div>
          ) : (
            <div className="space-y-2.5">
              {offers.map(e => (
                <article key={e.id} className="rounded-2xl border border-amber-200 bg-amber-50 p-4 fl-fade-in">
                  <div className="flex items-start gap-3">
                    <span className="w-10 h-10 rounded-xl bg-surface text-amber-700 flex items-center justify-center shrink-0" aria-hidden>
                      {e.targetType === 'COACH_SLOT' ? <Dumbbell className="w-5 h-5" /> : <Users className="w-5 h-5" />}
                    </span>
                    <div className="flex-1 min-w-0">
                      <p className="text-sm font-semibold text-ink-900">{targetLabel(e)}</p>
                      <p className="text-xs mt-1">
                        {tr('client.waitlist.spotOpened')} {e.offerExpiresAt && <Countdown expiresAt={e.offerExpiresAt} />}
                      </p>
                    </div>
                  </div>
                  <Button
                    fullWidth className="mt-3 h-11" disabled={busyId === e.id}
                    onClick={() => e.targetType === 'COACH_SLOT' ? openSlotConfirm(e) : handleConfirmClass(e)}
                  >
                    {busyId === e.id ? tr('client.waitlist.confirming') : tr('client.waitlist.claimSpot')}
                  </Button>
                </article>
              ))}
            </div>
          )}
        </section>

        <section>
          <h2 className="font-bold text-ink-900 mb-2.5 inline-flex items-center gap-2">
            <Hourglass className="w-[18px] h-[18px] text-brand" /> {tr('trainee.waitlist.yours')}
          </h2>
          {waiting.length === 0 ? (
            <div className="rounded-[22px] border border-ink-100 shadow-card px-5 pt-6 pb-5 text-center">
              <CalendarClock className="w-7 h-7 text-brand mx-auto" aria-hidden />
              <p className="font-bold text-ink-900 mt-3">{tr('client.waitlist.empty')}</p>
              <p className="text-sm text-ink-500 mt-1">{tr('client.waitlist.emptyHint')}</p>
              <Link to="/client/explore?tab=gyms" className={buttonClass({ fullWidth: true, className: 'mt-5 inline-flex items-center justify-center' })}>
                {tr('client.memberships.browseGyms')}
              </Link>
            </div>
          ) : (
            <ul className="rounded-[22px] border border-ink-100 shadow-card divide-y divide-ink-100 overflow-hidden">
              {waiting.map(e => (
                <li key={e.id} className="flex items-center gap-3 px-4 py-3.5 fl-fade-in">
                  <span className="w-10 h-10 rounded-xl bg-surface-tint-1 text-brand flex items-center justify-center shrink-0" aria-hidden>
                    {e.targetType === 'COACH_SLOT' ? <Dumbbell className="w-5 h-5" /> : <Users className="w-5 h-5" />}
                  </span>
                  <p className="flex-1 min-w-0 text-sm font-medium text-ink-900">{targetLabel(e)}</p>
                  <button onClick={() => handleLeave(e.id)} disabled={busyId === e.id}
                    className="h-9 px-3 rounded-full text-xs text-red-600 font-semibold shrink-0 hover:bg-red-50">
                    {busyId === e.id ? '…' : tr('client.waitlist.leave')}
                  </button>
                </li>
              ))}
            </ul>
          )}
        </section>
      </div>
      <OutstandingDebtModal open={feeBlocked} onDismiss={() => setFeeBlocked(false)} />
    </div>
  )
}
