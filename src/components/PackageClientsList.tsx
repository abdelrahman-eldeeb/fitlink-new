import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { MessageSquare, Users } from 'lucide-react'
import { useFormat } from '../lib/format'
import { Card } from './Card'
import { EmptyState } from './EmptyState'
import { SkeletonList } from './Skeleton'
import { ClientSearchField, LifecycleFilter } from './ListFilters'
import type { Lifecycle } from './ListFilters'
import { isHoldingCompleted, isExpiringSoon, matchesName, packageHolding as asHolding } from '../lib/lifecycle'
import { packagesApi } from '../api/packages'
import type { CoachPackageClientResponse } from '../types'

/**
 * Who is currently holding a coach's packages, searchable by name and split
 * by whether the package still has life in it. Shared by the coach's own
 * Packages page and the gym's view of one of its coaches, because it is the
 * same question asked by two people — the coach chasing a renewal and the gym
 * checking the same coach's book.
 */
export function PackageClientsList({ coachProfileId, onMessage }: {
  coachProfileId: number
  /** The coach's own view: a Message button on each live package, handed the
   *  client package id. The gym reads the same list but is not part of the
   *  conversation, so it passes none — and the call stays out of this shared
   *  component, where the gym's screen would reach it too. */
  onMessage?: (clientPackageId: number) => Promise<void>
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [packages, setPackages] = useState<CoachPackageClientResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [query, setQuery] = useState('')
  const [lifecycle, setLifecycle] = useState<Lifecycle>('active')
  const [expiringOnly, setExpiringOnly] = useState(false)
  const [openingChat, setOpeningChat] = useState<number | null>(null)

  useEffect(() => {
    let cancelled = false
    setLoading(true)
    packagesApi.listClientsForCoach(coachProfileId)
      .then(list => { if (!cancelled) setPackages(list) })
      .catch(() => { if (!cancelled) setPackages([]) })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [coachProfileId])

  /* Recomputed only when the data or the stage changes, not on every
     keystroke — the expiring count sits on the toggle and shouldn't be
     rebuilt while someone is typing a name next to it. */
  const inStage = useMemo(() => packages.filter(p =>
    isHoldingCompleted(asHolding(p)) === (lifecycle === 'completed')), [packages, lifecycle])
  const expiringCount = useMemo(
    () => packages.filter(p => isExpiringSoon(asHolding(p))).length, [packages])

  const shown = inStage.filter(p =>
    matchesName(p.clientFullName, query)
    && (!expiringOnly || lifecycle !== 'active' || isExpiringSoon(asHolding(p))))

  if (loading) return <SkeletonList rows={2} />

  if (packages.length === 0) {
    return (
      <EmptyState
        icon={<Users className="w-6 h-6 text-brand" />}
        title={t('packageClients.empty')}
      />
    )
  }

  return (
    <div className="space-y-3">
      <div className="space-y-2">
        <ClientSearchField value={query} onChange={setQuery} />
        <LifecycleFilter
          value={lifecycle}
          onChange={setLifecycle}
          expiringSoon={expiringOnly}
          onExpiringSoonChange={setExpiringOnly}
          expiringCount={expiringCount}
        />
      </div>

      {shown.length === 0 ? (
        <p className="text-sm text-ink-500 py-2">{t('filters.noMatches')}</p>
      ) : (
        <div className="space-y-2">
          {shown.map(p => {
            const expiring = isExpiringSoon(asHolding(p))
            return (
              <Card key={p.id}>
                <div className="flex items-start justify-between gap-3">
                  <div className="min-w-0">
                    <p className="font-semibold text-ink-900 truncate">{p.clientFullName}</p>
                    <p className="text-xs text-ink-500 mt-0.5 truncate">{p.packageName}</p>
                    <p className="text-xs text-ink-600 mt-1">
                      {p.packageType === 'SESSION_COUNT'
                        ? t('packageClients.sessionsLeft', {
                            remaining: p.sessionsRemaining ?? 0,
                            total: p.sessionCount ?? 0,
                          })
                        : p.expiresAt
                          ? t('packageClients.until', {
                              date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric' }),
                            })
                          : null}
                    </p>
                  </div>
                  {expiring && (
                    <span className="text-[10px] font-semibold px-2 py-1 rounded-pill
                                     bg-amber-50 text-amber-700 flex-shrink-0">
                      {t('filters.expiringSoon')}
                    </span>
                  )}
                </div>
                {onMessage && lifecycle === 'active' && (
                  <button disabled={openingChat === p.id}
                    onClick={() => {
                      setOpeningChat(p.id)
                      void onMessage(p.id).finally(() => setOpeningChat(null))
                    }}
                    className="mt-2 inline-flex items-center gap-1.5 py-1.5 text-sm font-semibold text-brand
                               disabled:opacity-50">
                    <MessageSquare className="w-4 h-4" />
                    {t('messages.messageClient')}
                  </button>
                )}
              </Card>
            )
          })}
        </div>
      )}
    </div>
  )
}
