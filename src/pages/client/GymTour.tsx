import { useCallback, useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useParams } from 'react-router-dom'
import { Globe } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { EmptyState } from '../../components/EmptyState'
import { TourViewer, useTourViewerLabels } from '../../components/TourViewer'
import { TourHelp } from '../../components/TourHelp'
import { ErrorBanner } from '../../components/Spinner'
import { Skeleton } from '../../components/Skeleton'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import { unavailableMessage } from '../../lib/unavailable'
import { startAreaOf } from '../../lib/tour'
import type { GymResponse, GymTourResponse } from '../../types'

/**
 * A gym's 360° tour, for clients and coaches (both routes render this).
 *
 * One walk-through: the visitor enters at the start area and the panorama
 * takes the screen; arrows inside it, placed where the doorways are, walk
 * into the connected areas. There is no area list and no next/previous —
 * where you can go is wherever an arrow points. Back leaves the tour. Only a
 * published tour reaches here — the
 * server answers 404 otherwise, shown as "not available yet".
 */
export function ClientGymTour() {
  const { t } = useTranslation()
  const labels = useTourViewerLabels()
  const { gymId } = useParams()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [tour, setTour] = useState<GymTourResponse | null>(null)
  const [noTour, setNoTour] = useState(false)
  const [areaId, setAreaId] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [viewError, setViewError] = useState(false)
  const [helpOpen, setHelpOpen] = useState(false)
  const [reloadKey, setReloadKey] = useState(0)
  const [viewerKey, setViewerKey] = useState(0)

  useEffect(() => {
    if (!gymId) return
    const id = Number(gymId)
    setLoading(true)
    setNoTour(false)
    gymsApi.getById(id)
      .then(async gymRes => {
        setGym(gymRes)
        try {
          const tourRes = await gymsApi.getTour(id)
          setTour(tourRes)
          setAreaId(startAreaOf(tourRes)?.id ?? null)
        } catch (err) {
          if (err instanceof ApiError && err.status === 404) setNoTour(true)
          else throw err
        }
      })
      .catch(err => setLoadError(unavailableMessage(err, 'gym', t) ?? t('client.gymTour.loadFailed')))
      .finally(() => setLoading(false))
  }, [gymId, reloadKey])

  const onViewError = useCallback(() => setViewError(true), [])
  const onHelp = useCallback(() => setHelpOpen(true), [])

  if (loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-3" aria-busy="true">
        <p className="text-sm text-ink-500">{t('client.gymTour.loadingTour')}</p>
        <Skeleton className="w-full h-[65vh] rounded-card" />
      </div>
    </div>
  )
  if (!gym) return (
    <div>
      <TopHeader title="" showBack />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
    </div>
  )

  const current = tour?.areas.find(a => a.id === areaId) ?? null

  return (
    <div className="h-full flex flex-col">
      <TopHeader title={gym.businessName} subtitle={current ? current.areaName : t('client.gymTour.cardTitle')} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      {noTour || !tour || tour.areas.length === 0 ? (
        <div className="px-5 pb-8">
          <EmptyState icon={<Globe className="w-6 h-6 text-brand" />} title={t('client.gymTour.empty')} description={t('client.gymTour.emptyHint')} />
        </div>
      ) : (
        <>
          {viewError && (
            <ErrorBanner message={t('client.gymTour.viewError')}
              onRetry={() => { setViewError(false); setViewerKey(k => k + 1) }} />
          )}
          <TourViewer key={viewerKey} tour={tour} areaId={areaId} labels={labels}
            onAreaChange={setAreaId} onError={onViewError} onHelp={onHelp}
            className="w-full flex-1 min-h-80" />
          <p className="px-5 py-2 text-xs text-ink-500 text-center">
            {current && current.links.length > 0 ? t('client.gymTour.hint') : t('client.gymTour.hintNoLinks')}
          </p>
        </>
      )}
      <TourHelp open={helpOpen} onClose={() => setHelpOpen(false)} />
    </div>
  )
}
