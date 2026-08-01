import { useEffect, useState } from 'react'
import { useParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Spinner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { PanoramaViewer } from '../../components/PanoramaViewer'
import { gymsApi } from '../../api/gyms'
import type { GymAreaResponse, GymResponse } from '../../types'

/** Full-screen walkthrough: tapping a directional arrow inside the panorama
 *  "walks" the client straight into the linked area, the way they'd move
 *  through the real gym. The pill row below is a fallback jump-to-any-area
 *  picker, for areas the manager hasn't linked yet. */
export function ClientGymTour() {
  const { gymId } = useParams()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [areas, setAreas] = useState<GymAreaResponse[]>([])
  const [currentAreaId, setCurrentAreaId] = useState<number | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!gymId) return
    const id = Number(gymId)
    Promise.all([gymsApi.getById(id), gymsApi.listAreas(id)])
      .then(([gymRes, areaList]) => {
        setGym(gymRes)
        setAreas(areaList)
        setCurrentAreaId(areaList[0]?.id ?? null)
      })
      .finally(() => setLoading(false))
  }, [gymId])

  if (loading) return <Spinner />
  if (!gym) return null

  const current = areas.find(a => a.id === currentAreaId) ?? null

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle={current ? current.areaName : '360° Tour'} />
      <div className="px-5 pb-8 space-y-3">
        {areas.length === 0 || !current ? (
          <EmptyState icon="🌐" title="No tour available" description="This gym hasn't uploaded a 360° tour yet." />
        ) : (
          <>
            {areas.length > 1 && (
              <div className="flex gap-2 overflow-x-auto pb-1">
                {areas.map(a => (
                  <button key={a.id} onClick={() => setCurrentAreaId(a.id)}
                    className={`shrink-0 px-3 h-11 rounded-pill text-xs font-medium border ${
                      currentAreaId === a.id ? 'bg-teal-600 text-white border-teal-600' : 'border-ink-200 text-ink-600'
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
