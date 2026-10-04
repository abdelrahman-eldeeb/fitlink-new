import { useCallback, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Globe } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { TourViewer, useTourViewerLabels } from '../../components/TourViewer'
import { TourAreaStrip } from '../../components/TourAreaStrip'
import { TourHelp } from '../../components/TourHelp'
import { SectionBody } from '../../components/SectionBody'
import { SkeletonMedia } from '../../components/Skeleton'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import { startAreaOf } from '../../lib/tour'
import type { GymTourResponse } from '../../types'

/**
 * US-28a/US-28b — the gym's own view of its 360° tour.
 *
 * Read-only by design: tours are curated centrally, so an admin uploads the
 * panoramas and places the arrows (Admin → 360° Tours). What a gym manager
 * needs here is to see exactly what a visitor sees — a draft included, which
 * nobody else outside the FitLink team can.
 */
export function GymTour() {
  const { t } = useTranslation()
  const labels = useTourViewerLabels()
  const { profileId } = useAuth()
  const [areaId, setAreaId] = useState<number | null>(null)
  const [viewError, setViewError] = useState(false)
  const [viewerKey, setViewerKey] = useState(0)
  const [helpOpen, setHelpOpen] = useState(false)

  // No tour is not an error here: 404 reads as "none yet".
  const tourSection = useSection(
    () => (profileId
      ? gymsApi.getTour(profileId).catch(err => {
          if (err instanceof ApiError && err.status === 404) return null
          throw err
        })
      : null),
    [profileId],
    null as GymTourResponse | null,
    t('gym.tour.loadFailed'),
  )
  const tour = tourSection.data
  const shownId = areaId ?? (tour ? startAreaOf(tour)?.id ?? null : null)
  const current = tour?.areas.find(a => a.id === shownId) ?? null
  const onViewError = useCallback(() => setViewError(true), [])
  const onHelp = useCallback(() => setHelpOpen(true), [])

  return (
    <div>
      <TopHeader title={t('gym.tour.title')} subtitle={t('gym.tour.subtitle')} />
      <div className="px-5 space-y-3 pb-8">
        <SectionBody section={tourSection} skeleton={<SkeletonMedia />}>
          {!tour || tour.areas.length === 0 ? (
            <EmptyState icon={<Globe className="w-6 h-6 text-brand" />} title={t('gym.tour.empty')} description={t('gym.tour.emptyHint')} />
          ) : (
            <>
              <p className={`text-xs font-medium ${tour.status === 'PUBLISHED' ? 'text-brand' : 'text-ink-500'}`}>
                {tour.status === 'PUBLISHED' ? t('gym.tour.publishedNote') : t('gym.tour.draftNote')}
              </p>
              {viewError && (
                <ErrorBanner message={t('client.gymTour.viewError')}
                  onRetry={() => { setViewError(false); setViewerKey(k => k + 1) }} />
              )}
              <TourViewer key={viewerKey} tour={tour} areaId={shownId} labels={labels}
                onAreaChange={setAreaId} onError={onViewError} onHelp={onHelp}
                className="w-full h-[60vh] rounded-card overflow-hidden" />
              <TourAreaStrip areas={tour.areas} currentId={shownId} onSelect={setAreaId}
                label={t('client.gymTour.areas')} />
              <p className="text-xs text-ink-500 text-center">
                {current && current.links.length > 0 ? t('client.gymTour.hint') : t('client.gymTour.hintNoLinks')}
              </p>
              <Card>
                <p className="text-sm text-ink-700">{t('gym.tour.contact')}</p>
              </Card>
            </>
          )}
        </SectionBody>
      </div>
      <TourHelp open={helpOpen} onClose={() => setHelpOpen(false)} />
    </div>
  )
}
