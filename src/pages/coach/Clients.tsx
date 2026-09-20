import { useMemo, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Apple, ShoppingCart, UserSearch, Users } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { EmptyState } from '../../components/EmptyState'
import { SectionBody } from '../../components/SectionBody'
import { ClientSearchField, LifecycleFilter } from '../../components/ListFilters'
import type { Lifecycle } from '../../components/ListFilters'
import { isHoldingCompleted, isExpiringSoon, matchesName, packageHolding } from '../../lib/lifecycle'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import type { CoachPackageClientResponse } from '../../types'

/* A coach's clients are the ones who bought THEIR packages. Their gym's
   members are the gym's business, not the coach's, so this page no longer
   reaches through the coach's affiliation to list them. */

function groupByClient<T extends { clientProfileId: number; clientFullName: string }>(items: T[]) {
  const groups = new Map<number, T[]>()
  for (const item of items) {
    const list = groups.get(item.clientProfileId) ?? []
    list.push(item)
    groups.set(item.clientProfileId, list)
  }
  return [...groups.values()]
}

// A client can only have one active package with a coach going forward, but
// older data can still have several — only show their most recent active one.
function keepMostRecentPerClient<T extends { clientProfileId: number; purchasedAt: string }>(items: T[]) {
  const groups = new Map<number, T[]>()
  for (const item of items) {
    const list = groups.get(item.clientProfileId) ?? []
    list.push(item)
    groups.set(item.clientProfileId, list)
  }
  return [...groups.values()].map(group =>
    group.reduce((latest, item) =>
      new Date(item.purchasedAt) > new Date(latest.purchasedAt) ? item : latest
    )
  )
}

/** A row that opens the client's profile — or stays put when the server says
 *  the profile would not open (a cash sale the coach turned down is no
 *  relationship), rather than leading to "not found". */
function ProfileCardLink({ clientProfileId, reachable, children }: {
  clientProfileId: number
  reachable: boolean | null | undefined
  children: React.ReactNode
}) {
  if (!reachable) return <div>{children}</div>
  return <Link to={`/coach/clients/${clientProfileId}/profile`}>{children}</Link>
}

export function CoachClients() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const navigate = useNavigate()
  const [selectedPackageByClient, setSelectedPackageByClient] = useState<Record<number, number>>({})
  const [query, setQuery] = useState('')
  const [lifecycle, setLifecycle] = useState<Lifecycle>('active')
  const [expiringOnly, setExpiringOnly] = useState(false)

  const packageSection = useSection(
    () => (profileId ? packagesApi.listClientsForCoach(profileId) : null),
    [profileId], [] as CoachPackageClientResponse[], t('coach.clients.packagesFailed'),
  )

  const packageClients = packageSection.data

  /* Active vs. completed on the shared rule, so a package reads the same here,
     on the coach's Packages page, and in the gym's per-coach panel. */
  const packagePending   = useMemo(
    () => keepMostRecentPerClient(packageClients.filter(p => !isHoldingCompleted(packageHolding(p)))),
    [packageClients])
  const packageCompleted = useMemo(
    () => groupByClient(packageClients.filter(p => isHoldingCompleted(packageHolding(p)))),
    [packageClients])

  const expiringCount = useMemo(
    () => packagePending.filter(p => isExpiringSoon(packageHolding(p))).length, [packagePending])

  const shownActive = packagePending.filter(p =>
    matchesName(p.clientFullName, query)
    && (!expiringOnly || isExpiringSoon(packageHolding(p))))
  // Grouped per client, so a group matches when that client's name does.
  const shownCompleted = packageCompleted.filter(g => matchesName(g[0].clientFullName, query))

  return (
    <div>
      <TopHeader title={t('coach.clients.title')} subtitle={t('coach.clients.subtitle')} showBack={false} />
      <div className="px-5 space-y-6 pb-8">

        <div>
          <div className="flex items-center justify-between gap-3 mb-2">
            <p className="font-semibold text-ink-900">{t('coach.clients.packageClients')}</p>
            {/* The only way in to browsing clients a coach has no package with
                yet — the route had no link from 2026-08-09 until 2026-09-14. */}
            <Link to="/coach/browse-clients"
              className="py-2 -my-2 text-xs text-brand font-semibold inline-flex items-center gap-1 flex-shrink-0">
              <UserSearch className="w-3.5 h-3.5" /> {t('coach.clients.browseAll')}
            </Link>
          </div>
          <SectionBody section={packageSection} rows={3}>

          <div className="space-y-2 mb-3">
            <ClientSearchField value={query} onChange={setQuery} />
            <LifecycleFilter
              value={lifecycle}
              onChange={setLifecycle}
              expiringSoon={expiringOnly}
              onExpiringSoonChange={setExpiringOnly}
              expiringCount={expiringCount}
            />
          </div>

          {lifecycle === 'active' ? (
          shownActive.length === 0 ? (
            <EmptyState icon={<Users className="w-6 h-6 text-brand" />}
              title={packagePending.length === 0 ? t('coach.clients.noActivePackage') : t('filters.noMatches')} />
          ) : (
            <div className="space-y-2">
              {shownActive.map(p => (
                <ProfileCardLink key={p.id} clientProfileId={p.clientProfileId} reachable={p.clientProfileReachable}>
                  <Card className="hover:shadow-card-md transition-shadow">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="font-semibold text-ink-900">{p.clientFullName}</p>
                        <p className="text-xs text-ink-500">
                          {p.packageName} ·{' '}
                          {p.packageType === 'SESSION_COUNT'
                            ? t('coach.clients.sessionsLeft', { count: p.sessionsRemaining ?? 0 })
                            : p.expiresAt
                              ? t('coach.clients.expires', { date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric' }) })
                              : t('coach.clients.unlimited')}
                        </p>
                      </div>
                      {/* Flagged on the row as well as filterable, so a coach
                          scrolling the whole list still spots them. */}
                      {isExpiringSoon(packageHolding(p)) && (
                        <span className="text-[10px] font-semibold px-2 py-1 rounded-pill
                                         bg-amber-50 text-amber-700 flex-shrink-0">
                          {t('filters.expiringSoon')}
                        </span>
                      )}
                    </div>

                    {/* Writing nutrition starts from the client, not from a
                        list of names on another screen. Only on active
                        packages — a finished package buys nothing more.
                        preventDefault stops the surrounding card Link from
                        also firing and sending the coach to the profile. */}
                    <div className="flex gap-2 mt-3">
                      <Button variant="ghost" className="h-9 px-3 flex-1"
                        onClick={e => {
                          e.preventDefault(); e.stopPropagation()
                          navigate(`/coach/diet-plans?clientProfileId=${p.clientProfileId}`
                            + `&clientName=${encodeURIComponent(p.clientFullName)}`)
                        }}>
                        <Apple className="w-4 h-4 me-1.5" /> {t('coach.clients.writeDietPlan')}
                      </Button>
                      <Button variant="ghost" className="h-9 px-3 flex-1"
                        onClick={e => {
                          e.preventDefault(); e.stopPropagation()
                          navigate(`/coach/grocery-lists?clientProfileId=${p.clientProfileId}`
                            + `&clientName=${encodeURIComponent(p.clientFullName)}`)
                        }}>
                        <ShoppingCart className="w-4 h-4 me-1.5" /> {t('coach.clients.writeGroceryList')}
                      </Button>
                    </div>
                  </Card>
                </ProfileCardLink>
              ))}
            </div>
          )
          ) : (
            shownCompleted.length === 0 ? (
              <EmptyState icon={<Users className="w-6 h-6 text-brand" />}
                title={packageCompleted.length === 0 ? t('coach.clients.noCompletedPackage') : t('filters.noMatches')} />
            ) : (
              <div className="space-y-2">
                {shownCompleted.map(group => {
                  const client = group[0]
                  if (group.length === 1) {
                    return (
                      <ProfileCardLink key={client.id} clientProfileId={client.clientProfileId}
                        reachable={client.clientProfileReachable}>
                        <Card className="hover:shadow-card-md transition-shadow">
                          <p className="font-semibold text-ink-900">{client.clientFullName}</p>
                          <p className="text-xs text-ink-500">{client.packageName}</p>
                        </Card>
                      </ProfileCardLink>
                    )
                  }
                  const selectedId = selectedPackageByClient[client.clientProfileId] ?? group[0].id
                  const selected = group.find(g => g.id === selectedId) ?? group[0]
                  return (
                    <Card key={client.clientProfileId}>
                      <div className="flex justify-between items-center gap-3 mb-2">
                        <p className="font-semibold text-ink-900">{client.clientFullName}</p>
                        {group.some(g => g.clientProfileReachable) && (
                          <Link to={`/coach/clients/${client.clientProfileId}/profile`}
                            className="text-xs text-brand font-semibold flex-shrink-0">
                            {t('coach.clients.viewProfile')}
                          </Link>
                        )}
                      </div>
                      <select value={selectedId}
                        onChange={e => setSelectedPackageByClient(prev => ({
                          ...prev, [client.clientProfileId]: Number(e.target.value),
                        }))}
                        className="w-full h-9 px-2 rounded-xl border border-ink-200 text-sm bg-surface outline-none
                                   focus:border-border-brand mb-2">
                        {group.map(g => (
                          <option key={g.id} value={g.id}>
                            {t('coach.clients.purchasedOption', {
                              name: g.packageName,
                              date: fmt.date(g.purchasedAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                            })}
                          </option>
                        ))}
                      </select>
                      <p className="text-xs text-ink-500">
                        {selected.packageType === 'SESSION_COUNT'
                          ? t('coach.clients.sessionsLeft', { count: selected.sessionsRemaining ?? 0 })
                          : selected.expiresAt
                            ? t('coach.clients.expiredOn', { date: fmt.date(selected.expiresAt, { month: 'short', day: 'numeric' }) })
                            : t('coach.clients.unlimited')}
                      </p>
                    </Card>
                  )
                })}
              </div>
            )
          )}
          </SectionBody>
        </div>

      </div>
    </div>
  )
}
