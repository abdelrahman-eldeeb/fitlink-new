import { useEffect, useMemo, useState } from 'react'
import { Wallet, Send, PauseCircle, PlayCircle, Undo2, History } from 'lucide-react'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { EmptyState } from '../../components/EmptyState'
import { TextArea, TextField } from '../../components/Fields'
import { qrAdminApi } from '../../api/qr'
import { ApiError } from '../../api/client'
import type { PayoutResponse, PayoutShare, PayoutEventRow } from '../../types'

/**
 * Admin → QR codes → Send money (phase_bt). The queue of money FitLink holds
 * for coaches and gyms, with the admin's controls over it:
 *   - Send to coach / gym / both — "Pay now" when the booking or class is not
 *     COMPLETED yet: allowed, recorded as an override.
 *   - Hold / Release a share: eligible is not sent.
 *   - Send to client: up to what FitLink still holds, with a reason.
 *   - History: every admin payout action (payout_events).
 * Every rule is the server's; the buttons only reflect the row it sent.
 * Admin screens are English-only.
 */

function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
}

function shortTime(iso: string | null) {
  if (!iso) return '—'
  return new Date(iso).toLocaleString(undefined,
    { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

type ShareStatus = PayoutResponse['coachStatus']

/** A share a Send can pay right now. */
function shareOpen(status: ShareStatus): boolean {
  return status === 'READY' || status === 'LATE_CANCELLATION' || status === 'FAILED'
}

const SHARE_TONE: Record<string, string> = {
  READY: 'bg-emerald-50 text-emerald-700',
  LATE_CANCELLATION: 'bg-emerald-50 text-emerald-700',
  ON_HOLD: 'bg-amber-50 text-amber-800',
  PAYEE_SUSPENDED: 'bg-red-50 text-red-700',
  PROCESSING: 'bg-surface-tint-1 text-brand',
  FAILED: 'bg-red-50 text-red-700',
  SENT: 'bg-ink-100 text-ink-700',
}

const SHARE_LABEL: Record<string, string> = {
  READY: 'Eligible',
  LATE_CANCELLATION: 'Eligible (late-cancel fee)',
  ON_HOLD: 'On hold',
  PAYEE_SUSPENDED: 'Payee suspended',
  PROCESSING: 'Processing',
  FAILED: 'Failed',
  SENT: 'Sent',
}

const STATUS_FILTERS = [
  { key: 'ALL', label: 'All' },
  { key: 'READY', label: 'Eligible' },
  { key: 'OVERRIDE', label: 'Early (override)' },
  { key: 'ON_HOLD', label: 'On hold' },
  { key: 'PROCESSING', label: 'Processing' },
  { key: 'FAILED', label: 'Failed' },
  { key: 'SUSPENDED', label: 'Suspended' },
  { key: 'PARTLY_SENT', label: 'Partly sent' },
] as const

const SOURCE_FILTERS = ['ALL', 'BOOKING', 'CLASS', 'PACKAGE', 'MEMBERSHIP'] as const
const PAID_WITH_FILTERS = [
  { key: 'ALL', label: 'Card or Tokens' },
  { key: 'TOKENS', label: 'Paid with Tokens' },
  { key: 'CARD', label: 'Paid by card' },
] as const

/** A share nobody has sent yet — every status but SENT (ready, held, failed…). */
function shareUnsent(status: ShareStatus) {
  return !!status && status !== 'SENT'
}

interface PayeeTotal { key: string; kind: 'Coach' | 'Gym'; name: string; amount: number; items: number; tokenItems: number }

/** What is still owed to each coach and each gym across the listed rows. */
function pendingByPayee(rows: PayoutResponse[]): PayeeTotal[] {
  const totals = new Map<string, PayeeTotal>()
  const add = (kind: 'Coach' | 'Gym', id: number | null | undefined, name: string | null, amount: number, p: PayoutResponse) => {
    if (!name || !(amount > 0)) return
    const key = `${kind}-${id ?? name}`
    const t = totals.get(key) ?? { key, kind, name, amount: 0, items: 0, tokenItems: 0 }
    t.amount += amount; t.items += 1; if (p.tokensPaid) t.tokenItems += 1
    totals.set(key, t)
  }
  for (const p of rows) {
    if (shareUnsent(p.coachStatus)) add('Coach', p.coachProfileId, p.coachName, p.coachAmount, p)
    if (shareUnsent(p.gymStatus)) add('Gym', p.gymId, p.gymName, p.gymAmount, p)
  }
  return [...totals.values()].sort((a, b) => b.amount - a.amount)
}

function matchesStatus(p: PayoutResponse, key: typeof STATUS_FILTERS[number]['key']): boolean {
  const shares = [p.coachStatus, p.gymStatus]
  switch (key) {
    case 'READY': return p.readyToSend
    case 'OVERRIDE': return p.overrideNeeded
    case 'ON_HOLD': return shares.includes('ON_HOLD')
    case 'PROCESSING': return shares.includes('PROCESSING')
    case 'FAILED': return shares.includes('FAILED')
    case 'SUSPENDED': return shares.includes('PAYEE_SUSPENDED')
    case 'PARTLY_SENT': return shares.includes('SENT')
    default: return true
  }
}

/** Where the thing paid for stands, so admin can follow it before sending. */
function sourceLine(p: PayoutResponse): string {
  const s = (p.sourceStatus ?? '').replace(/_/g, ' ').toLowerCase()
  const noun = p.sourceType === 'CLASS' ? 'Class place' : p.sourceType.charAt(0) + p.sourceType.slice(1).toLowerCase()
  if (p.payoutModel === 'ON_PAYMENT') return `${noun} #${p.sourceId} ${s || 'paid'} — payable as soon as it is paid`
  return `${noun} #${p.sourceId} is ${s || 'live'} — ${p.overrideNeeded
    ? 'normally sent once completed; paying now is an override'
    : 'at its normal payout stage'}`
}

type Pending =
  | { kind: 'SEND'; row: PayoutResponse; share: PayoutShare }
  | { kind: 'HOLD'; row: PayoutResponse; share: PayoutShare }
  | { kind: 'RELEASE'; row: PayoutResponse; share: PayoutShare }
  | { kind: 'CLIENT'; row: PayoutResponse }

const ACTION_LABEL: Record<PayoutEventRow['action'], string> = {
  HOLD: 'Held',
  RELEASE_HOLD: 'Hold released',
  SEND_TO_COACH: 'Sent to coach',
  SEND_TO_GYM: 'Sent to gym',
  SEND_TO_CLIENT: 'Sent to client',
}

export function AdminPayoutsPanel({ payouts, onChanged, onError, onNotice }: {
  payouts: PayoutResponse[]
  onChanged: () => void
  onError: (message: string | null) => void
  onNotice: (message: string | null) => void
}) {
  const [view, setView] = useState<'QUEUE' | 'HISTORY'>('QUEUE')
  const [statusFilter, setStatusFilter] = useState<typeof STATUS_FILTERS[number]['key']>('ALL')
  const [sourceFilter, setSourceFilter] = useState<typeof SOURCE_FILTERS[number]>('ALL')
  const [search, setSearch] = useState('')
  const [paidWith, setPaidWith] = useState<typeof PAID_WITH_FILTERS[number]['key']>('ALL')
  const [pending, setPending] = useState<Pending | null>(null)
  const [reason, setReason] = useState('')
  const [amount, setAmount] = useState('')
  const [busy, setBusy] = useState(false)
  const [historyFor, setHistoryFor] = useState<PayoutResponse | null>(null)

  const rows = useMemo(() => {
    const q = search.trim().toLowerCase()
    return payouts.filter(p => matchesStatus(p, statusFilter)
      && (sourceFilter === 'ALL' || p.sourceType === sourceFilter)
      && (paidWith === 'ALL' || (paidWith === 'TOKENS') === !!p.tokensPaid)
      && (!q || [p.clientName, p.coachName, p.gymName, p.itemLabel, p.paymentReference, String(p.sourceId)]
        .some(v => v?.toLowerCase().includes(q))))
  }, [payouts, statusFilter, sourceFilter, paidWith, search])
  const payees = useMemo(() => pendingByPayee(rows), [rows])

  function open(next: Pending) {
    setPending(next); setReason('')
    setAmount(next.kind === 'CLIENT' ? next.row.clientRefundable.toFixed(2) : '')
  }

  const reasonRequired = pending?.kind === 'CLIENT'
  const amountValue = Number(amount)
  const amountInvalid = pending?.kind === 'CLIENT'
    && (!(amountValue > 0) || amountValue > pending.row.clientRefundable)

  async function confirm() {
    if (!pending || (reasonRequired && !reason.trim()) || amountInvalid) return
    setBusy(true); onError(null); onNotice(null)
    const r = pending.row
    const why = reason.trim() || undefined
    try {
      if (pending.kind === 'SEND') {
        const sent = await qrAdminApi.sendPayout(r, pending.share, why)
        onNotice(`Sent ${formatEGP(sent.total)} for ${sent.clientName}’s ${sent.itemLabel}.`)
      } else if (pending.kind === 'HOLD') {
        await qrAdminApi.holdPayout(r, pending.share, why)
        onNotice(`Held — it stays listed and can’t be sent until you release it.`)
      } else if (pending.kind === 'RELEASE') {
        await qrAdminApi.releasePayoutHold(r, pending.share, why)
        onNotice('Hold released. Nothing was sent — send it when ready.')
      } else {
        await qrAdminApi.sendToClient(r, amountValue, reason.trim())
        onNotice(`Sent ${formatEGP(amountValue)} back to ${r.clientName}’s My Credit.`)
      }
    } catch (err) {
      // The server's refusal says why (already sent, on hold, suspended, over the cap).
      onError(err instanceof ApiError ? err.message : 'That did not work.')
    } finally {
      setBusy(false); setPending(null); onChanged()
    }
  }

  return (
    <div className="mt-3">
      <div className="flex gap-2">
        {(['QUEUE', 'HISTORY'] as const).map(v => (
          <button key={v} type="button" onClick={() => setView(v)}
            className={`flex-1 h-8 rounded-pill text-[11px] font-semibold ${view === v
              ? 'bg-surface-tint-1 text-brand border border-border-brand' : 'text-ink-500 border border-ink-100'}`}>
            {v === 'QUEUE' ? `Held money (${payouts.length})` : 'History'}
          </button>
        ))}
      </div>

      {view === 'HISTORY' ? <PayoutHistory /> : (
        <>
          <div className="flex gap-1.5 mt-3 overflow-x-auto pb-1" role="group" aria-label="Payout status">
            {STATUS_FILTERS.map(f => (
              <button key={f.key} type="button" onClick={() => setStatusFilter(f.key)} aria-pressed={statusFilter === f.key}
                className={`shrink-0 h-8 px-3 rounded-pill text-[11px] font-semibold ${statusFilter === f.key
                  ? 'bg-brand-fill text-on-fill' : 'text-ink-500 border border-ink-100'}`}>
                {f.label}
              </button>
            ))}
          </div>
          <div className="flex gap-1.5 mt-2 overflow-x-auto pb-1" role="group" aria-label="Source">
            {SOURCE_FILTERS.map(s => (
              <button key={s} type="button" onClick={() => setSourceFilter(s)} aria-pressed={sourceFilter === s}
                className={`shrink-0 h-8 px-3 rounded-pill text-[11px] font-semibold ${sourceFilter === s
                  ? 'bg-surface-tint-1 text-brand border border-border-brand' : 'text-ink-500 border border-ink-100'}`}>
                {s === 'ALL' ? 'All sources' : s.charAt(0) + s.slice(1).toLowerCase()}
              </button>
            ))}
          </div>
          <div className="flex gap-1.5 mt-2 overflow-x-auto pb-1" role="group" aria-label="Paid with">
            {PAID_WITH_FILTERS.map(f => (
              <button key={f.key} type="button" onClick={() => setPaidWith(f.key)} aria-pressed={paidWith === f.key}
                className={`shrink-0 h-8 px-3 rounded-pill text-[11px] font-semibold ${paidWith === f.key
                  ? 'bg-surface-tint-1 text-brand border border-border-brand' : 'text-ink-500 border border-ink-100'}`}>
                {f.label}
              </button>
            ))}
          </div>
          <div className="mt-2">
            <TextField label="Search client, coach, gym or reference" value={search}
              onChange={e => setSearch(e.target.value)} />
          </div>

          {payees.length > 0 && (
            <details className="mt-3 rounded-card border border-ink-100 px-3 py-2">
              <summary className="text-xs font-semibold text-ink-900 cursor-pointer">
                Pending by coach and gym ({payees.length})
              </summary>
              <ul className="mt-2 divide-y divide-ink-100">
                {payees.map(t => (
                  <li key={t.key}>
                    <button type="button" onClick={() => setSearch(t.name)}
                      className="w-full flex items-center justify-between gap-2 py-2 text-start"
                      aria-label={`Show ${t.kind.toLowerCase()} ${t.name}'s rows`}>
                      <span className="min-w-0">
                        <span className="block text-xs text-ink-900 truncate">
                          <span className="text-ink-500">{t.kind}</span> {t.name}
                        </span>
                        <span className="block text-[11px] text-ink-500">
                          {t.items} {t.items === 1 ? 'item' : 'items'}
                          {t.tokenItems > 0 ? ` · ${t.tokenItems} paid with Tokens` : ''}
                        </span>
                      </span>
                      <span className="text-xs font-semibold text-ink-900 shrink-0">{formatEGP(t.amount)}</span>
                    </button>
                  </li>
                ))}
              </ul>
            </details>
          )}

          {rows.length === 0 ? (
            <EmptyState icon={<Wallet className="w-6 h-6 text-brand" />}
              title={payouts.length === 0 ? 'Nothing held for anyone' : 'Nothing matches these filters'} />
          ) : (
            <div className="space-y-3 mt-3">
              {rows.map(p => (
                <PayoutCard key={`${p.source}-${p.id}`} p={p} busy={busy} onAct={open}
                  onHistory={() => setHistoryFor(p)} />
              ))}
            </div>
          )}
        </>
      )}

      {pending && (
        <Dialog label="Confirm payout action" onClose={busy ? undefined : () => setPending(null)}
          className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900">{dialogTitle(pending)}</p>
            <p className="text-xs text-ink-700 mt-2">{dialogMessage(pending)}</p>
            {pending.kind === 'CLIENT' && fullRefund(pending.row, amountValue) && (
              <p role="alert" className="text-[11px] font-semibold text-red-700 mt-2">
                This refunds everything the client paid — the {pending.row.sourceType.toLowerCase()} will stop being usable.
              </p>
            )}
            {pending.kind === 'CLIENT' && (
              <div className="mt-3">
                <TextField label={`Amount (at most ${formatEGP(pending.row.clientRefundable)})`} type="number"
                  inputMode="decimal" min="0.01" step="0.01" max={pending.row.clientRefundable}
                  value={amount} onChange={e => setAmount(e.target.value)}
                  error={amount && amountInvalid ? 'More than FitLink holds, or not a positive amount.' : undefined} />
              </div>
            )}
            <div className="mt-3">
              <TextArea label={reasonRequired ? 'Reason (required)' : 'Reason (optional)'} maxLength={500}
                required={reasonRequired} value={reason} onChange={e => setReason(e.target.value)}
                hint={pending.kind === 'SEND' && pending.row.overrideNeeded
                  ? 'Recorded with the payout, e.g. early settlement, business exception.' : undefined} />
            </div>
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" disabled={busy} onClick={() => setPending(null)}>
                Cancel
              </Button>
              <Button className="flex-1 h-11" loading={busy}
                disabled={busy || (reasonRequired && !reason.trim()) || amountInvalid}
                onClick={() => void confirm()}>
                {confirmLabel(pending)}
              </Button>
            </div>
          </div>
        </Dialog>
      )}

      {historyFor && (
        <Dialog label="Payout history" onClose={() => setHistoryFor(null)}
          className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-5 max-h-[85vh] overflow-y-auto">
            <p className="font-semibold text-ink-900">Payout history</p>
            <p className="text-xs text-ink-500 mt-0.5">{historyFor.itemLabel} · {historyFor.clientName}</p>
            <PayoutHistory paymentId={historyFor.source === 'PAYMENT' ? historyFor.id : undefined}
              membershipId={historyFor.source === 'MEMBERSHIP' ? historyFor.id : undefined} compact />
            <Button variant="ghost" fullWidth className="h-10 mt-4" onClick={() => setHistoryFor(null)}>Close</Button>
          </div>
        </Dialog>
      )}
    </div>
  )
}

/** The amount returns everything still held and nothing was sent — so the
 *  client has all their money back, and the server ends the booking, class
 *  place, package or membership. */
function fullRefund(r: PayoutResponse, amount: number): boolean {
  return r.clientRefundable > 0 && Math.abs(amount - r.clientRefundable) < 0.005
    && !r.coachSentAt && !r.gymSentAt
}

function whoOf(p: PayoutResponse, share: PayoutShare): string {
  if (share === 'COACH') return `coach ${p.coachName}`
  if (share === 'GYM') return `gym ${p.gymName}`
  return [p.coachName && `coach ${p.coachName}`, p.gymName && `gym ${p.gymName}`].filter(Boolean).join(' and ')
}

function dialogTitle(a: Pending): string {
  switch (a.kind) {
    case 'SEND': return a.row.overrideNeeded ? 'Pay now, before completion?' : 'Send this money?'
    case 'HOLD': return 'Hold this payout?'
    case 'RELEASE': return 'Release the hold?'
    case 'CLIENT': return 'Send money to the client?'
  }
}

function dialogMessage(a: Pending): string {
  const r = a.row
  switch (a.kind) {
    case 'SEND': {
      const coach = a.share !== 'GYM' && r.coachName && shareOpen(r.coachStatus)
      const gym = a.share !== 'COACH' && r.gymName && shareOpen(r.gymStatus)
      const amount = (coach ? r.coachAmount : 0) + (gym ? r.gymAmount : 0)
      return [
        `${formatEGP(amount)} from My Credit for ${r.clientName}’s ${r.itemLabel}.`,
        coach ? `Coach ${r.coachName} receives ${formatEGP(r.coachAmount)}.` : '',
        gym ? `Gym ${r.gymName} receives ${formatEGP(r.gymAmount)}.` : '',
        r.overrideNeeded ? `The ${r.sourceType === 'CLASS' ? 'class place' : 'booking'} is ${
          (r.sourceStatus ?? '').replace(/_/g, ' ').toLowerCase()} and stays that way — this is recorded as an early payout.` : '',
        'It is recorded in Finance and cannot be sent twice.',
      ].filter(Boolean).join(' ')
    }
    case 'HOLD':
      return `The ${a.share === 'ALL' ? 'payout' : 'share'} to ${whoOf(r, a.share)} stays listed and eligible, but can’t be sent until you release it. Nothing else changes.`
    case 'RELEASE':
      return `The ${a.share === 'ALL' ? 'payout' : 'share'} to ${whoOf(r, a.share)} becomes sendable again. Nothing is sent until you press Send.`
    case 'CLIENT':
      return `Up to ${formatEGP(r.clientRefundable)} — the part FitLink still holds — goes back to ${r.clientName}’s My Credit, taken off the unsent shares. Shares already sent are not touched. A partial refund leaves the ${r.sourceType.toLowerCase()} as it is; refunding everything the client paid ends it: ${
        r.sourceType === 'BOOKING' ? 'an upcoming booking is cancelled'
        : r.sourceType === 'CLASS' ? 'the class place is cancelled'
        : `the ${r.sourceType.toLowerCase()} expires now and its upcoming bookings are cancelled`}.`
  }
}

function confirmLabel(a: Pending): string {
  switch (a.kind) {
    case 'SEND': return a.row.overrideNeeded ? 'Pay now' : 'Send money'
    case 'HOLD': return 'Hold'
    case 'RELEASE': return 'Release hold'
    case 'CLIENT': return 'Send to client'
  }
}

function PayoutCard({ p, busy, onAct, onHistory }: {
  p: PayoutResponse
  busy: boolean
  onAct: (a: Pending) => void
  onHistory: () => void
}) {
  const split = p.source === 'PAYMENT' && !!p.coachName && !!p.gymName
  const sendWord = p.overrideNeeded ? 'Pay now' : 'Send'

  function shareRow(share: 'COACH' | 'GYM') {
    const name = share === 'COACH' ? p.coachName : p.gymName
    if (!name) return null
    const status = share === 'COACH' ? p.coachStatus : p.gymStatus
    const amount = share === 'COACH' ? p.coachAmount : p.gymAmount
    const holdReason = share === 'COACH' ? p.coachHoldReason : p.gymHoldReason
    const heldAt = share === 'COACH' ? p.coachHeldAt : p.gymHeldAt
    const sentAt = share === 'COACH' ? p.coachSentAt : p.gymSentAt
    const error = share === 'COACH' ? p.coachPayoutError : p.gymPayoutError
    return (
      <div className="py-2 border-t border-ink-100 first:border-t-0">
        <div className="flex items-center justify-between gap-2">
          <p className="text-xs text-ink-900 min-w-0 truncate">
            <span className="text-ink-500">{share === 'COACH' ? 'Coach' : 'Gym'}</span> {name}
          </p>
          <div className="flex items-center gap-2 shrink-0">
            <span className="text-xs font-semibold text-ink-900">{formatEGP(amount)}</span>
            {status && (
              <span className={`text-[10px] font-semibold px-2 py-0.5 rounded-pill ${SHARE_TONE[status] ?? 'bg-ink-100 text-ink-700'}`}>
                {SHARE_LABEL[status] ?? status}
              </span>
            )}
          </div>
        </div>
        {status === 'ON_HOLD' && (
          <p className="text-[11px] text-amber-800 mt-1">
            Held {shortTime(heldAt)}{holdReason ? ` — ${holdReason}` : ''}
          </p>
        )}
        {status === 'SENT' && sentAt && <p className="text-[11px] text-ink-500 mt-1">Sent {shortTime(sentAt)}</p>}
        {status === 'FAILED' && (
          <p className="text-[11px] text-red-700 mt-1">
            Last send failed — nothing was moved{error ? `: ${error}` : ''}. Send again to retry.
          </p>
        )}
        {status === 'PROCESSING' && (
          <p className="text-[11px] text-brand mt-1">Being sent now — refresh in a moment.</p>
        )}
        {status === 'PAYEE_SUSPENDED' && (
          <p className="text-[11px] text-red-700 mt-1">Suspended — stays held until reinstated.</p>
        )}
        {status && status !== 'SENT' && status !== 'PROCESSING' && (
          <div className="flex gap-2 mt-2">
            {status === 'ON_HOLD' ? (
              <Button variant="outline" className="flex-1 h-9 !text-[11px]" disabled={busy}
                onClick={() => onAct({ kind: 'RELEASE', row: p, share: p.source === 'MEMBERSHIP' ? 'ALL' : share })}>
                <PlayCircle className="w-3.5 h-3.5" /> Release hold
              </Button>
            ) : (
              <>
                <Button className="flex-1 h-9 !text-[11px]" disabled={busy || !shareOpen(status)}
                  onClick={() => onAct({ kind: 'SEND', row: p, share: p.source === 'MEMBERSHIP' ? 'ALL' : share })}>
                  <Send className="w-3.5 h-3.5" /> {status === 'FAILED' ? 'Retry' : sendWord} to {share === 'COACH' ? 'coach' : 'gym'}
                </Button>
                <Button variant="outline" className="h-9 !text-[11px] !px-3" disabled={busy}
                  onClick={() => onAct({ kind: 'HOLD', row: p, share: p.source === 'MEMBERSHIP' ? 'ALL' : share })}>
                  <PauseCircle className="w-3.5 h-3.5" /> Hold
                </Button>
              </>
            )}
          </div>
        )}
      </div>
    )
  }

  return (
    <Card>
      <div className="flex items-start justify-between gap-3">
        <div className="min-w-0">
          <p className="text-sm font-semibold text-ink-900 truncate">{p.itemLabel}</p>
          <p className="text-xs text-ink-500">{p.clientName} · {p.sourceType.toLowerCase()} #{p.sourceId}</p>
        </div>
        <div className="shrink-0 text-right">
          <p className="text-sm font-bold text-ink-900">{formatEGP(p.total)}</p>
          <p className="text-[10px] text-ink-500">still held</p>
        </div>
      </div>

      <p className="text-[11px] text-ink-500 mt-1">
        Received {formatEGP(p.amountPaid)} {shortTime(p.paidAt)}
        {p.paymentReference ? ` · ref ${p.paymentReference}` : ''}
        {p.tokensPaid ? ` · paid with ${p.tokensPaid} Tokens${p.tokensRefunded ? ` (${p.tokensRefunded} returned)` : ''}` : ''}
      </p>
      <p className={`text-[11px] mt-1 ${p.overrideNeeded ? 'text-amber-800' : 'text-ink-700'}`}>{sourceLine(p)}</p>
      {p.status === 'LATE_CANCELLATION' && (
        <p className="text-[11px] text-emerald-700 mt-1">Late cancellation — the client got half back; this is the kept half.</p>
      )}
      {p.scannedAt && (
        <p className="text-[11px] text-ink-500 mt-1">
          QR scanned {shortTime(p.scannedAt)}{p.scannedByName ? ` by ${p.scannedByName}` : ''}
        </p>
      )}

      <div className="mt-2">
        {shareRow('COACH')}
        {shareRow('GYM')}
      </div>

      <div className="flex gap-2 mt-2">
        {split && shareOpen(p.coachStatus) && shareOpen(p.gymStatus) && (
          <Button variant="ghost" className="flex-1 h-9 !text-[11px]" disabled={busy}
            onClick={() => onAct({ kind: 'SEND', row: p, share: 'ALL' })}>
            <Send className="w-3.5 h-3.5" /> {sendWord} both
          </Button>
        )}
        {p.clientRefundable > 0 && (
          <Button variant="ghost" className="flex-1 h-9 !text-[11px]" disabled={busy}
            onClick={() => onAct({ kind: 'CLIENT', row: p })}>
            <Undo2 className="w-3.5 h-3.5" /> Send to client
          </Button>
        )}
        <Button variant="ghost" className="h-9 !text-[11px] !px-3" onClick={onHistory} aria-label="Payout history">
          <History className="w-3.5 h-3.5" />
        </Button>
      </div>
    </Card>
  )
}

const HISTORY_FILTERS = [
  { key: 'ALL', label: 'All', params: {} },
  { key: 'OVERRIDE', label: 'Early payouts', params: { override: true } },
  { key: 'HOLD', label: 'Holds', params: { action: 'HOLD' } },
  { key: 'SEND_TO_COACH', label: 'To coaches', params: { action: 'SEND_TO_COACH' } },
  { key: 'SEND_TO_GYM', label: 'To gyms', params: { action: 'SEND_TO_GYM' } },
  { key: 'SEND_TO_CLIENT', label: 'To clients', params: { action: 'SEND_TO_CLIENT' } },
  { key: 'FAILED', label: 'Failed', params: { state: 'FAILED' } },
] as const

/** payout_events, newest first. Scoped to one payment or membership when given. */
function PayoutHistory({ paymentId, membershipId, compact }: {
  paymentId?: number
  membershipId?: number
  compact?: boolean
}) {
  const [filter, setFilter] = useState<typeof HISTORY_FILTERS[number]['key']>('ALL')
  const [items, setItems] = useState<PayoutEventRow[] | null>(null)
  const [total, setTotal] = useState(0)
  const [page, setPage] = useState(0)
  const [failed, setFailed] = useState(false)

  useEffect(() => {
    const params = HISTORY_FILTERS.find(f => f.key === filter)!.params
    setFailed(false)
    qrAdminApi.payoutEvents({ ...params, paymentId, membershipId, page, size: 25 })
      .then(r => { setItems(prev => page === 0 || !prev ? r.items : [...prev, ...r.items]); setTotal(r.total) })
      .catch(() => setFailed(true))
  }, [filter, page, paymentId, membershipId])

  return (
    <div className="mt-3">
      {!compact && (
        <div className="flex gap-1.5 overflow-x-auto pb-1" role="group" aria-label="History filter">
          {HISTORY_FILTERS.map(f => (
            <button key={f.key} type="button" aria-pressed={filter === f.key}
              onClick={() => { setFilter(f.key); setPage(0); setItems(null) }}
              className={`shrink-0 h-8 px-3 rounded-pill text-[11px] font-semibold ${filter === f.key
                ? 'bg-brand-fill text-on-fill' : 'text-ink-500 border border-ink-100'}`}>
              {f.label}
            </button>
          ))}
        </div>
      )}
      {failed ? (
        <p className="text-sm text-red-700 mt-3">Could not load the payout history.</p>
      ) : items === null ? (
        <p className="text-sm text-ink-500 mt-3">Loading…</p>
      ) : items.length === 0 ? (
        <p className="text-sm text-ink-500 mt-3">No payout actions yet.</p>
      ) : (
        <div className="space-y-2 mt-2">
          {items.map(e => (
            <div key={e.id} className="p-2.5 rounded-card bg-surface-tint-1 text-xs">
              <div className="flex justify-between gap-2">
                <span className="font-semibold text-ink-900">
                  {ACTION_LABEL[e.action]}{e.overridePayout ? ' · early' : ''}
                </span>
                <span className="text-ink-900 font-semibold">{formatEGP(e.amount)}</span>
              </div>
              <p className="text-ink-500 mt-0.5">
                {e.sourceType.toLowerCase()} #{e.sourceId} · {e.recipientType.toLowerCase()}
                {e.previousState && e.newState ? ` · ${e.previousState} → ${e.newState}` : ''}
                {e.sourceStatus ? ` · ${e.sourceStatus.toLowerCase()}` : ''}
              </p>
              {e.reason && <p className="text-ink-700 mt-0.5">“{e.reason}”</p>}
              {e.failureReason && <p className="text-red-700 mt-0.5">Failed: {e.failureReason}</p>}
              <p className="text-ink-400 mt-0.5">
                {shortTime(e.createdAt)}{e.adminUserId ? ` · admin #${e.adminUserId}` : ''}
                {e.payoutReference ? ` · ${e.payoutReference}` : ''}
              </p>
            </div>
          ))}
          {items.length < total && (
            <Button variant="ghost" fullWidth className="h-9 !text-xs" onClick={() => setPage(page + 1)}>
              Load more
            </Button>
          )}
        </div>
      )}
    </div>
  )
}
