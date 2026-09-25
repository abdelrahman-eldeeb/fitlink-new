import { useEffect, useState } from 'react'
import { Landmark, Search } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { financeApi } from '../../api/finance'
import { ApiError } from '../../api/client'
import type {
  FinanceTransaction, FinanceSummary, AdminPackagePurchase, AdminMembershipPurchase, PurchasePayoutStatus,
} from '../../types'

/** Admin screens are English-only — same local helper as QR codes and Dashboard. */
function formatEGP(n: number | null | undefined) {
  return `EGP ${(n ?? 0).toFixed(2)}`
}

function shortDate(iso: string | null) {
  if (!iso) return '—'
  return new Date(iso).toLocaleString(undefined,
    { year: 'numeric', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

const TYPE_LABEL: Record<FinanceTransaction['type'], string> = {
  CLIENT_PAYMENT: 'Client → FitLink',
  COACH_PAYOUT: 'FitLink → Coach',
  GYM_PAYOUT: 'FitLink → Gym',
  CLIENT_REFUND: 'Refund → Client',
  TOKEN_PURCHASE: 'Client → Tokens',
}

const TYPE_TONE: Record<FinanceTransaction['type'], string> = {
  CLIENT_PAYMENT: 'bg-surface-tint-1 text-ink-700',
  COACH_PAYOUT: 'bg-emerald-50 text-emerald-700',
  GYM_PAYOUT: 'bg-emerald-50 text-emerald-700',
  CLIENT_REFUND: 'bg-amber-50 text-amber-700',
  TOKEN_PURCHASE: 'bg-surface-tint-1 text-brand',
}

const PAYOUT_LABEL: Record<PurchasePayoutStatus, string> = {
  PENDING: 'Payout due — send from QR codes → Send money',
  SENT: 'Sent',
  // Historical cash only: cash was removed (phase_bu), so no new row is either.
  DIRECT: 'Paid directly (historical cash)',
  AWAITING_PAYMENT: 'Historical cash, never confirmed',
  REFUNDED: 'Refunded',
  NONE: '—',
}

const TABS = [
  { key: 'LEDGER', label: 'Transactions' },
  { key: 'PACKAGES', label: 'Packages' },
  { key: 'MEMBERSHIPS', label: 'Memberships' },
] as const

const TYPES = ['ALL', 'CLIENT_PAYMENT', 'COACH_PAYOUT', 'GYM_PAYOUT', 'CLIENT_REFUND', 'TOKEN_PURCHASE'] as const
const SOURCES = ['ALL', 'BOOKING', 'CLASS', 'PACKAGE', 'MEMBERSHIP', 'TOKENS'] as const

function Chip({ active, onClick, children }: { active: boolean; onClick: () => void; children: React.ReactNode }) {
  return (
    <button type="button" onClick={onClick}
      className={`h-8 px-3 rounded-pill text-[11px] font-semibold whitespace-nowrap ${
        active ? 'bg-brand-fill text-on-fill' : 'border border-border-brand-subtle text-ink-700'}`}>
      {children}
    </button>
  )
}

/**
 * Admin → Finance: every movement of money (client payments, coach and gym
 * payouts, client refunds) with its source and the admin who moved it, the
 * totals, and every package and membership purchase with its payout status.
 * Read only — money is sent from QR codes → Send money, refunds from Bookings.
 */
export function AdminFinance() {
  const [tab, setTab] = useState<typeof TABS[number]['key']>('LEDGER')
  const [summary, setSummary] = useState<FinanceSummary | null>(null)
  const [rows, setRows] = useState<FinanceTransaction[]>([])
  const [packages, setPackages] = useState<AdminPackagePurchase[]>([])
  const [memberships, setMemberships] = useState<AdminMembershipPurchase[]>([])
  const [type, setType] = useState<string>('ALL')
  const [source, setSource] = useState<string>('ALL')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [q, setQ] = useState('')
  const [search, setSearch] = useState('')
  const [page, setPage] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [total, setTotal] = useState(0)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    setLoading(true); setError(null)
    const work = tab === 'LEDGER'
      ? Promise.all([
          financeApi.summary(from || undefined, to || undefined),
          financeApi.transactions({ type, source, from: from || undefined, to: to || undefined, q: search, page }),
        ]).then(([s, p]) => {
          setSummary(s)
          setRows(prev => page === 0 ? p.items : [...prev, ...p.items])
          setHasMore(p.hasMore); setTotal(p.total)
        })
      : tab === 'PACKAGES'
        ? financeApi.packages(search).then(setPackages)
        : financeApi.memberships(search).then(setMemberships)
    work.catch(err => setError(err instanceof ApiError ? err.message : 'Could not load finance.'))
      .finally(() => setLoading(false))
  }, [tab, type, source, from, to, search, page])

  function refilter(fn: () => void) { fn(); setPage(0) }

  return (
    <div>
      <TopHeader title="Finance" subtitle="Every movement of money, and why" />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}

        {summary && tab === 'LEDGER' && (
          <div className="grid grid-cols-2 gap-2 mt-3">
            {[
              { label: 'Client payments', value: summary.clientPayments },
              { label: 'Held in My Credit', value: summary.heldInAdminCredit },
              { label: 'Paid to coaches', value: summary.coachPayouts },
              { label: 'Paid to gyms', value: summary.gymPayouts },
              { label: 'Refunded to clients', value: summary.clientRefunds },
              { label: `Payouts pending (${summary.pendingPayoutCount})`, value: summary.pendingPayouts },
              { label: 'Token sales (card)', value: summary.tokenSales },
              { label: `Tokens held by clients (${summary.tokensOutstanding})`, value: summary.tokenLiability },
            ].map(s => (
              <Card key={s.label} className="!p-3">
                <p className="text-base font-bold text-ink-900">{formatEGP(s.value)}</p>
                <p className="text-[11px] text-ink-500">{s.label}</p>
              </Card>
            ))}
          </div>
        )}

        <div className="flex gap-2 mt-4">
          {TABS.map(t => (
            <button key={t.key} type="button" onClick={() => { setTab(t.key); setPage(0) }}
              className={`flex-1 h-9 rounded-pill text-xs font-semibold ${
                tab === t.key ? 'bg-brand-fill text-on-fill' : 'border border-border-brand-subtle text-ink-700'}`}>
              {t.label}
            </button>
          ))}
        </div>

        <form className="flex gap-2 mt-3" onSubmit={e => { e.preventDefault(); refilter(() => setSearch(q.trim())) }}>
          <div className="relative flex-1">
            <Search className="w-4 h-4 text-ink-500 absolute start-3 top-1/2 -translate-y-1/2" />
            <input value={q} onChange={e => setQ(e.target.value)} aria-label="Search"
              placeholder={tab === 'LEDGER' ? 'Client, coach, gym or reference' : 'Client, coach, gym or name'}
              className="w-full h-10 ps-9 pe-3 rounded-input border border-border-brand-subtle bg-surface text-sm" />
          </div>
          <Button type="submit" className="h-10 !px-4 !text-xs">Search</Button>
        </form>

        {tab === 'LEDGER' && (
          <>
            <div className="flex flex-wrap gap-2 mt-3">
              {TYPES.map(t => (
                <Chip key={t} active={type === t} onClick={() => refilter(() => setType(t))}>
                  {t === 'ALL' ? 'All types' : TYPE_LABEL[t]}
                </Chip>
              ))}
            </div>
            <div className="flex flex-wrap gap-2 mt-2">
              {SOURCES.map(s => (
                <Chip key={s} active={source === s} onClick={() => refilter(() => setSource(s))}>
                  {s === 'ALL' ? 'All sources' : s.charAt(0) + s.slice(1).toLowerCase()}
                </Chip>
              ))}
            </div>
            <div className="grid grid-cols-2 gap-2 mt-2">
              <label className="text-[11px] text-ink-500">From
                <input type="date" value={from} onChange={e => refilter(() => setFrom(e.target.value))}
                  className="w-full h-9 px-2 rounded-input border border-border-brand-subtle bg-surface text-xs" />
              </label>
              <label className="text-[11px] text-ink-500">To
                <input type="date" value={to} onChange={e => refilter(() => setTo(e.target.value))}
                  className="w-full h-9 px-2 rounded-input border border-border-brand-subtle bg-surface text-xs" />
              </label>
            </div>

            {loading && page === 0 ? <div className="mt-3"><SkeletonList rows={4} /></div>
              : rows.length === 0 ? (
                <EmptyState icon={<Landmark className="w-6 h-6 text-brand" />} title="No money has moved here" />
              ) : (
                <div className="space-y-3 mt-3">
                  <p className="text-[11px] text-ink-500">{total} movement{total === 1 ? '' : 's'}</p>
                  {rows.map(r => (
                    <Card key={r.id}>
                      <div className="flex items-start justify-between gap-3">
                        <div className="min-w-0">
                          <span className={`inline-block text-[10px] font-semibold px-2 py-0.5 rounded-pill ${TYPE_TONE[r.type]}`}>
                            {TYPE_LABEL[r.type]}
                          </span>
                          <p className="text-sm font-semibold text-ink-900 mt-1">{r.sourceLabel}</p>
                          <p className="text-xs text-ink-500 truncate">
                            {[r.clientName && `Client ${r.clientName}`, r.coachName && `Coach ${r.coachName}`,
                              r.gymName && `Gym ${r.gymName}`].filter(Boolean).join(' · ') || '—'}
                          </p>
                        </div>
                        <p className="shrink-0 text-sm font-bold text-ink-900">{formatEGP(r.amount)}</p>
                      </div>
                      <div className="mt-2 text-[11px] text-ink-500 space-y-0.5">
                        {(r.coachAmount != null || r.gymAmount != null) && (
                          <p>Split: coach {formatEGP(r.coachAmount)} · gym {formatEGP(r.gymAmount)}</p>
                        )}
                        <p>
                          {r.reference}{r.paymentReference ? ` · provider ${r.paymentReference}` : ''}
                          {r.paymentMethod ? ` · ${r.paymentMethod}` : ''}
                          {r.type === 'CLIENT_PAYMENT' && r.settlementStatus
                            ? ` · ${r.settlementStatus === 'HELD' ? 'held in My Credit' : 'paid directly'}` : ''}
                        </p>
                        <p>
                          {shortDate(r.createdAt)} · {r.reason.replace(/_/g, ' ').toLowerCase()}
                          {r.initiatedByName ? ` · by ${r.initiatedByName}` : ''}
                        </p>
                      </div>
                    </Card>
                  ))}
                  {hasMore && (
                    <Button variant="ghost" fullWidth className="h-10" disabled={loading}
                      onClick={() => setPage(p => p + 1)}>
                      Load more
                    </Button>
                  )}
                </div>
              )}
          </>
        )}

        {tab === 'PACKAGES' && (loading ? <div className="mt-3"><SkeletonList rows={4} /></div>
          : packages.length === 0 ? <EmptyState icon={<Landmark className="w-6 h-6 text-brand" />} title="No package purchases" />
          : (
            <div className="space-y-3 mt-3">
              {packages.map(p => (
                <Card key={p.id}>
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-ink-900 truncate">{p.packageName}</p>
                      <p className="text-xs text-ink-500">
                        {p.clientName} · {p.packageType === 'SESSION_COUNT' ? 'Session count' : 'Time based'} · {p.activationStatus.replace(/_/g, ' ').toLowerCase()}
                      </p>
                    </div>
                    <p className="shrink-0 text-sm font-bold text-ink-900">{formatEGP(p.pricePaid)}</p>
                  </div>
                  <div className="mt-2 text-[11px] text-ink-700 space-y-0.5">
                    <p>
                      Paid {shortDate(p.purchasedAt)} · {p.paymentMethod ?? '—'} · payment {p.paymentStatus.toLowerCase()}
                      {p.expiresAt ? ` · valid until ${shortDate(p.expiresAt)}` : ''}
                    </p>
                    {p.sessionsPurchased != null && (
                      <p>Sessions: {p.sessionsPurchased} bought · {p.sessionsUsed} used · {p.sessionsLeft} left · {p.sessionsReserved} booked or waiting</p>
                    )}
                    <p>Visits {p.visits} · {p.pointsFromVisits} loyalty points from visits</p>
                    {p.coachName && (
                      <p>Coach {p.coachName}: {formatEGP(p.coachPayout)} — {PAYOUT_LABEL[p.coachPayoutStatus]}</p>
                    )}
                    {p.gymName && (
                      <p>Gym {p.gymName} ({p.gymSharePercentage ?? 0}%): {formatEGP(p.gymPayout)} — {PAYOUT_LABEL[p.gymPayoutStatus]}</p>
                    )}
                  </div>
                </Card>
              ))}
            </div>
          ))}

        {tab === 'MEMBERSHIPS' && (loading ? <div className="mt-3"><SkeletonList rows={4} /></div>
          : memberships.length === 0 ? <EmptyState icon={<Landmark className="w-6 h-6 text-brand" />} title="No membership purchases" />
          : (
            <div className="space-y-3 mt-3">
              {memberships.map(m => (
                <Card key={m.id}>
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-ink-900 truncate">{m.tierName}</p>
                      <p className="text-xs text-ink-500">
                        {m.clientName} · {m.gymName}{m.coachName ? ` · coach ${m.coachName}` : ''} · {m.activationStatus.replace(/_/g, ' ').toLowerCase()}
                      </p>
                    </div>
                    <p className="shrink-0 text-sm font-bold text-ink-900">{formatEGP(m.pricePaid)}</p>
                  </div>
                  <div className="mt-2 text-[11px] text-ink-700 space-y-0.5">
                    <p>{shortDate(m.startsAt)} → {shortDate(m.expiresAt)} · {m.paymentMethod ?? '—'} · payment {m.paymentStatus.toLowerCase()}</p>
                    <p>Gym {m.gymName} (100%): {formatEGP(m.gymPayout)} — {PAYOUT_LABEL[m.gymPayoutStatus]}</p>
                    <p>{m.entries} scanned entr{m.entries === 1 ? 'y' : 'ies'}</p>
                  </div>
                </Card>
              ))}
            </div>
          ))}
      </div>
    </div>
  )
}
