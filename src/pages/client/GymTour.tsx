import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { EmptyState } from '../../components/EmptyState'
import { PanoramaViewer } from '../../components/PanoramaViewer'
import { ErrorBanner } from '../../components/Spinner'
import { Skeleton, SkeletonList } from '../../components/Skeleton'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import { unavailableMessage } from '../../lib/unavailable'
import type { GymAreaResponse, GymResponse } from '../../types'

/** Full-screen walkthrough: tapping a directional arrow inside the panorama
 *  "walks" the client straight into the linked area, the way they'd move
 *  through the real gym. The pill row below is a fallback jump-to-any-area
 *  picker, for areas the manager hasn't linked yet. */
export function ClientGymTour() {
  const { t } = useTranslation()
  const { gymId } = useParams()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [areas, setAreas] = useState<GymAreaResponse[]>([])
  const [currentAreaId, setCurrentAreaId] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!gymId) return
    const id = Number(gymId)
    Promise.all([gymsApi.getById(id), gymsApi.listAreas(id)])
      .then(([gymRes, areaList]) => {
        setGym(gymRes)
        setAreas(areaList)
        setCurrentAreaId(areaList[0]?.id ?? null)
      })
      .catch(err => setLoadError(unavailableMessage(err, 'gym', t)
        ?? (err instanceof ApiError ? err.message : t('client.gymTour.loadFailed'))))
      .finally(() => setLoading(false))
  }, [gymId, reloadKey])

  // Keeps the header (and its back button) on screen while the page's own
  // shape loads, instead of blanking to a centred spinner.
  if (loading) return (
    <div>
      <TopHeader title="" showBack />
      <div className="px-5 pt-1 space-y-4"><Skeleton className="h-5 w-40 rounded-full" /><SkeletonList rows={3} /></div>
    </div>
  )
  // Nothing loaded: the reason, under a header that keeps the back button.
  if (!gym) return (
    <div>
      <TopHeader title="" showBack />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
    </div>
  )

  const current = areas.find(a => a.id === currentAreaId) ?? null

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle={current ? current.areaName : '360° Tour'} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8 space-y-3">
        {areas.length === 0 || !current ? (
          <EmptyState icon="🌐" title={t('client.gymTour.empty')} description={t('client.gymTour.emptyHint')} />
        ) : (
          <>
            {areas.length > 1 && (
              <div className="flex gap-2 overflow-x-auto pb-1">
                {areas.map(a => (
                  <button key={a.id} onClick={() => setCurrentAreaId(a.id)}
                    className={`shrink-0 px-3 h-11 rounded-pill text-xs font-medium border ${
                      currentAreaId === a.id ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
                    }`}>
                    {a.areaName}
                  </button>
                ))}
              </div>
            )}
            <PanoramaViewer
              panorama={current.panoramaImage}
              className="w-full h-[65vh] rounded-card overflow-hidden"
              links={current.links.map(l => ({ id: l.id, direction: l.direction, label: l.toAreaName }))}
              onNavigate={linkId => {
                const link = current.links.find(l => l.id === linkId)
                if (link) setCurrentAreaId(link.toAreaId)
              }}
            />
            <p className="text-xs text-ink-400 text-center">
              Drag to look around{current.links.length > 0 ? ' · tap an arrow to walk through' : ''}
            </p>
          </>
        )}
      </div>
    </div>
  )
}
