import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Calendar } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Button } from '../../components/Button'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { bookingsApi } from '../../api/bookings'
import { coachesApi } from '../../api/coaches'
import { ApiError } from '../../api/client'
import { unavailableMessage } from '../../lib/unavailable'
import { packagesApi } from '../../api/packages'
import { holdsInPersonPackage } from '../../lib/passes'
import { useAuth } from '../../context/AuthContext'
import type { AvailabilitySlotResponse } from '../../types'

export function ClientBookSlot() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { coachProfileId } = useParams()
  const navigate = useNavigate()
  const { profileId } = useAuth()
  const [slots, setSlots] = useState<AvailabilitySlotResponse[]>([])
  const [selected, setSelected] = useState<AvailabilitySlotResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  // The coach's gym is suspended: in-person slots are shown but not offered
  // (owner decision 2026-09-19; the server refuses them anyway) — unless the
  // client already holds a package that books them, which carries on.
  const [inPersonPaused, setInPersonPaused] = useState(false)

  useEffect(() => {
    if (!coachProfileId) return
    const coachId = Number(coachProfileId)
    coachesApi.getById(coachId).then(async c => {
      if (!c.inPersonPaused || profileId == null) { setInPersonPaused(!!c.inPersonPaused); return }
      const held = await packagesApi.listForClient(profileId).catch(() => [])
      setInPersonPaused(!holdsInPersonPackage(held, coachId))
    }).catch(() => {})
  }, [coachProfileId, profileId])

  useEffect(() => {
    if (!coachProfileId) return
    bookingsApi
      .listOpenSlots(Number(coachProfileId))
      .then(setSlots)
      .catch(err => setLoadError(unavailableMessage(err, 'coach', t)
        ?? (err instanceof ApiError ? err.message : t('reschedule.loadFailed'))))
      .finally(() => setLoading(false))
  }, [coachProfileId, reloadKey])

  // Group slots by date so they render like the mockup's calendar + time grid.
  const byDate = slots.reduce<Record<string, AvailabilitySlotResponse[]>>((acc, slot) => {
    acc[slot.slotDate] = acc[slot.slotDate] ?? []
    acc[slot.slotDate].push(slot)
    return acc
  }, {})

  return (
    <div className="flex flex-col h-full">
      <TopHeader title={t('client.bookSlot.title')} subtitle={t('client.bookSlot.subtitle')} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 flex-1">
        {inPersonPaused && (
          <p className="text-xs text-amber-700 bg-amber-50 rounded-xl px-3 py-2 mb-3">
            {t('client.coachDetail.inPersonPausedNote')}
          </p>
        )}
        {loading ? (
          <SkeletonList rows={3} />
        ) : slots.length === 0 ? (
          <EmptyState icon={<Calendar className="w-6 h-6 text-brand" />} title={t('client.bookSlot.noSlots')}
            description={t('client.bookSlot.noSlotsHint')}
            action={{ label: t('client.bookSlot.findAnother'), to: '/client/explore' }} />
        ) : (
          Object.entries(byDate).map(([date, daySlots]) => (
            <div key={date} className="mb-5">
              <p className="font-semibold text-ink-900 mb-2">
                {fmt.date(date, { weekday: 'long', month: 'long', day: 'numeric' })}
              </p>
              <div className="grid grid-cols-3 gap-2">
                {daySlots.map((slot) => (
                  <button
                    key={slot.id}
                    onClick={() => setSelected(slot)}
                    disabled={inPersonPaused && slot.deliveryMode !== 'ONLINE'}
                    className={`h-12 rounded-2xl text-sm font-medium border disabled:opacity-40 ${
                      selected?.id === slot.id
                        ? 'bg-brand-fill text-on-fill border-border-brand'
                        : 'border-ink-300 text-ink-700'
                    }`}
                  >
                    <span className="block leading-tight">{slot.startTime.slice(0, 5)}</span>
                    <span className={`block text-[10px] font-normal leading-tight ${
                      selected?.id === slot.id ? 'text-on-fill' : 'text-ink-500'
                    }`}>
                      {t(slot.deliveryMode === 'ONLINE' ? 'deliveryMode.online' : 'deliveryMode.inPerson')}
                    </span>
                  </button>
                ))}
              </div>
            </div>
          ))
        )}
      </div>
      <div className="px-5 pb-6 pt-3 border-t border-ink-100">
        <Button
          fullWidth
          disabled={!selected}
          onClick={() => {
            if (!selected) return
            // ConfirmBooking needs a session type, not just a slot — without it
            // it bails with "Missing booking details". The slot's own delivery
            // mode decides it, so there is nothing left for the client to pick.
            const online = selected.deliveryMode === 'ONLINE'
            navigate(`/client/coach/${coachProfileId}/confirm`, {
              state: {
                slot: selected,
                sessionType: online ? 'ONLINE' : 'INDIVIDUAL',
                sessionLabel: online ? t('deliveryMode.online') : t('client.bookSlot.individualInPerson'),
              },
            })
          }}
        >
          {t('client.bookSlot.continue')}
        </Button>
      </div>
    </div>
  )
}
