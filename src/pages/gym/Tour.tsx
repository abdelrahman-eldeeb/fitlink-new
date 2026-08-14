import { useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { PanoramaViewer } from '../../components/PanoramaViewer'
import { SectionBody } from '../../components/SectionBody'
import { SkeletonMedia } from '../../components/Skeleton'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import type { GymAreaResponse } from '../../types'

/**
 * US-28a/US-28b — the gym's own view of its 360° tour.
 *
 * Read-only by design: tours are curated centrally, so an admin uploads the
 * panoramas and links the walkthrough (Admin → 360° Tours). What a gym manager
 * needs here is to see exactly what a visitor sees, which is why this renders
 * the same viewer the client and coach get rather than a management console.
 */
export function GymTour() {
  const { profileId } = useAuth()
  const [currentAreaId, setCurrentAreaId] = useState<number | null>(null)

  const areasSection = useSection(
    () => (profileId ? gymsApi.listAreas(profileId) : null),
    [profileId],
    [] as GymAreaResponse[],
    'Could not load your tour.',
  )

  const areas = areasSection.data
  const current = areas.find(a => a.id === currentAreaId) ?? areas[0] ?? null

  return (
    <div>
      <TopHeader title="360° Tour" subtitle="What visitors see when they explore your gym" showBack={false} />
      <div className="px-5 space-y-3 pb-8">
        <SectionBody section={areasSection} skeleton={<SkeletonMedia />}>
          {areas.length === 0 || !current ? (
            <EmptyState
              icon="🌐"
              title="No tour yet"
              description="Tours are set up by the FitLink team. Get in touch and we'll photograph your gym and publish the walkthrough."
            />
          ) : (
            <>
              {areas.length > 1 && (
                <div className="flex gap-2 overflow-x-auto pb-1">
                  {areas.map(a => (
                    <button key={a.id} onClick={() => setCurrentAreaId(a.id)}
                      className={`shrink-0 px-3 h-11 rounded-pill text-xs font-medium border ${
                        current.id === a.id ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
                      }`}>
                      {a.areaName}
                    </button>
                  ))}
                </div>
              )}

              <PanoramaViewer
                panorama={current.panoramaImage}
                className="w-full h-[60vh] rounded-card overflow-hidden"
                links={current.links.map(l => ({ id: l.id, direction: l.direction, label: l.toAreaName }))}
                onNavigate={linkId => {
                  const link = current.links.find(l => l.id === linkId)
                  if (link) setCurrentAreaId(link.toAreaId)
                }}
              />
              <p className="text-xs text-ink-400 text-center">
                Drag to look around{current.links.length > 0 ? ' · tap an arrow to walk through' : ''}
              </p>

              <Card>
                <p className="text-sm text-ink-700">
                  Something out of date? Tours are managed by the FitLink team — contact us
                  and we'll update the panoramas for you.
                </p>
              </Card>
            </>
          )}
        </SectionBody>
      </div>
    </div>
  )
}
