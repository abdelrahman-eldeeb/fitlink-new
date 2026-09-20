import { useEffect, useState } from 'react'
import { QrCode, ShieldAlert, RotateCw, Ban, Wallet, Send } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { PromptModal } from '../../components/PromptModal'
import { ConfirmModal } from '../../components/ConfirmModal'
import { qrAdminApi } from '../../api/qr'
import { ApiError } from '../../api/client'
import type {
  AdminQrResponse, QrScanEventResponse, QrStatsResponse, PlatformCreditResponse, QrDetailResponse,
  PayoutResponse,
} from '../../types'

/** Why a held payout cannot be sent yet, in the admin's words. */
const PAYOUT_BLOCKED: Record<string, string> = {
  NOT_SCANNED: 'Waiting for the client’s QR to be scanned in the app.',
  SCANNER_NOT_BOOKED_ENTITY: 'Scanned by someone who is not the coach or gym this is booked with.',
  PAYEE_SUSPENDED: 'The coach or gym this is paid to is suspended. It stays held and can be sent once they are reinstated.',
}

/** One side of a split payment, when it is not simply waiting with the row
 *  (owner decision 2026-09-19: a suspended side's share waits on its own). */
function shareNote(status: PayoutResponse['coachStatus']): string {
  if (status === 'SENT') return ' — sent'
  if (status === 'PAYEE_SUSPENDED') return ' — suspended, held'
  return ''
}

/** What in `total` is owed to a suspended side, and so will not go on Send. */
function heldForSuspended(p: PayoutResponse): number {
  return (p.coachStatus === 'PAYEE_SUSPENDED' ? p.coachAmount : 0)
    + (p.gymStatus === 'PAYEE_SUSPENDED' ? p.gymAmount : 0)
}

/** Admin screens are English-only — same local helper as Dashboard and PenaltyAppeals. */
function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
}

const FILTERS = [
  { key: 'LIVE',    label: 'Live' },
  { key: 'ALL',     label: 'All' },
  { key: 'USED',    label: 'Used' },
  { key: 'REVOKED', label: 'Revoked' },
] as const

/** Status drives colour, because the only thing worth spotting at a glance in
 *  this list is which codes are still capable of moving money. */
const STATUS_TONE: Record<string, string> = {
  ACTIVE:  'bg-emerald-50 text-emerald-700',
  EXPIRED: 'bg-ink-100 text-ink-700',
  USED:    'bg-surface-tint-1 text-ink-700',
  REVOKED: 'bg-red-50 text-red-700',
}

function shortTime(iso: string | null) {
  if (!iso) return '—'
  return new Date(iso).toLocaleString(undefined,
    { month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit' })
}

export function AdminQrCodes() {
  const [stats, setStats] = useState<QrStatsResponse | null>(null)
  const [credit, setCredit] = useState<PlatformCreditResponse | null>(null)
  const [rows, setRows] = useState<AdminQrResponse[]>([])
  const [alerts, setAlerts] = useState<QrScanEventResponse[]>([])
  const [detail, setDetail] = useState<QrDetailResponse | null>(null)
  const [filter, setFilter] = useState<typeof FILTERS[number]['key']>('LIVE')
  const [tab, setTab] = useState<'CODES' | 'PAYOUTS' | 'ALERTS'>('CODES')
  const [payouts, setPayouts] = useState<PayoutResponse[]>([])
  const [sending, setSending] = useState<PayoutResponse | null>(null)
  const [sendBusy, setSendBusy] = useState(false)
  const [notice, setNotice] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [revoking, setRevoking] = useState<string | null>(null)

  function load() {
    setError(null)
    const params = filter === 'LIVE' ? { liveOnly: true }
      : filter === 'ALL' ? {} : { status: filter }
    Promise.all([
      qrAdminApi.stats(),
      qrAdminApi.credit(),
      qrAdminApi.list(params),
      qrAdminApi.alerts(50),
      qrAdminApi.payouts(),
    ])
      .then(([s, c, l, a, p]) => { setStats(s); setCredit(c); setRows(l); setAlerts(a); setPayouts(p) })
      .catch(err => setError(err instanceof ApiError ? err.message : 'Could not load QR codes.'))
      .finally(() => setLoading(false))
  }
  useEffect(load, [filter])

  async function act(publicId: string, fn: () => Promise<unknown>) {
    setBusyId(publicId); setError(null)
    try { await fn(); load(); setDetail(null) }
    catch (err) { setError(err instanceof ApiError ? err.message : 'That did not work.') }
    finally { setBusyId(null); setRevoking(null) }
  }

  async function confirmSend() {
    if (!sending) return
    setSendBusy(true); setError(null); setNotice(null)
    try {
      const sent = await qrAdminApi.sendPayout(sending)
      setNotice(`Sent ${formatEGP(sent.total)} for ${sent.clientName}’s ${sent.itemLabel}.`)
      load()
    } catch (err) {
      // The server's refusal says why (already sent, not scanned, refunded).
      setError(err instanceof ApiError ? err.message : 'Could not send this money.')
      load()
    } finally {
      setSendBusy(false); setSending(null)
    }
  }

  const readyCount = payouts.filter(p => p.readyToSend).length

  if (loading) return (
    <div>
      <TopHeader title="QR codes" subtitle="Credentials, scans and alerts" showBack={false} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      <TopHeader title="QR codes" subtitle="Credentials, scans and alerts" showBack={false} />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {notice && (
          <p role="status" className="mt-3 text-xs font-semibold text-emerald-700 bg-emerald-50 rounded-card px-3 py-2">
            {notice}
          </p>
        )}

        {/* Escrow first: this is money the platform is holding on behalf of
            people who have not been paid yet, and it is the number an admin
            most needs to see is going down as well as up. */}
        {credit && (
          <Card className="mt-3">
            <div className="flex items-center gap-2">
              <Wallet className="w-4 h-4 text-brand" />
              <p className="text-xs font-semibold text-ink-700">My Credit — held for coaches and gyms</p>
            </div>
            <p className="text-3xl font-bold text-ink-900 mt-1">{formatEGP(credit.balance)}</p>
            <p className="text-xs text-ink-500 mt-1">
              {credit.heldPayments} payment{credit.heldPayments === 1 ? '' : 's'} and{' '}
              {credit.heldMemberships} membership{credit.heldMemberships === 1 ? '' : 's'} waiting
              for you to send. Once the booked coach or gym scans the client’s QR in the app, send it from Send money.
            </p>
          </Card>
        )}

        {stats && (
          <div className="grid grid-cols-3 gap-2 mt-3">
            {[
              { label: 'Live', value: stats.live },
              { label: 'Used', value: stats.used },
              { label: 'Revoked', value: stats.revoked },
              { label: 'Scans 24h', value: stats.scansLast24h },
              { label: 'Flagged 24h', value: stats.suspiciousLast24h, alert: stats.suspiciousLast24h > 0 },
              { label: 'Alerts', value: alerts.length, alert: alerts.length > 0 },
            ].map(s => (
              <Card key={s.label} className="!p-3">
                <p className={`text-xl font-bold ${s.alert ? 'text-red-700' : 'text-ink-900'}`}>{s.value}</p>
                <p className="text-[11px] text-ink-500">{s.label}</p>
              </Card>
            ))}
          </div>
        )}

        <div className="flex gap-2 mt-4">
          {(['CODES', 'PAYOUTS', 'ALERTS'] as const).map(t => (
            <button key={t} type="button" onClick={() => setTab(t)}
              className={`flex-1 h-9 rounded-pill text-xs font-semibold ${
                tab === t ? 'bg-brand-fill text-on-fill' : 'border border-border-brand-subtle text-ink-700'}`}>
              {t === 'CODES' ? 'Credentials'
                : t === 'PAYOUTS' ? `Send money${readyCount ? ` (${readyCount})` : ''}`
                : `Alerts${alerts.length ? ` (${alerts.length})` : ''}`}
            </button>
          ))}
        </div>

        {tab === 'PAYOUTS' ? (
          payouts.length === 0 ? (
            <EmptyState icon={<Wallet className="w-6 h-6 text-brand" />} title="Nothing held for anyone" />
          ) : (
            <div className="space-y-3 mt-3">
              {payouts.map(p => (
                <Card key={`${p.source}-${p.id}`}>
                  <div className="flex items-start justify-between gap-3">
                    <div className="min-w-0">
                      <p className="text-sm font-semibold text-ink-900 truncate">{p.itemLabel}</p>
                      <p className="text-xs text-ink-500">{p.clientName} · {p.purpose}</p>
                    </div>
                    <p className="shrink-0 text-sm font-bold text-ink-900">{formatEGP(p.total)}</p>
                  </div>

                  {/* Exactly where the money goes, before anyone presses Send. */}
                  <div className="mt-2 space-y-0.5 text-xs text-ink-700">
                    {p.coachName && <p>Coach {p.coachName}: {formatEGP(p.coachAmount)}{shareNote(p.coachStatus)}</p>}
                    {p.gymName && <p>Gym {p.gymName}: {formatEGP(p.gymAmount)}{shareNote(p.gymStatus)}</p>}
                  </div>
                  {p.readyToSend && (p.coachStatus === 'PAYEE_SUSPENDED' || p.gymStatus === 'PAYEE_SUSPENDED') && (
                    <p className="text-[11px] text-amber-700 mt-1">
                      Send pays {formatEGP(p.total - heldForSuspended(p))} now. The suspended side’s share stays held until they are reinstated.
                    </p>
                  )}

                  {p.status === 'LATE_CANCELLATION' ? (
                    <p className="text-[11px] text-emerald-700 mt-2">
                      Late cancellation — the client got half back; this is the kept half. No scan needed.
                    </p>
                  ) : p.readyToSend ? (
                    <p className="text-[11px] text-emerald-700 mt-2">
                      Scanned in the app {shortTime(p.scannedAt)} by {p.scannedByName ?? 'the booked entity'}
                    </p>
                  ) : (
                    <p className="text-[11px] text-amber-700 mt-2">
                      {PAYOUT_BLOCKED[p.status] ?? 'Not ready to send.'}
                      {p.status === 'SCANNER_NOT_BOOKED_ENTITY' && p.scannedByName && ` (${p.scannedByName})`}
                    </p>
                  )}

                  <Button className="w-full h-10 mt-3 !text-xs" disabled={!p.readyToSend || sendBusy}
                    onClick={() => setSending(p)}>
                    <Send className="w-3.5 h-3.5" /> Send money
                  </Button>
                </Card>
              ))}
            </div>
          )
        ) : tab === 'CODES' ? (
          <>
            <div className="flex gap-2 mt-3">
              {FILTERS.map(f => (
                <button key={f.key} type="button" onClick={() => setFilter(f.key)}
                  className={`flex-1 h-8 rounded-pill text-[11px] font-semibold ${
                    filter === f.key ? 'bg-surface-tint-1 text-brand border border-border-brand'
                                     : 'text-ink-500 border border-ink-100'}`}>
                  {f.label}
                </button>
              ))}
            </div>

            {rows.length === 0 ? (
              <EmptyState icon={<QrCode className="w-6 h-6 text-brand" />} title="No QR codes here" />
            ) : (
              <div className="space-y-3 mt-3">
                {rows.map(r => (
                  <Card key={r.publicId}>
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className="text-sm font-semibold text-ink-900 truncate">{r.subjectLabel}</p>
                        <p className="text-xs text-ink-500">{r.subjectName} · {r.purpose}</p>
                      </div>
                      <span className={`shrink-0 text-[11px] font-semibold px-2 py-1 rounded-pill ${
                        STATUS_TONE[r.status] ?? 'bg-ink-100 text-ink-500'}`}>
                        {r.status}
                      </span>
                    </div>

                    <div className="flex flex-wrap gap-x-4 gap-y-1 mt-2 text-[11px] text-ink-500">
                      <span>{r.settlementMode === 'CONFIRM_CASH' ? 'Confirms cash' : 'Held money — admin sends'}</span>
                      <span>{r.singleUse ? 'Single use' : 'Reusable'}</span>
                      <span>Expires {shortTime(r.expiresAt)}</span>
                      {r.usedAt && <span>Used {shortTime(r.usedAt)} by {r.usedByName ?? 'unknown'}</span>}
                      {r.scanCount > 0 && (
                        <span className={r.failedScanCount > 0 ? 'text-red-700 font-semibold' : ''}>
                          {r.scanCount} scan{r.scanCount === 1 ? '' : 's'}
                          {r.failedScanCount > 0 && `, ${r.failedScanCount} refused`}
                        </span>
                      )}
                    </div>
                    {r.revokedReason && (
                      <p className="text-[11px] text-red-700 mt-1">Revoked: {r.revokedReason}</p>
                    )}

                    <div className="flex gap-2 mt-3">
                      <Button variant="outline" className="flex-1 h-9 !text-xs"
                        disabled={busyId === r.publicId}
                        onClick={() => qrAdminApi.detail(r.publicId).then(setDetail)}>
                        Scan history
                      </Button>
                      {r.status === 'ACTIVE' && (
                        <>
                          <Button variant="outline" className="flex-1 h-9 !text-xs"
                            disabled={busyId === r.publicId}
                            onClick={() => act(r.publicId, () => qrAdminApi.regenerate(r.publicId))}>
                            <RotateCw className="w-3.5 h-3.5" /> Regenerate
                          </Button>
                          <Button variant="outline" className="flex-1 h-9 !text-xs !text-red-700 !border-red-200"
                            disabled={busyId === r.publicId}
                            onClick={() => setRevoking(r.publicId)}>
                            <Ban className="w-3.5 h-3.5" /> Revoke
                          </Button>
                        </>
                      )}
                    </div>
                  </Card>
                ))}
              </div>
            )}
          </>
        ) : alerts.length === 0 ? (
          <EmptyState icon={<ShieldAlert className="w-6 h-6 text-brand" />} title="Nothing flagged" />
        ) : (
          <div className="space-y-2 mt-3">
            {alerts.map(a => (
              <Card key={a.id} className="border border-red-100">
                <div className="flex items-start gap-2">
                  <ShieldAlert className="w-4 h-4 text-red-700 shrink-0 mt-0.5" />
                  <div className="min-w-0">
                    <p className="text-xs font-semibold text-red-700">{a.outcome}</p>
                    <p className="text-xs text-ink-700 mt-0.5">{a.suspicionReason}</p>
                    <p className="text-[11px] text-ink-400 mt-1">
                      {shortTime(a.scannedAt)}
                      {a.scannerName && ` · ${a.scannerName}`}
                      {a.clientIp && ` · ${a.clientIp}`}
                    </p>
                  </div>
                </div>
              </Card>
            ))}
          </div>
        )}
      </div>

      {detail && (
        <Dialog label="Scan history" onClose={() => setDetail(null)} onClick={() => setDetail(null)}
          className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-5 max-h-[80vh] overflow-y-auto"
               onClick={e => e.stopPropagation()}>
            <p className="font-semibold text-ink-900">Scan history</p>
            <p className="text-xs text-ink-500 mt-0.5">{detail.credential.subjectLabel}</p>
            {detail.scans.length === 0 ? (
              <p className="text-sm text-ink-500 mt-4">Never presented.</p>
            ) : (
              <div className="mt-3 space-y-2">
                {detail.scans.map(s => (
                  <div key={s.id} className={`p-2.5 rounded-card text-xs ${
                    s.suspicious ? 'bg-red-50 border border-red-100' : 'bg-surface-tint-1'}`}>
                    <div className="flex justify-between gap-2">
                      <span className={`font-semibold ${s.outcome === 'VALID' ? 'text-emerald-700' : 'text-ink-700'}`}>
                        {s.outcome}
                      </span>
                      <span className="text-ink-400">{shortTime(s.scannedAt)}</span>
                    </div>
                    <p className="text-ink-500 mt-0.5">
                      {s.scannerName ?? 'unidentified'}{s.clientIp && ` · ${s.clientIp}`}
                    </p>
                    {s.suspicionReason && <p className="text-red-700 mt-1">{s.suspicionReason}</p>}
                  </div>
                ))}
              </div>
            )}
            <Button variant="ghost" fullWidth className="h-10 mt-4" onClick={() => setDetail(null)}>
              Close
            </Button>
          </div>
        </Dialog>
      )}

      <ConfirmModal
        open={sending !== null}
        title="Send this money?"
        message={sending ? [
          `${formatEGP(sending.total - heldForSuspended(sending))} from My Credit for ${sending.clientName}’s ${sending.itemLabel}.`,
          // Only the shares this Send pays: not one already sent, not a suspended side's.
          sending.coachName && !sending.coachStatus?.match(/^(SENT|PAYEE_SUSPENDED)$/)
            ? `Coach ${sending.coachName} receives ${formatEGP(sending.coachAmount)}.` : '',
          sending.gymName && !sending.gymStatus?.match(/^(SENT|PAYEE_SUSPENDED)$/)
            ? `Gym ${sending.gymName} receives ${formatEGP(sending.gymAmount)}.` : '',
          heldForSuspended(sending) > 0 ? `${formatEGP(heldForSuspended(sending))} stays held for the suspended side.` : '',
          'This cannot be undone here.',
        ].filter(Boolean).join(' ') : ''}
        confirmLabel="Send money"
        busy={sendBusy}
        onCancel={() => setSending(null)}
        onConfirm={() => void confirmSend()}
      />

      <PromptModal
        open={revoking !== null}
        title="Revoke this QR code"
        label="Reason"
        onCancel={() => setRevoking(null)}
        onConfirm={(reason) => revoking && act(revoking, () => qrAdminApi.revoke(revoking, reason))}
      />
    </div>
  )
}
