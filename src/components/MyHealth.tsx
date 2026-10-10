import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { AlertTriangle, HeartPulse, Link2, RefreshCw, Unlink } from 'lucide-react'
import { useFormat } from '../lib/format'
import { useSection } from '../lib/useSection'
import { clientHealthView, sleepParts, strain } from '../lib/myHealth'
import type { HealthProblem } from '../lib/myHealth'
import { Switch } from './CoachUI'
import { HealthMetrics } from './HealthMetrics'
import { Badge } from './Badge'
import { Button } from './Button'
import { Dialog } from './Dialog'
import { ErrorBanner } from './Spinner'
import { SkeletonRows } from './Skeleton'
import { useToast } from './Toast'
import { fitnessApi } from '../api/fitness'
import { ApiError } from '../api/client'
import type { MyHealthResponse } from '../types'

const WHOOP = 'WHOOP'

/**
 * My Health — Client Profile → My Progress → My Health (phase_cg).
 *
 * WHOOP is where the numbers come from; My Health is the feature. Everything
 * shown is FitLink's stored copy from our API, so the screen loads with WHOOP
 * disconnected, revoked or down, and a problem with WHOOP is stated above the
 * last numbers rather than replacing them. Only what WHOOP measures is shown,
 * as it measured it — no interpretation, no advice.
 */
export function MyHealth() {
  const { t } = useTranslation()
  const { showToast } = useToast()
  const [version, setVersion] = useState(0)
  const [connecting, setConnecting] = useState(false)
  const [syncing, setSyncing] = useState(false)
  const [savingShare, setSavingShare] = useState(false)
  // A save or a sync answers with the new state; shown at once, then the section re-reads.
  const [override, setOverride] = useState<MyHealthResponse | null>(null)

  const section = useSection<MyHealthResponse | null>(
    () => fitnessApi.myHealth(), [version], null, t('client.myHealth.loadFailed'))
  const res = override ?? section.data
  const view = clientHealthView(res, section.loading, !!section.error && !override)
  const refresh = () => { setOverride(null); setVersion(v => v + 1) }

  async function connect() {
    setConnecting(true)
    try {
      const { authorizationUrl } = await fitnessApi.startConnect(WHOOP)
      // A full navigation: WHOOP's consent page will not run in a frame.
      window.location.assign(authorizationUrl)
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('client.myHealth.connectFailed'))
      setConnecting(false)
    }
  }

  async function sync() {
    setSyncing(true)
    try {
      setOverride(await fitnessApi.syncWhoop())
      showToast(t('client.myHealth.synced'))
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('client.myHealth.syncFailed'))
      refresh()
    } finally { setSyncing(false) }
  }

  async function setShare(on: boolean) {
    setSavingShare(true)
    try {
      setOverride(await fitnessApi.setHealthSharing(on))
      showToast(t(on ? 'client.myHealth.sharedOn' : 'client.myHealth.sharedOff'))
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('client.myHealth.shareFailed'))
    } finally { setSavingShare(false) }
  }

  if (view.kind === 'loading') return <div className="pt-5"><SkeletonRows rows={3} /></div>
  if (view.kind === 'error') {
    return (
      <div className="pt-5">
        <ErrorBanner inline message={t('client.myHealth.loadFailedHint')} onRetry={refresh} />
      </div>
    )
  }
  if (view.kind === 'notConnected' || view.kind === 'unavailable') {
    return (
      <HealthEmpty title={t('client.myHealth.connectTitle')}
        hint={t(view.kind === 'unavailable' ? 'client.myHealth.unavailableHint' : 'client.myHealth.connectHint')}
        action={view.kind === 'notConnected'
          ? <Button className="mt-5" loading={connecting} onClick={connect}>{t('client.myHealth.connect')}</Button>
          : null} />
    )
  }

  const r = res!
  const reconnectable = view.kind === 'problem' || (view.kind === 'data' && view.problem && view.problem !== 'apiError')
  const problem = view.kind === 'problem' ? view.problem : view.kind === 'data' ? view.problem : null

  return (
    <div className="pb-8">
      {r.mock && <DevBadge />}

      {problem && (
        <ProblemNotice problem={problem} hasData={view.kind === 'data'}
          action={reconnectable
            ? <Button size="sm" className="mt-3" loading={connecting} onClick={connect}>{t('client.myHealth.reconnect')}</Button>
            : <Button size="sm" variant="outline" className="mt-3" loading={syncing} onClick={sync}>{t('client.myHealth.tryAgain')}</Button>} />
      )}

      {view.kind === 'syncing' && (
        <div className="pt-5" aria-busy="true">
          <p className="text-sm text-ink-700">{t('client.myHealth.firstSync')}</p>
          <div className="mt-4"><SkeletonRows rows={2} /></div>
          <Button variant="outline" size="sm" className="mt-4" loading={syncing} onClick={sync}>{t('client.myHealth.refresh')}</Button>
        </div>
      )}
      {view.kind === 'noData' && (
        <HealthEmpty title={t('client.myHealth.noDataTitle')} hint={t('client.myHealth.noDataHint')} action={null} />
      )}

      {r.snapshot && <HealthMetrics snapshot={r.snapshot} lastSyncedAt={r.lastSyncedAt} />}

      {r.recentDays.length > 1 && <RecentDays days={r.recentDays} />}

      <section className="mt-8 border-t border-ink-100 pt-5" aria-label={t('client.myHealth.shareTitle')}>
        <div className="flex items-start justify-between gap-4">
          <div className="min-w-0">
            <p className="text-sm font-semibold text-ink-900">{t('client.myHealth.shareTitle')}</p>
            <p className="text-xs text-ink-500 mt-1 leading-relaxed">{t('client.myHealth.shareHint')}</p>
          </div>
          <Switch checked={r.shareWithCoaches} disabled={savingShare} onChange={setShare}
            label={t('client.myHealth.shareTitle')} />
        </div>
      </section>

      <WhoopPanel res={r} syncing={syncing} onSync={sync} onDisconnected={refresh} />
      {r.mock && <MockWhoopPanel onChanged={refresh} />}
    </div>
  )
}

/** The last days, newest first: the client's own history, not shown to coaches. */
function RecentDays({ days }: { days: MyHealthResponse['recentDays'] }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  return (
    <section className="mt-7" aria-label={t('client.myHealth.recentTitle')}>
      <h3 className="text-base font-bold text-ink-900 mb-1">{t('client.myHealth.recentTitle')}</h3>
      <ul>
        {days.map(d => {
          const sleep = d.sleepDurationMs != null ? sleepParts(d.sleepDurationMs) : null
          return (
            <li key={d.dayStart} className="flex items-center gap-3 py-3 border-b border-ink-100 last:border-0">
              <span className="w-20 shrink-0 text-sm text-ink-700">{fmt.date(d.dayStart, { weekday: 'short', day: 'numeric' })}</span>
              <span className="flex-1 grid grid-cols-3 gap-2 text-sm tabular-nums text-ink-900">
                <span><bdi>{d.recoveryScore != null ? `${d.recoveryScore}%` : '–'}</bdi></span>
                <span><bdi>{sleep ? t('client.myHealth.hm', sleep) : '–'}</bdi></span>
                <span><bdi>{d.dayStrain != null ? strain(d.dayStrain) : '–'}</bdi></span>
              </span>
            </li>
          )
        })}
      </ul>
      <p className="text-[11px] text-ink-500 mt-2">{t('client.myHealth.recentLegend')}</p>
    </section>
  )
}

function ProblemNotice({ problem, hasData, action }: { problem: HealthProblem; hasData: boolean; action: React.ReactNode }) {
  const { t } = useTranslation()
  const text = problem === 'expired' ? 'client.myHealth.expired'
    : problem === 'revoked' ? 'client.myHealth.revoked' : 'client.myHealth.apiError'
  return (
    <div role="status" className="mt-5 rounded-2xl border border-ink-200 p-4">
      <p className="text-sm font-semibold text-ink-900 flex items-center gap-2">
        <AlertTriangle className="w-4 h-4 text-amber-600 shrink-0" aria-hidden /> {t(text)}
      </p>
      <p className="text-xs text-ink-500 mt-1">
        {t(problem === 'apiError' ? 'client.myHealth.apiErrorHint' : 'client.myHealth.reconnectHint')}
        {hasData && <> {t('client.myHealth.showingLast')}</>}
      </p>
      {action}
    </div>
  )
}

/** WHOOP as a source: status, refresh, disconnect. Below the data, like Strava in My Runs. */
function WhoopPanel({ res, syncing, onSync, onDisconnected }: {
  res: MyHealthResponse
  syncing: boolean
  onSync: () => void
  onDisconnected: () => void
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { showToast } = useToast()
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)
  const live = res.status !== 'TOKEN_EXPIRED' && res.status !== 'REVOKED'

  async function confirm() {
    setBusy(true)
    try {
      await fitnessApi.disconnect(WHOOP)
      showToast(t('client.myHealth.disconnected'))
      setOpen(false)
      onDisconnected()
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('client.myHealth.disconnectFailed'))
    } finally { setBusy(false) }
  }

  return (
    <section className="mt-6 rounded-2xl border border-ink-100 p-4" aria-label={t('client.myHealth.whoopPanel')}>
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 min-w-0">
          <Link2 className="w-4 h-4 text-brand shrink-0" aria-hidden />
          <p className="font-medium text-ink-900 text-sm truncate">WHOOP</p>
          {live ? <Badge tone="teal">{t('client.myHealth.statusConnected')}</Badge>
            : <Badge tone="amber">{t('client.myHealth.statusReconnect')}</Badge>}
        </div>
        {live && (
          <button type="button" onClick={onSync} disabled={syncing} aria-label={t('client.myHealth.refresh')}
            className="h-9 px-2 -me-2 rounded-pill inline-flex items-center gap-1.5 text-sm font-semibold text-brand hover:bg-surface-tint-1 disabled:opacity-60">
            <RefreshCw className={`w-4 h-4 ${syncing ? 'animate-spin' : ''}`} aria-hidden />
            {t('client.myHealth.refresh')}
          </button>
        )}
      </div>
      {res.connectedAt && (
        <p className="text-[11px] text-ink-500 mt-2">
          {t('client.myHealth.connectedSince', { date: fmt.date(res.connectedAt, { day: 'numeric', month: 'short', year: 'numeric' }) })}
        </p>
      )}
      <p className="text-xs text-ink-700 mt-2">{t('client.myHealth.panelHint')}</p>
      <div className="flex justify-center mt-3">
        <button type="button" onClick={() => setOpen(true)} className="text-xs text-ink-500 inline-flex items-center gap-1 underline">
          <Unlink className="w-3.5 h-3.5" aria-hidden /> {t('client.myHealth.disconnect')}
        </button>
      </div>
      {open && (
        <Dialog label={t('client.myHealth.disconnectTitle')} alert onClose={busy ? undefined : () => setOpen(false)}
          className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-5">
            <p className="font-semibold text-ink-900 mb-2">{t('client.myHealth.disconnectTitle')}</p>
            <p className="text-sm text-ink-700 leading-relaxed">{t('client.myHealth.disconnectBody')}</p>
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setOpen(false)} disabled={busy}>
                {t('common.cancel')}
              </Button>
              <button type="button" onClick={() => void confirm()} disabled={busy}
                className="flex-1 h-11 rounded-pill text-sm font-semibold bg-danger-fill text-white disabled:opacity-60">
                {busy ? t('common.working') : t('client.myHealth.disconnect')}
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </section>
  )
}

/** Says, wherever mock data shows, that it is not real. English only, like the other dev tooling. */
function DevBadge() {
  return (
    <p className="mt-3 text-[11px] font-semibold text-ink-700 inline-flex items-center gap-1.5 rounded-pill border border-dashed border-ink-300 px-2.5 py-1" dir="ltr">
      DEV_ONLY · simulated WHOOP data
    </p>
  )
}

/** DEV_ONLY: put the mock WHOOP into each state. Never rendered against real WHOOP (the server says `mock`). */
function MockWhoopPanel({ onChanged }: { onChanged: () => void }) {
  const { showToast } = useToast()
  const [busy, setBusy] = useState(false)
  async function run(label: string, action: () => Promise<unknown>, thenSync = false) {
    setBusy(true)
    try {
      await action()
      if (thenSync) await fitnessApi.syncWhoop().catch(() => undefined)
      showToast(label); onChanged()
    } catch (e) { showToast(e instanceof ApiError ? e.message : 'Mock action failed') }
    finally { setBusy(false) }
  }
  return (
    <section className="mt-4 rounded-2xl border border-dashed border-ink-300 p-4" dir="ltr">
      <p className="text-xs font-semibold text-ink-700">Development: simulated WHOOP</p>
      <p className="text-[11px] text-ink-500 mt-0.5">Each button changes the mock, then syncs, to show that state.</p>
      <div className="grid grid-cols-2 gap-2 mt-3">
        <Button size="sm" variant="outline" disabled={busy}
          onClick={() => run('Mock: workout added (webhook)', fitnessApi.mockWhoop.addWorkout)}>New workout</Button>
        <Button size="sm" variant="outline" disabled={busy}
          onClick={() => run('Mock: WHOOP down', fitnessApi.mockWhoop.fail, true)}>WHOOP down</Button>
        <Button size="sm" variant="outline" disabled={busy}
          onClick={() => run('Mock: access revoked', fitnessApi.mockWhoop.revoke, true)}>Revoke access</Button>
        <Button size="sm" variant="outline" disabled={busy}
          onClick={() => run('Mock: refresh token expired', fitnessApi.mockWhoop.expire)}>Expire grant</Button>
      </div>
    </section>
  )
}

function HealthEmpty({ title, hint, action }: { title: string; hint: string; action: React.ReactNode }) {
  return (
    <div className="flex flex-col items-center text-center pt-10 pb-6">
      <span className="w-16 h-16 rounded-full bg-surface-tint-1 flex items-center justify-center" aria-hidden>
        <HeartPulse className="w-7 h-7 text-brand" />
      </span>
      <p className="font-semibold text-ink-900 mt-4">{title}</p>
      <p className="text-sm text-ink-500 mt-1 max-w-[290px]">{hint}</p>
      {action}
    </div>
  )
}
