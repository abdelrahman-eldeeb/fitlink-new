import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSection } from '../lib/useSection'
import { coachHealthView } from '../lib/myHealth'
import { HealthMetrics } from './HealthMetrics'
import { ErrorBanner } from './Spinner'
import { SkeletonRows } from './Skeleton'
import { fitnessApi } from '../api/fitness'
import { ApiError } from '../api/client'
import type { CoachHealthResponse } from '../types'

/**
 * A client's My Health, for their coach — on the client's profile and on an
 * upcoming session. The server decides whether this coach may see it (a
 * session still ahead or a live package, and the client sharing); this only
 * shows its answer. Hiding it here would protect nothing.
 */
export function CoachMyHealth({ clientProfileId }: { clientProfileId: number }) {
  const { t } = useTranslation()
  const [notPermitted, setNotPermitted] = useState(false)
  const section = useSection<CoachHealthResponse | null>(
    () => fitnessApi.clientHealth(clientProfileId).catch(e => {
      if (e instanceof ApiError && e.status === 404) { setNotPermitted(true); return null }
      throw e
    }),
    [clientProfileId], null, t('coach.myHealth.loadFailed'))
  const view = coachHealthView(section.data, section.loading, notPermitted, !!section.error)

  if (view.kind === 'loading') return <SkeletonRows rows={2} />
  if (view.kind === 'error') return <ErrorBanner inline message={t('coach.myHealth.loadFailed')} onRetry={section.reload} />
  if (view.kind === 'data' && section.data?.snapshot) {
    return <HealthMetrics bare snapshot={section.data.snapshot} lastSyncedAt={section.data.lastSyncedAt} />
  }
  const text = view.kind === 'notPermitted' ? 'coach.myHealth.notPermitted'
    : view.kind === 'noData' ? 'coach.myHealth.noData' : 'coach.myHealth.notAvailable'
  return <p className="text-sm text-ink-500">{t(text)}</p>
}
