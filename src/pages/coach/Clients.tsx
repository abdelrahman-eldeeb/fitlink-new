import { useMemo, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Apple, ChevronRight, MessageSquare, ShoppingCart, UserSearch } from 'lucide-react'
import { Link, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Initials, StatusDot, StatusTabs } from '../../components/CoachUI'
import { useToast } from '../../components/Toast'
import { conversationsApi } from '../../api/conversations'
import { ApiError } from '../../api/client'
import { SectionBody } from '../../components/SectionBody'
import { ClientSearchField } from '../../components/ListFilters'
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
  return <Link to={`/coach/clients/${clientProfileId}/profile`} className="block active:opacity-70">{children}</Link>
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
  const [openingChat, setOpeningChat] = useState<number | null>(null)
  const { showToast } = useToast()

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

  const tab: 'active' | 'expiring' | 'completed' = lifecycle === 'completed' ? 'completed' : expiringOnly ? 'expiring' : 'active'

  /* The conversation about this client's package, created on first use. */
  async function messageClient(clientPackageId: number) {
    setOpeningChat(clientPackageId)
    try {
      const conversation = await conversationsApi.openForPackage(clientPackageId)
      navigate(`/coach/messages/${conversation.id}`)
    } catch (err) {
      showToast(err instanceof ApiError ? err.message : t('messages.openFailed'), 'error')
    } finally {
      setOpeningChat(null)
    }
  }

  return (
    <div>
      <TopHeader title={t('coach.clients.title')} subtitle={t('coach.clients.subtitle')} showBack={false}
        action={
          <div className="flex items-center gap-2 shrink-0">
            {/* Package conversations live with the clients they are with. */}
            <Link to="/coach/messages" aria-label={t('messages.title')}
              className="w-9 h-9 rounded-full border border-ink-100 text-brand inline-flex items-center justify-center">
              <MessageSquare className="w-4 h-4" aria-hidden />
            </Link>
            {/* The way in to browsing clients a coach has no package with yet. */}
            <Link to="/coach/browse-clients" className="h-9 px-3 rounded-full border border-ink-100 text-xs font-semibold text-brand inline-flex items-center gap-1.5">
              <UserSearch className="w-4 h-4" aria-hidden /> {t('coach.clients.browse')}
            </Link>
          </div>
        } />
      <div className="px-5 pb-8">
        <SectionBody section={packageSection} rows={3}>
          <ClientSearchField value={query} onChange={setQuery} />
          <div className="mt-3">
            <StatusTabs value={tab} onChange={next => {
                setLifecycle(next === 'completed' ? 'completed' : 'active')
                setExpiringOnly(next === 'expiring')
              }} options={[
                { value: 'active', label: t('filters.active'), count: packagePending.length },
                { value: 'expiring', label: t('filters.expiringSoon'), count: expiringCount, tone: 'amber' },
                { value: 'completed', label: t('filters.completed') },
              ]} />
          </div>

          {lifecycle === 'active' ? (
            shownActive.length === 0 ? (
              <div className="py-8">
                <p className="font-bold text-ink-900">
                  {packagePending.length === 0 ? t('coach.clients.noActivePackage') : t('filters.noMatches')}
                </p>
                {packagePending.length === 0 && (
                  <Link to="/coach/packages" className="mt-2 inline-flex items-center gap-1 text-sm font-semibold text-brand">
                    {t('coach.clients.yourPackages')} <ChevronRight className="w-4 h-4 rtl-mirror" aria-hidden />
                  </Link>
                )}
              </div>
            ) : (
              <ul className="divide-y divide-ink-100">
                {shownActive.map(p => {
                  const expiring = isExpiringSoon(packageHolding(p))
                  const clientQuery = `clientProfileId=${p.clientProfileId}&clientName=${encodeURIComponent(p.clientFullName)}`
                  return (
                    <li key={p.id} className="py-4">
                      <ProfileCardLink clientProfileId={p.clientProfileId} reachable={p.clientProfileReachable}>
                        <div className="flex items-center gap-3.5">
                          <Initials name={p.clientFullName} />
                          <div className="flex-1 min-w-0">
                            <div className="flex items-center gap-2">
                              <p className="flex-1 min-w-0 font-semibold text-ink-900 truncate">{p.clientFullName}</p>
                              {/* Flagged on the row as well as filterable. */}
                              <StatusDot tone={expiring ? 'amber' : 'brand'}>
                                {t(expiring ? 'packageClients.expiring' : 'filters.active')}
                              </StatusDot>
                            </div>
                            <p className="text-xs text-ink-500 mt-0.5 truncate">
                              {p.packageName} ·{' '}
                              {p.packageType === 'SESSION_COUNT'
                                ? t('coach.clients.sessionsLeft', { count: p.sessionsRemaining ?? 0 })
                                : p.expiresAt
                                  ? t('coach.clients.expires', { date: fmt.date(p.expiresAt, { month: 'short', day: 'numeric' }) })
                                  : t('coach.clients.unlimited')}
                            </p>
                          </div>
                        </div>
                      </ProfileCardLink>
                      {/* The client's tools, under the client they belong to.
                          Only on active packages — a finished one buys nothing more. */}
                      <div className="flex flex-wrap gap-x-4 gap-y-1 mt-2.5 ps-[58px]">
                        <ToolLink icon={<Apple className="w-4 h-4" />} label={t('coach.clients.dietPlan')}
                          onClick={() => navigate(`/coach/diet-plans?${clientQuery}`)} />
                        <ToolLink icon={<ShoppingCart className="w-4 h-4" />} label={t('coach.clients.groceryList')}
                          onClick={() => navigate(`/coach/grocery-lists?${clientQuery}`)} />
                        <ToolLink icon={<MessageSquare className="w-4 h-4" />} label={t('coach.clients.message')}
                          disabled={openingChat === p.id} onClick={() => { void messageClient(p.id) }} />
                      </div>
                    </li>
                  )
                })}
              </ul>
            )
          ) : (
            shownCompleted.length === 0 ? (
              <p className="font-bold text-ink-900 py-8">
                {packageCompleted.length === 0 ? t('coach.clients.noCompletedPackage') : t('filters.noMatches')}
              </p>
            ) : (
              <ul className="divide-y divide-ink-100">
                {shownCompleted.map(group => {
                  const client = group[0]
                  const selectedId = selectedPackageByClient[client.clientProfileId] ?? group[0].id
                  const selected = group.find(g => g.id === selectedId) ?? group[0]
                  return (
                    <li key={client.clientProfileId} className="py-4">
                      <ProfileCardLink clientProfileId={client.clientProfileId}
                        reachable={group.some(g => g.clientProfileReachable)}>
                        <div className="flex items-center gap-3.5">
                          <Initials name={client.clientFullName} />
                          <div className="flex-1 min-w-0">
                            <div className="flex items-center gap-2">
                              <p className="flex-1 min-w-0 font-semibold text-ink-900 truncate">{client.clientFullName}</p>
                              <StatusDot tone="muted">{t('filters.completed')}</StatusDot>
                            </div>
                            <p className="text-xs text-ink-500 mt-0.5 truncate">
                              {group.length === 1 ? client.packageName : t('coach.clients.packagesCount', { count: group.length })}
                            </p>
                          </div>
                        </div>
                      </ProfileCardLink>
                      {group.length > 1 && (
                        <div className="ps-[58px] mt-2">
                          <select value={selectedId} aria-label={t('coach.clients.packagesCount', { count: group.length })}
                            onChange={e => setSelectedPackageByClient(prev => ({
                              ...prev, [client.clientProfileId]: Number(e.target.value),
                            }))}
                            className="w-full h-9 px-2 rounded-xl border border-ink-100 text-sm bg-surface outline-none focus:border-border-brand">
                            {group.map(g => (
                              <option key={g.id} value={g.id}>
                                {t('coach.clients.purchasedOption', {
                                  name: g.packageName,
                                  date: fmt.date(g.purchasedAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                                })}
                              </option>
                            ))}
                          </select>
                          <p className="text-xs text-ink-500 mt-1">
                            {selected.packageType === 'SESSION_COUNT'
                              ? t('coach.clients.sessionsLeft', { count: selected.sessionsRemaining ?? 0 })
                              : selected.expiresAt
                                ? t('coach.clients.expiredOn', { date: fmt.date(selected.expiresAt, { month: 'short', day: 'numeric' }) })
                                : t('coach.clients.unlimited')}
                          </p>
                        </div>
                      )}
                    </li>
                  )
                })}
              </ul>
            )
          )}
        </SectionBody>
      </div>
    </div>
  )
}

function ToolLink({ icon, label, onClick, disabled = false }: {
  icon: React.ReactNode; label: string; onClick: () => void; disabled?: boolean
}) {
  return (
    <button type="button" onClick={onClick} disabled={disabled}
      className="inline-flex items-center gap-1.5 py-1 text-xs font-semibold text-brand whitespace-nowrap disabled:opacity-50">
      <span aria-hidden>{icon}</span>{label}
    </button>
  )
}
