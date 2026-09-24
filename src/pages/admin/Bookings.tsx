import { useEffect, useRef, useState } from 'react'
import { CalendarSearch, ChevronDown, ChevronUp, Search } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { ConfirmModal } from '../../components/ConfirmModal'
import { SkeletonList } from '../../components/Skeleton'
import { BookingStatusBadge } from '../../components/BookingStatusBadge'
import {
  adminBookingsApi, AdminBookingDetail, AdminBookingPage, AdminBookingRow, AdminBookingType,
} from '../../api/adminBookings'
import { ApiError } from '../../api/client'
import type { BookingLifecycleStatus } from '../../types'
import { ExternalBadge } from '../../components/ExternalBooking'

/* Admin is English-only (see project notes), like every other admin screen. */

const FILTERS: { value: BookingLifecycleStatus | 'ALL'; label: string }[] = [
  { value: 'ALL', label: 'All' },
  { value: 'UPCOMING', label: 'Upcoming' },
  { value: 'ACTIVE', label: 'Active' },
  { value: 'ATTENDED', label: 'Attended' },
  { value: 'COMPLETED', label: 'Completed' },
  { value: 'CANCELLED', label: 'Cancelled' },
  { value: 'NO_SHOW', label: 'No-show' },
]

const PAGE_SIZE = 25

function egp(n: number | null | undefined) {
  return `EGP ${Number(n ?? 0).toFixed(2)}`
}
function when(s: string | null | undefined) {
  return s ? new Date(s).toLocaleString(undefined, {
    month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit',
  }) : null
}
function hhmm(s: string) {
  return new Date(s).toLocaleTimeString(undefined, { hour: '2-digit', minute: '2-digit' })
}

const LABEL: Record<BookingLifecycleStatus, string> = {
  UPCOMING: 'Upcoming', ACTIVE: 'Active', ATTENDED: 'Attended',
  COMPLETED: 'Completed', CANCELLED: 'Cancelled', NO_SHOW: 'No-show',
}

/** Every button, always — the admin can press any of them at any time. */
const TOGGLES: BookingLifecycleStatus[] = ['UPCOMING', 'ACTIVE', 'ATTENDED', 'COMPLETED', 'CANCELLED', 'NO_SHOW']

const isLive = (s: BookingLifecycleStatus) => s === 'UPCOMING' || s === 'ACTIVE'

/**
 * Why the booking is in the status the server gave it — the scenarios the
 * lifecycle was built on, read off the booking's own facts:
 * Upcoming until the start, Active from it until a scan, Attended once the QR
 * is scanned (waiting on the coach), Completed when the coach (or an admin)
 * says so, Cancelled and No-show by who and when.
 */
/** Whose list an external booking lives on: the coach's (a session) or the gym's (a class). */
function externalOwner(r: AdminBookingRow) {
  return r.kind === 'CLASS' ? 'gym' : 'coach'
}

/** An external booking (phase_bq) has no FitLink client, QR, payment or strike,
 *  and is never Attended or Completed — so none of the FitLink wording fits. */
function externalStatusReason(r: AdminBookingRow, who: (by: string | null) => string): string {
  const owner = externalOwner(r)
  switch (r.lifecycleStatus) {
    case 'UPCOMING':
      return `Booked by the ${owner} outside FitLink. Starts ${when(r.scheduledStart)}; becomes Active at the start time.`
    case 'ACTIVE':
      return `Started ${when(r.scheduledStart)}. An external booking has no QR code and is never completed, so it stays Active until it is cancelled.`
    case 'CANCELLED':
      return `Cancelled${r.cancelledAt ? ` ${when(r.cancelledAt)}` : ''}${who(r.cancelledBy)}. Hidden from the ${owner}’s list. Nothing to refund — FitLink took no payment.`
    case 'NO_SHOW':
      return `Marked no-show${r.noShowAt ? ` ${when(r.noShowAt)}` : ''}. A record only: no FitLink client to strike, nothing to refund. Hidden from the ${owner}’s list.`
    default:
      return `Booked by the ${owner} outside FitLink.`
  }
}

function statusReason(r: AdminBookingRow): string {
  const who = (by: string | null) => (by ? ` by ${by === 'ADMIN' ? 'an admin' : `the ${by.toLowerCase()}`}` : '')
  if (r.bookingSource === 'EXTERNAL') return externalStatusReason(r, who)
  const refund = r.adminRefundedAt
    ? ` Refunded ${when(r.adminRefundedAt)}${r.adminRefundAmount ? ` (${egp(r.adminRefundAmount)})` : ''}.`
    : r.refundable ? ' Not refunded yet.' : ''
  switch (r.lifecycleStatus) {
    case 'UPCOMING':
      return `Starts ${when(r.scheduledStart)}. Becomes Active at the start time; a QR scan before then makes it Attended.`
    case 'ACTIVE':
      return `Started ${when(r.scheduledStart)} and the client’s QR hasn’t been scanned yet. Stays Active until a scan (Attended) or an admin change — the end time changes nothing.`
    case 'ATTENDED':
      return `Checked in ${when(r.attendedAt)}. Waiting for the coach to mark it completed — the end time doesn’t complete it.`
    case 'COMPLETED':
      return `Completed${r.completedAt ? ` ${when(r.completedAt)}` : ''}${who(r.completedBy === 'SYSTEM' ? 'SYSTEM' : r.completedBy)}`
        + `${r.completedBy === 'SYSTEM' ? ' (the old end-time auto-completion)' : ''}.`
    case 'CANCELLED':
      return `Cancelled${r.cancelledAt ? ` ${when(r.cancelledAt)}` : ''}${who(r.cancelledBy)}. Hidden from the client, coach and gym.${refund}`
    case 'NO_SHOW':
      return `Marked no-show${r.noShowAt ? ` ${when(r.noShowAt)}` : ''}; the client has a no-show strike for it. Hidden from the client, coach and gym.${refund}`
  }
}

/** What confirming a change does — and what it does not undo. */
function confirmText(target: BookingLifecycleStatus, row: AdminBookingRow): {
  title: string; message: string; destructive: boolean
} {
  const from = row.lifecycleStatus
  const parts: string[] = []
  if (row.bookingSource === 'EXTERNAL') {
    const owner = externalOwner(row)
    const seat = row.kind === 'CLASS' ? 'place' : 'seat'
    parts.push(target === 'CANCELLED'
      ? `It disappears from the ${owner}’s list and its ${seat} is freed. Nothing is refunded — FitLink took no payment for it.`
      : target === 'NO_SHOW'
        ? `A record only: there is no FitLink client to strike, and nothing to refund. It disappears from the ${owner}’s list.`
        : `It goes back on the ${owner}’s list as a live booking${from === 'CANCELLED' ? `, taking its ${seat} again if one is still free` : ''}. `
          + `Upcoming and Active are decided by the start time.`)
    return {
      title: `Mark booking #${row.id} as ${LABEL[target].toLowerCase()}?`,
      message: `Are you sure you want to change it from ${LABEL[from].toLowerCase()} to ${LABEL[target].toLowerCase()}? `
        + parts.join(' '),
      destructive: target === 'CANCELLED' || target === 'NO_SHOW',
    }
  }
  switch (target) {
    case 'CANCELLED':
      parts.push(`It disappears from the client’s, coach’s and gym’s lists and its ${row.kind === 'CLASS' ? 'place goes back to the class' : 'seat is freed'}. `
        + 'No money is refunded automatically — use Refund afterwards if the client is owed.')
      break
    case 'NO_SHOW':
      parts.push('The client gets one no-show strike and the booking disappears from everyone’s lists. '
        + (row.kind === 'PACKAGE' ? 'An unscanned package session is used up. ' : '')
        + 'No money is refunded automatically.')
      break
    case 'ATTENDED':
      parts.push('Use this when the QR scan failed to record a check-in. It changes the status only — it takes '
        + 'no package session, awards no points, and is not scan evidence for Send money.')
      break
    case 'COMPLETED':
      parts.push('Normally the coach does this after the client checks in. It changes the status only.')
      break
    default:
      parts.push(from === 'ATTENDED' || from === 'COMPLETED'
        ? 'The check-in is cleared. The QR code stays used, so the coach can’t scan it again — '
          + 'mark it Attended from here if needed.'
        : 'The booking goes back to the client’s, coach’s and gym’s lists as a live booking.')
  }
  if (from === 'CANCELLED') {
    parts.push('It takes its seat again, if the seat is still free.')
    if (row.cancelledBy && row.cancelledBy !== 'ADMIN') {
      parts.push(`It was cancelled by the ${row.cancelledBy.toLowerCase()}: the refund or fee from that `
        + 'cancellation stays as it was and is not reversed.')
    }
  }
  if (from === 'NO_SHOW') parts.push('The no-show strike is removed, and a package session it used is returned.')
  if (row.adminRefundedAt && target !== 'CANCELLED' && target !== 'NO_SHOW') {
    parts.push(`The client was already refunded${row.adminRefundAmount ? ` ${egp(row.adminRefundAmount)}` : ''}; `
      + 'they are not charged again.')
  }
  if (isLive(target)) {
    const started = new Date(row.scheduledStart) <= new Date()
    parts.push(`Upcoming and Active are decided by the start time: this booking will show as `
      + `${started ? 'Active (the session has started)' : `Upcoming until ${when(row.scheduledStart)}, then Active`}.`)
  }
  return {
    title: `Mark booking #${row.id} as ${LABEL[target].toLowerCase()}?`,
    message: `Are you sure you want to change it from ${LABEL[from].toLowerCase()} to ${LABEL[target].toLowerCase()}? `
      + parts.join(' '),
    destructive: target === 'CANCELLED' || target === 'NO_SHOW',
  }
}

/**
 * Admin → Bookings: every booking with its whole lifecycle — Upcoming,
 * Active, Attended, Completed, Cancelled, No-show — filterable, searchable,
 * and the admin's actions on each. Every status and every allowed action
 * comes from the server; nothing here decides what a booking is.
 */
export function AdminBookings() {
  /* Sessions and class places: the same lifecycle and actions (owner, 2026-09-24). */
  const [type, setType] = useState<AdminBookingType>('sessions')
  const [status, setStatus] = useState<BookingLifecycleStatus | 'ALL'>('ALL')
  const [query, setQuery] = useState('')
  const [appliedQuery, setAppliedQuery] = useState('')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')
  const [rows, setRows] = useState<AdminBookingRow[]>([])
  const [page, setPage] = useState(0)
  const [hasMore, setHasMore] = useState(false)
  const [total, setTotal] = useState(0)
  const [counts, setCounts] = useState<AdminBookingPage['counts']>({})
  const [loading, setLoading] = useState(true)
  const [loadingMore, setLoadingMore] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [notice, setNotice] = useState<string | null>(null)
  const [openId, setOpenId] = useState<number | null>(null)
  const [detail, setDetail] = useState<AdminBookingDetail | null>(null)
  const [detailLoading, setDetailLoading] = useState(false)
  const [pending, setPending] = useState<
    { row: AdminBookingRow; target: BookingLifecycleStatus } | { row: AdminBookingRow; refund: true } | null
  >(null)
  const [busy, setBusy] = useState(false)
  /* Only the newest request may write the list — typing fast fires several. */
  const requestSeq = useRef(0)

  function load(nextPage = 0) {
    const seq = ++requestSeq.current
    if (nextPage === 0) setLoading(true); else setLoadingMore(true)
    setError(null)
    return (type === 'classes' ? adminBookingsApi.listClasses : adminBookingsApi.listSessions)({
      status: status === 'ALL' ? undefined : status,
      from: from || undefined, to: to || undefined,
      q: appliedQuery || undefined, page: nextPage, size: PAGE_SIZE,
    })
      .then(p => {
        if (seq !== requestSeq.current) return
        setRows(prev => nextPage === 0 ? p.items : [...prev, ...p.items])
        setPage(p.page); setHasMore(p.hasMore); setTotal(p.total); setCounts(p.counts ?? {})
      })
      .catch(err => {
        if (seq === requestSeq.current) setError(err instanceof ApiError ? err.message : 'Could not load bookings.')
      })
      .finally(() => {
        if (seq === requestSeq.current) { setLoading(false); setLoadingMore(false) }
      })
  }

  useEffect(() => { load(0) }, [type, status, from, to, appliedQuery])

  /* Search as the admin types, a moment after they stop. */
  useEffect(() => {
    const id = setTimeout(() => setAppliedQuery(query.trim()), 300)
    return () => clearTimeout(id)
  }, [query])

  function toggle(row: AdminBookingRow) {
    if (openId === row.id) { setOpenId(null); setDetail(null); return }
    setOpenId(row.id); setDetail(null); setDetailLoading(true)
    const request = type === 'classes'
      ? adminBookingsApi.classDetail(row.id) : adminBookingsApi.sessionDetail(row.id)
    request
      .then(setDetail)
      .catch(err => setError(err instanceof ApiError ? err.message : 'Could not load the booking.'))
      .finally(() => setDetailLoading(false))
  }

  /** The server's answer replaces the row — and leaves it out if it no longer matches the filter. */
  function applyServerRow(d: AdminBookingDetail) {
    // Only into the open panel if it is this booking's.
    setDetail(prev => (openId === d.booking.id ? d : prev))
    setRows(prev => prev.flatMap(r => r.id !== d.booking.id ? [r]
      : status !== 'ALL' && d.booking.lifecycleStatus !== status ? [] : [d.booking]))
  }

  /** Any button, any time. The one it already is needs no change; the other
   *  of Upcoming/Active is the same state, which the clock decides. */
  function press(r: AdminBookingRow, target: BookingLifecycleStatus) {
    setError(null)
    if (r.lifecycleStatus === target || (isLive(r.lifecycleStatus) && isLive(target))) {
      setNotice(r.lifecycleStatus === target
        ? `Booking #${r.id} is already ${LABEL[target].toLowerCase()}.`
        : `Booking #${r.id} is ${LABEL[r.lifecycleStatus].toLowerCase()}: Upcoming and Active are the same state, `
          + `decided by the start time (${when(r.scheduledStart)}), not set by hand.`)
      return
    }
    setNotice(null)
    setPending({ row: r, target })
  }

  async function confirm() {
    if (!pending) return
    setBusy(true); setError(null); setNotice(null)
    try {
      if ('refund' in pending) {
        const d = type === 'classes'
          ? await adminBookingsApi.refundClass(pending.row.id)
          : await adminBookingsApi.refundSession(pending.row.id)
        setNotice(`Booking #${d.booking.id} refunded${d.booking.adminRefundAmount
          ? ` — ${egp(d.booking.adminRefundAmount)} to the client’s My Credit` : ''}.`)
        applyServerRow(d)
      } else {
        const d = type === 'classes'
          ? await adminBookingsApi.setClassStatus(pending.row.id, pending.target)
          : await adminBookingsApi.setSessionStatus(pending.row.id, pending.target)
        setNotice(`Booking #${d.booking.id} is now ${LABEL[d.booking.lifecycleStatus].toLowerCase()}.`)
        applyServerRow(d)
        // The counts on the filter chips moved too.
        const recount = type === 'classes' ? adminBookingsApi.listClasses : adminBookingsApi.listSessions
        recount({
          status: status === 'ALL' ? undefined : status, from: from || undefined,
          to: to || undefined, q: appliedQuery || undefined, page: 0, size: 1 })
          .then(p => { setCounts(p.counts ?? {}); setTotal(t => status === 'ALL' ? p.total : t) }).catch(() => {})
      }
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update the booking.')
      // Whatever happened, show the server's state rather than a guess.
      if (openId) (type === 'classes' ? adminBookingsApi.classDetail(openId) : adminBookingsApi.sessionDetail(openId))
        .then(applyServerRow).catch(() => {})
    } finally {
      setBusy(false)
      setPending(null)
    }
  }

  const modal = pending && ('refund' in pending
    ? {
      title: 'Refund this booking?',
      message: 'The payment is returned to the client’s My Credit (from admin credit while held, otherwise off the '
        + 'coach and gym), a package session it used is returned, and any promo use comes back. This can be done once.',
      confirmLabel: 'Refund', destructive: false,
    }
    : (() => { const a = confirmText(pending.target, pending.row); return {
      title: a.title, message: a.message, confirmLabel: `Mark as ${LABEL[pending.target].toLowerCase()}`,
      destructive: a.destructive,
    } })())

  return (
    <div>
      <TopHeader title="Bookings" subtitle="Every booking and its whole lifecycle" />
      <div className="px-5 pb-8">
        {error && <ErrorBanner message={error} />}
        {notice && (
          <p role="status" className="text-sm text-ink-700 bg-surface rounded-xl px-3 py-2 mb-3 shadow-card">{notice}</p>
        )}

        <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-3" role="tablist" aria-label="Booking type">
          {(['sessions', 'classes'] as AdminBookingType[]).map(tab => (
            <button key={tab} role="tab" aria-selected={type === tab}
              onClick={() => { setType(tab); setOpenId(null); setDetail(null); setRows([]); setNotice(null) }}
              className={`flex-1 py-1.5 text-sm font-semibold rounded-full transition-colors ${
                type === tab ? 'bg-surface text-ink-900 shadow-sm' : 'text-ink-700'
              }`}>
              {tab === 'sessions' ? 'Sessions' : 'Classes'}
            </button>
          ))}
        </div>

        <label className="relative block mb-2">
          <span className="sr-only">Search bookings</span>
          <Search className="w-4 h-4 text-ink-400 absolute start-3 top-1/2 -translate-y-1/2" aria-hidden />
          <input
            type="search" value={query} onChange={e => setQuery(e.target.value)}
            placeholder={type === 'classes' ? 'Client, coach, gym, class or #place id' : 'Client, coach, gym or #booking id'}
            className="w-full h-11 rounded-pill border border-ink-200 bg-surface ps-9 pe-3 text-sm text-ink-900
                       placeholder:text-ink-400 focus:outline-none focus:border-border-brand"
          />
        </label>
        <div className="grid grid-cols-2 gap-2 mb-3">
          <label className="text-xs text-ink-500">From
            <input type="date" value={from} max={to || undefined} onChange={e => setFrom(e.target.value)}
              className="mt-1 w-full h-10 rounded-xl border border-ink-200 bg-surface px-2 text-sm text-ink-900" />
          </label>
          <label className="text-xs text-ink-500">To
            <input type="date" value={to} min={from || undefined} onChange={e => setTo(e.target.value)}
              className="mt-1 w-full h-10 rounded-xl border border-ink-200 bg-surface px-2 text-sm text-ink-900" />
          </label>
        </div>

        {/* Wrapped, not scrolled: every status — Cancelled and No-show included —
            is on screen at phone width, with how many bookings it holds. */}
        <div className="flex flex-wrap gap-2 mb-3" role="tablist" aria-label="Filter by status">
          {FILTERS.map(f => (
            <button key={f.value} role="tab" aria-selected={status === f.value}
              onClick={() => { setStatus(f.value); setOpenId(null); setDetail(null) }}
              className={`flex-shrink-0 h-9 px-3.5 rounded-pill text-xs font-medium border transition-colors ${
                status === f.value
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {f.label}
              <span className="ms-1 opacity-70">
                {f.value === 'ALL'
                  ? Object.values(counts).reduce((a, b) => a + (b ?? 0), 0)
                  : counts[f.value] ?? 0}
              </span>
            </button>
          ))}
        </div>

        {loading ? <SkeletonList rows={4} /> : rows.length === 0 ? (
          <EmptyState icon={<CalendarSearch className="w-6 h-6 text-brand" />}
            title="No bookings match"
            description={status === 'ALL' && !appliedQuery && !from && !to ? undefined : 'Try another status, date or search.'} />
        ) : (
          <>
            <p className="text-xs text-ink-500 mb-2">{total} booking{total === 1 ? '' : 's'}</p>
            <div className="space-y-3">
              {rows.map(r => {
                const open = openId === r.id
                return (
                  <Card key={r.id}>
                    <button type="button" onClick={() => toggle(r)} aria-expanded={open}
                      className="w-full text-start">
                      <div className="flex justify-between items-start gap-2">
                        <div className="min-w-0">
                          <p className="font-semibold text-ink-900">
                            #{r.id} · {new Date(r.scheduledStart).toLocaleDateString(undefined, {
                              weekday: 'short', month: 'short', day: 'numeric', year: 'numeric',
                            })}
                          </p>
                          <p className="text-xs text-ink-500">
                            {hhmm(r.scheduledStart)} – {hhmm(r.scheduledEnd)}
                            {r.kind === 'CLASS' ? <>{' · '}{r.sessionType}</> : <>
                              {' · '}{r.deliveryMode === 'ONLINE' ? 'Online' : 'In person'}
                              {' · '}{r.kind === 'PACKAGE' ? 'Package' : r.kind === 'MEMBERSHIP' ? 'Membership'
                                : r.kind === 'EXTERNAL' ? 'External session' : 'Session'}
                            </>}
                          </p>
                        </div>
                        <div className="flex items-center gap-1 flex-shrink-0">
                          {r.bookingSource === 'EXTERNAL' && <ExternalBadge />}
                          <BookingStatusBadge status={r.lifecycleStatus} />
                          {open ? <ChevronUp className="w-4 h-4 text-ink-400" /> : <ChevronDown className="w-4 h-4 text-ink-400" />}
                        </div>
                      </div>
                      <p className="text-sm text-ink-700 mt-1 truncate">
                        {r.clientName} <span className="text-ink-400">with</span> {r.coachName ?? 'no coach'}
                        {r.gymName && <span className="text-ink-500"> · {r.gymName}</span>}
                      </p>
                      {r.bookingSource === 'EXTERNAL' ? (
                        /* Booked by the coach or gym outside FitLink: a name, a
                           phone and one place. FitLink took no payment. */
                        <p className="text-xs text-ink-500 mt-0.5">
                          Source: External · Client type: External · Payment: Not applicable
                          {r.externalClientPhone && <> · <span dir="ltr">{r.externalClientPhone}</span></>}
                        </p>
                      ) : (
                        <p className="text-xs text-ink-500 mt-0.5">
                          {egp(r.price)}{r.paymentMethod && ` · ${r.paymentMethod}`}
                          {r.paymentConfirmationStatus === 'PENDING' && ' · cash not yet confirmed'}
                        </p>
                      )}
                      <p className="text-xs text-ink-600 mt-1.5">{statusReason(r)}</p>
                    </button>

                    {/* The status toggle — any of the five, straight from the card,
                        for when someone reports a booking a bug left wrong. The
                        server re-checks every change. */}
                    <div className="mt-3" role="group" aria-label={`Set status of booking #${r.id}`}>
                      <p className="text-[11px] font-semibold text-ink-500 mb-1.5">Status</p>
                      <div className="flex flex-wrap gap-1.5">
                        {/* An external booking offers no Attended or Completed:
                            it has no QR, and completion would clear money
                            FitLink never took (the server refuses both). */}
                        {TOGGLES.filter(target => r.allowedTransitions.includes(target)).map(target => {
                          const current = r.lifecycleStatus === target
                          return (
                            <button key={target} type="button" aria-pressed={current}
                              disabled={busy}
                              onClick={() => press(r, target)}
                              className={`h-8 px-3 rounded-pill text-xs font-semibold border transition-colors ${
                                current
                                  ? target === 'CANCELLED' || target === 'NO_SHOW'
                                    ? 'bg-danger-fill text-white border-transparent'
                                    : 'bg-brand-fill text-on-fill border-border-brand'
                                  : target === 'CANCELLED' || target === 'NO_SHOW'
                                    ? 'border-red-200 text-red-700 disabled:opacity-40'
                                    : 'border-ink-200 text-ink-700 disabled:opacity-40'
                              }`}>
                              {LABEL[target]}
                            </button>
                          )
                        })}
                        {r.refundable && (
                          <button type="button" disabled={busy}
                            onClick={() => setPending({ row: r, refund: true })}
                            className="h-8 px-3 rounded-pill text-xs font-semibold border border-border-brand text-brand">
                            Refund…
                          </button>
                        )}
                      </div>
                    </div>

                    {open && (
                      <div className="mt-3 pt-3 border-t border-ink-100">
                        {detailLoading || !detail ? <SkeletonList rows={1} /> : (
                          <DetailPanel detail={detail} />
                        )}
                      </div>
                    )}
                  </Card>
                )
              })}
            </div>
            {hasMore && (
              <button onClick={() => load(page + 1)} disabled={loadingMore}
                className="w-full h-11 mt-3 rounded-pill border border-ink-200 text-sm font-semibold text-ink-700 disabled:opacity-60">
                {loadingMore ? 'Loading…' : 'Load more'}
              </button>
            )}
          </>
        )}
      </div>

      <ConfirmModal
        open={!!modal}
        title={modal?.title ?? ''}
        message={modal?.message ?? ''}
        confirmLabel={modal?.confirmLabel}
        cancelLabel="Keep as is"
        destructive={modal?.destructive}
        busy={busy}
        onCancel={() => setPending(null)}
        onConfirm={confirm}
      />
    </div>
  )
}

function DetailPanel({ detail }: { detail: AdminBookingDetail }) {
  const b = detail.booking
  return (
    <div className="space-y-3 text-sm">
      <dl className="grid grid-cols-[auto,1fr] gap-x-3 gap-y-1 text-xs">
        <dt className="text-ink-500">QR check-in</dt>
        <dd className="text-ink-900">
          {detail.scannedAt ? `Scanned ${when(detail.scannedAt)}${detail.scannedByName ? ` by ${detail.scannedByName}` : ''}`
            : b.attendedAt ? 'Marked attended by an admin (no scan)' : 'Not scanned'}
        </dd>
        <dt className="text-ink-500">Payment</dt>
        <dd className="text-ink-900">
          {b.bookingSource === 'EXTERNAL' ? 'Not applicable — booked outside FitLink'
            : detail.paymentId
            ? `${egp(detail.paymentAmount)} · ${detail.paymentStatus?.toLowerCase()}${detail.settlementStatus ? ` · ${detail.settlementStatus.toLowerCase()}` : ''}`
            : b.kind === 'PACKAGE' ? `From package #${detail.clientPackageId}`
            : b.kind === 'MEMBERSHIP' || b.paymentMethod === 'MEMBERSHIP'
              ? `Covered by membership #${detail.clientMembershipId}`
            : b.paymentConfirmationStatus === 'PENDING' ? 'Cash, not yet confirmed' : 'No payment recorded'}
        </dd>
        {detail.refundableAmount > 0 && (<>
          <dt className="text-ink-500">Still refundable</dt>
          <dd className="text-ink-900">{egp(detail.refundableAmount)}</dd>
        </>)}
        <dt className="text-ink-500">Strikes</dt>
        <dd className="text-ink-900">
          Client no-shows: {detail.clientNoShowStrikes} · Coach cancellations: {detail.coachCancellationStrikes}
        </dd>
      </dl>

      {detail.history.length > 0 && (
        <div>
          <p className="text-xs font-semibold text-ink-700 mb-1">Admin history</p>
          <ul className="space-y-1">
            {detail.history.map((h, i) => (
              <li key={i} className="text-xs text-ink-600">
                {when(h.changedAt)} · {h.fromStatus.replace('_', '-').toLowerCase()} → {h.toStatus.replace('_', '-').toLowerCase()}
                {h.actorName && ` · ${h.actorName}`}{h.reason && ` · ${h.reason}`}
              </li>
            ))}
          </ul>
        </div>
      )}

      {b.bookingSource === 'EXTERNAL' && (
        <p className="text-xs text-ink-500">
          Booked by the {externalOwner(b)} outside FitLink: nothing was paid, refunded or charged through FitLink,
          and it is never marked attended or completed.
        </p>
      )}
      {b.bookingSource !== 'EXTERNAL' && b.lifecycleStatus === 'CANCELLED' && b.cancelledBy && b.cancelledBy !== 'ADMIN' && (
        <p className="text-xs text-ink-500">
          Cancelled by the {b.cancelledBy.toLowerCase()}; its refund and fees were settled by that cancellation
          and are not reversed if you change the status.
        </p>
      )}
    </div>
  )
}
