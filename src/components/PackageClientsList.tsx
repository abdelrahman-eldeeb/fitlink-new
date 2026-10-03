import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { MessageSquare, Users } from 'lucide-react'
import { useFormat } from '../lib/format'
import { EmptyState } from './EmptyState'
import { SkeletonList } from './Skeleton'
import { ClientSearchField } from './ListFilters'
import { Initials, StatusDot, StatusTabs } from './CoachUI'
import type { Lifecycle } from './ListFilters'
import { isHoldingCompleted, isExpiringSoon, matchesName, packageHolding as asHolding } from '../lib/lifecycle'
import { packagesApi } from '../api/packages'
import type { CoachPackageClientResponse } from '../types'

type Tab = 'active' | 'expiring' | 'completed'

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

  const activeCount = packages.filter(p => !isHoldingCompleted(asHolding(p))).length
  const tab: Tab = lifecycle === 'completed' ? 'completed' : expiringOnly ? 'expiring' : 'active'
  function pickTab(next: Tab) {
    setLifecycle(next === 'completed' ? 'completed' : 'active')
    setExpiringOnly(next === 'expiring')
  }

  return (
    <div>
      <ClientSearchField value={query} onChange={setQuery} />
      <div className="mt-3">
        <StatusTabs value={tab} onChange={pickTab} options={[
          { value: 'active', label: t('filters.active'), count: activeCount },
          { value: 'expiring', label: t('filters.expiringSoon'), count: expiringCount, tone: 'amber' },
          { value: 'completed', label: t('filters.completed') },
        ]} />
      </div>

      {shown.length === 0 ? (
        <p className="text-sm text-ink-500 py-6">{t('filters.noMatches')}</p>
      ) : (
        <ul className="divide-y divide-ink-100">
          {shown.map(p => {
            const expiring = isExpiringSoon(asHolding(p))
            const done = isHoldingCompleted(asHolding(p))
            return (
              <li key={p.id} className="flex items-center gap-3.5 py-3.5">
                <Initials name={p.clientFullName} />
                <div className="flex-1 min-w-0">
                  <div className="flex items-center gap-2">
                    <p className="flex-1 min-w-0 font-semibold text-ink-900 truncate">{p.clientFullName}</p>
                    <StatusDot tone={done ? 'muted' : expiring ? 'amber' : 'brand'}>
                      {t(done ? 'filters.completed' : expiring ? 'packageClients.expiring' : 'filters.active')}
                    </StatusDot>
                  </div>
                  <p className="text-xs text-ink-500 mt-0.5 truncate">{p.packageName}</p>
                  <p className="text-xs text-ink-700 mt-0.5">
                    {p.packageType === 'SESSION_COUNT'
                      ? t('packageClients.sessionsLeft', {
                          remaining: p.sessionsRemaining ?? 0,
                          total: p.sessionCount ?? 0,
                        })
                      : p.expiresAt
                        ? t(done ? 'packageClients.ended' : 'packageClients.until', {
                            date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric' }),
                          })
                        : null}
                  </p>
                </div>
                {onMessage && lifecycle === 'active' && (
                  <button disabled={openingChat === p.id} aria-label={t('messages.messageClient')}
                    onClick={() => {
                      setOpeningChat(p.id)
                      void onMessage(p.id).finally(() => setOpeningChat(null))
                    }}
                    className="w-10 h-10 rounded-full bg-surface-tint-1 text-brand flex items-center justify-center shrink-0 disabled:opacity-50">
                    <MessageSquare className="w-[18px] h-[18px]" />
                  </button>
                )}
              </li>
            )
          })}
        </ul>
      )}
    </div>
  )
}
