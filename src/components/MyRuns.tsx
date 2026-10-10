import { useEffect, useMemo, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Footprints, Link2, RefreshCw, Route, Unlink } from 'lucide-react'
import { useFormat } from '../lib/format'
import { useSection } from '../lib/useSection'
import { duration, kmh, km, pace, decodePolyline } from '../lib/runFormat'
import { SectionBody } from './SectionBody'
import { Segmented } from './Segmented'
import { HeroNumber, MetricStrip } from './CoachUI'
import { Badge } from './Badge'
import { Button } from './Button'
import { Dialog } from './Dialog'
import { SkeletonChart, SkeletonRows } from './Skeleton'
import { useToast } from './Toast'
import { RouteMap } from './map/RouteMap'
import { fitnessApi } from '../api/fitness'
import { ApiError } from '../api/client'
import type { FitnessConnectionResponse, RunDetail, RunPeriod, RunRange, RunStats, RunSummary } from '../types'

const STRAVA = 'STRAVA'
const RANGES: RunRange[] = ['week', 'month', '30d', 'all']
const EMPTY_STATS: RunStats = {
  range: 'all', from: null, runs: 0, distanceMeters: 0, movingTimeSeconds: 0,
  averagePaceSecondsPerKm: null, averageSpeedMps: null, longestRunMeters: 0, elevationGainMeters: 0,
}

/**
 * My Runs — Client Profile → My Progress → My Runs (a view of the Progress
 * page, like Weight and Workouts).
 *
 * Everything shown is FitLink's stored copy, read from our API: the list, the
 * totals and the chart load with Strava disconnected, revoked or down. Strava
 * is only where runs come from, so its controls sit in one panel below the
 * history rather than around it.
 */
export function MyRuns({ onOpenRun }: { onOpenRun: (runId: number) => void }) {
  const { t } = useTranslation()
  const { showToast } = useToast()
  const [range, setRange] = useState<RunRange>('month')
  const [syncing, setSyncing] = useState(false)
  const [connecting, setConnecting] = useState(false)
  // Bumped after a sync or a simulated Strava change, so every region re-reads.
  const [version, setVersion] = useState(0)
  const refresh = () => setVersion(v => v + 1)

  const connections = useSection<FitnessConnectionResponse[]>(
    () => fitnessApi.listConnections(), [version], [], t('client.runs.connectionsFailed'))
  const strava = connections.data.find(c => c.provider === STRAVA) ?? null

  const anyRuns = useSection<RunStats>(
    () => fitnessApi.runStats('all'), [version], EMPTY_STATS, t('client.runs.runsFailed'))
  const stats = useSection<RunStats>(
    () => fitnessApi.runStats(range), [range, version], EMPTY_STATS, t('client.runs.runsFailed'))
  const series = useSection<RunPeriod[]>(
    () => (range === 'all' ? fitnessApi.runsMonthly(12) : fitnessApi.runsWeekly(8)),
    [range, version], [], t('client.runs.runsFailed'))

  // The first page through useSection (loading / error / retry); further
  // pages append below it.
  const firstPage = useSection(
    () => fitnessApi.listRuns(range, 0), [range, version],
    { items: [] as RunSummary[], page: 0, size: 20, hasMore: false, total: 0 }, t('client.runs.runsFailed'))
  const [more, setMore] = useState<RunSummary[]>([])
  const [nextPage, setNextPage] = useState(1)
  const [hasMore, setHasMore] = useState(false)
  const [loadingMore, setLoadingMore] = useState(false)
  useEffect(() => {
    setMore([]); setNextPage(1); setHasMore(firstPage.data.hasMore)
  }, [firstPage.data])

  async function loadMore() {
    setLoadingMore(true)
    try {
      const page = await fitnessApi.listRuns(range, nextPage)
      setMore(prev => [...prev, ...page.items])
      setNextPage(page.page + 1)
      setHasMore(page.hasMore)
    } catch {
      showToast(t('client.runs.runsFailed'))
    } finally { setLoadingMore(false) }
  }

  async function handleConnect() {
    setConnecting(true)
    try {
      const { authorizationUrl } = await fitnessApi.startConnect(STRAVA)
      // A full navigation, not a popup: Strava's consent page refuses to be
      // framed, and a popup is what mobile browsers block first.
      window.location.assign(authorizationUrl)
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('client.runs.connectFailed'))
      setConnecting(false)
    }
  }

  async function handleSync() {
    setSyncing(true)
    try {
      const res = await fitnessApi.syncStrava()
      showToast(t('client.runs.synced', { count: res.imported }))
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('client.runs.syncFailed'))
    } finally {
      setSyncing(false)
      refresh()
    }
  }

  const live = strava?.connected === true && !strava.needsReauth
  const runs = [...firstPage.data.items, ...more]
  const nothingYet = !anyRuns.loading && !anyRuns.error && anyRuns.data.runs === 0

  return (
    <div className="pb-8">
      {nothingYet ? (
        <RunsEmpty
          title={t('client.runs.emptyTitle')}
          hint={t(live ? 'client.runs.emptyHintConnected'
            : strava && !strava.available ? 'client.runs.emptyHintUnavailable' : 'client.runs.emptyHint')}
          action={live
            ? <Button className="mt-5" loading={syncing} onClick={handleSync}>{t('client.runs.syncNow')}</Button>
            : strava?.available
              ? <Button className="mt-5" loading={connecting} onClick={handleConnect}>
                  {t(strava.needsReauth ? 'client.runs.reconnect' : 'client.runs.connect')}
                </Button>
              : null} />
      ) : (
        <>
          <Segmented value={range} onChange={v => setRange(v as RunRange)}
            options={RANGES.map(r => ({ value: r, label: t(`client.runs.range.${r}`) }))} />

          <SectionBody section={stats} skeleton={<div className="pt-5"><SkeletonRows rows={2} /></div>}>
            <div key={range} className="mt-5 fl-fade-in">
              <HeroNumber label={t('client.runs.totalDistance')} value={km(stats.data.distanceMeters)}
                unit={t('client.runs.kmUnit')}
                note={stats.data.longestRunMeters > 0
                  ? t('client.runs.longest', { value: km(stats.data.longestRunMeters) }) : null} />
              <MetricStrip size="m" className="mt-4 pt-4 border-t border-ink-100" items={[
                { label: t('client.runs.totalRuns'), value: String(stats.data.runs) },
                { label: t('client.runs.totalTime'), value: duration(stats.data.movingTimeSeconds) },
                { label: t('client.runs.avgPacePerKm'),
                  value: stats.data.averagePaceSecondsPerKm != null ? pace(stats.data.averagePaceSecondsPerKm) : '–' },
              ]} />
            </div>
          </SectionBody>

          <SectionBody section={series} skeleton={<div className="mt-6"><SkeletonChart rows={2} /></div>}>
            <DistanceBars periods={series.data} monthly={range === 'all'} />
          </SectionBody>

          <h3 className="text-base font-bold text-ink-900 mt-7 mb-1">{t('client.runs.history')}</h3>
          <SectionBody section={firstPage} skeleton={<SkeletonRows rows={3} />}>
            {runs.length === 0 ? (
              <p className="text-sm text-ink-500 py-6 text-center">{t('client.runs.noneInRange')}</p>
            ) : (
              <ul>
                {runs.map(run => <RunRow key={run.id} run={run} onOpen={() => onOpenRun(run.id)} />)}
              </ul>
            )}
            {hasMore && (
              <Button variant="outline" fullWidth className="mt-4 h-11" loading={loadingMore} onClick={loadMore}>
                {t('client.runs.showMore')}
              </Button>
            )}
          </SectionBody>
        </>
      )}

      <SectionBody section={connections} skeleton={<div className="mt-8"><SkeletonRows rows={1} /></div>}>
        {/* Not shown before the first connect: the empty state above already
            offers it, and "your runs stay" means nothing with none yet. */}
        {strava && !(nothingYet && !strava.connected) && (
          <StravaPanel strava={strava} syncing={syncing} connecting={connecting}
            onSync={handleSync} onConnect={handleConnect} onChanged={refresh} />
        )}
        {strava?.mock && strava.connected && <MockStravaPanel onChanged={refresh} />}
      </SectionBody>
    </div>
  )
}

/** One run in the history: compact, like the Progress page's other lists. */
function RunRow({ run, onOpen }: { run: RunSummary; onOpen: () => void }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const detail = [
    run.movingTimeSeconds != null && duration(run.movingTimeSeconds),
    run.paceSecondsPerKm != null && `${pace(run.paceSecondsPerKm)} /km`,
  ].filter(Boolean).join(' · ')
  return (
    <li className="border-b border-ink-100 last:border-0">
      <button type="button" onClick={onOpen} className="w-full flex items-center gap-3.5 py-3.5 text-start active:opacity-70">
        <span className="w-12 h-12 shrink-0 rounded-2xl bg-surface-tint-1 text-brand flex items-center justify-center" aria-hidden>
          <Footprints className="w-[22px] h-[22px]" />
        </span>
        <span className="flex-1 min-w-0">
          <span dir="auto" className="block text-[15px] font-semibold text-ink-900 truncate text-start">
            {run.name || t('client.runs.untitled')}
          </span>
          <span className="block text-xs text-ink-700 mt-0.5">
            {fmt.date(run.startTime, { weekday: 'short', month: 'short', day: 'numeric' })}
            {' · '}{sourceLabel(t, run.source)}
          </span>
        </span>
        <span className="text-end shrink-0">
          {run.distanceMeters != null && (
            <span className="block text-num-m text-ink-900 tabular-nums"><bdi dir="ltr">{km(run.distanceMeters)} km</bdi></span>
          )}
          {detail && <span className="block text-xs text-ink-500 tabular-nums mt-0.5"><bdi dir="ltr">{detail}</bdi></span>}
        </span>
      </button>
    </li>
  )
}

/** Distance per week (or month, for all time), oldest on the start side —
 *  the bar pattern of Health & Steps' seven days. */
function DistanceBars({ periods, monthly }: { periods: RunPeriod[]; monthly: boolean }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  if (periods.length === 0) return null
  const max = Math.max(0, ...periods.map(p => p.distanceMeters))
  return (
    <div className="mt-6">
      <p className="text-xs font-medium text-ink-700 mb-2">
        {t(monthly ? 'client.runs.lastMonths' : 'client.runs.lastWeeks', { count: periods.length })}
      </p>
      <ul className="grid gap-1.5 items-end" style={{ gridTemplateColumns: `repeat(${periods.length}, minmax(0, 1fr))` }}>
        {periods.map(p => {
          const date = new Date(`${p.start}T00:00:00`)
          const label = monthly ? fmt.date(date, { month: 'narrow' }) : fmt.date(date, { day: 'numeric' })
          const height = max > 0 && p.distanceMeters > 0 ? Math.max(4, Math.round((p.distanceMeters / max) * 56)) : 0
          return (
            <li key={p.start} className="flex flex-col items-center gap-1"
              aria-label={`${fmt.date(date, monthly ? { month: 'long', year: 'numeric' } : { month: 'short', day: 'numeric' })}: ${km(p.distanceMeters)} km`}>
              <div className="h-14 w-full flex items-end justify-center" aria-hidden="true">
                {height > 0
                  ? <div className="w-full max-w-[18px] rounded-t-md bg-brand-fill" style={{ height }} />
                  : <div className="w-full max-w-[18px] h-[2px] rounded bg-ink-100" />}
              </div>
              <span className="text-[10px] text-ink-500" aria-hidden="true">{label}</span>
            </li>
          )
        })}
      </ul>
    </div>
  )
}

/**
 * Where the runs come from: status, last sync, Sync now, and connect /
 * reconnect / disconnect — kept out of the history above it.
 */
function StravaPanel({ strava, syncing, connecting, onSync, onConnect, onChanged }: {
  strava: FitnessConnectionResponse
  syncing: boolean
  connecting: boolean
  onSync: () => void
  onConnect: () => void
  onChanged: () => void
}) {
  const { t } = useTranslation()
  const live = strava.connected && !strava.needsReauth
  if (!strava.available && !strava.connected) return null

  const badge = syncing ? <Badge tone="teal">{t('client.runs.syncing')}</Badge>
    : strava.needsReauth ? <Badge tone="amber">{t('client.runs.expired')}</Badge>
    : strava.connected ? <Badge tone="teal">{t('client.runs.statusConnected')}</Badge>
    : <Badge tone="gray">{t('client.runs.statusDisconnected')}</Badge>

  return (
    <section className="mt-8 rounded-2xl border border-ink-100 p-4" aria-label={t('client.runs.stravaPanel')}>
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 min-w-0">
          <Link2 className="w-4 h-4 text-brand shrink-0" aria-hidden />
          <p className="font-medium text-ink-900 text-sm truncate">Strava</p>
          {badge}
        </div>
        {live && (
          <button type="button" onClick={onSync} disabled={syncing}
            aria-label={t('client.runs.syncNow')}
            className="h-9 px-2 -me-2 rounded-pill inline-flex items-center gap-1.5 text-sm font-semibold text-brand hover:bg-surface-tint-1 disabled:opacity-60">
            <RefreshCw className={`w-4 h-4 ${syncing ? 'animate-spin' : ''}`} aria-hidden />
            {t('client.runs.syncNow')}
          </button>
        )}
      </div>

      {strava.connected && (
        <p className="text-[11px] text-ink-500 mt-2">
          {syncing ? t('client.runs.syncingLong') : <LastSynced at={strava.lastSyncAt} failed={strava.lastSyncStatus === 'FAILED'} />}
        </p>
      )}
      <p className="text-xs text-ink-700 mt-2">
        {t(strava.needsReauth ? 'client.runs.reconnectHint'
          : strava.connected ? 'client.runs.connectedHint' : 'client.runs.disconnectedHint')}
      </p>

      {!live && strava.available && (
        <Button fullWidth className="mt-3 h-11" loading={connecting} onClick={onConnect}>
          {t(strava.needsReauth ? 'client.runs.reconnect' : 'client.runs.connect')}
        </Button>
      )}
      {strava.connected && <DisconnectLink onDone={onChanged} />}
    </section>
  )
}

function LastSynced({ at, failed }: { at: string | null; failed: boolean }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  if (!at) return <>{t('client.runs.notSyncedYet')}</>
  const when = t('client.runs.syncedAt', {
    date: fmt.date(at, { month: 'short', day: 'numeric' }),
    time: fmt.time(at, { hour: 'numeric', minute: '2-digit' }),
  })
  return <>{failed ? t('client.runs.lastSyncFailed', { when }) : when}</>
}

/** Disconnect, saying plainly that the runs stay. */
function DisconnectLink({ onDone }: { onDone: () => void }) {
  const { t } = useTranslation()
  const { showToast } = useToast()
  const [open, setOpen] = useState(false)
  const [busy, setBusy] = useState(false)

  async function confirm() {
    setBusy(true)
    try {
      await fitnessApi.disconnect(STRAVA)
      showToast(t('client.runs.disconnected'))
      setOpen(false)
      onDone()
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('client.runs.disconnectFailed'))
    } finally { setBusy(false) }
  }

  return (
    <>
      <div className="flex justify-center mt-3">
        <button type="button" onClick={() => setOpen(true)}
          className="text-xs text-ink-500 inline-flex items-center gap-1 underline">
          <Unlink className="w-3.5 h-3.5" aria-hidden="true" /> {t('client.runs.disconnect')}
        </button>
      </div>
      {open && (
        <Dialog label={t('client.runs.disconnectTitle')} alert onClose={busy ? undefined : () => setOpen(false)}
          className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-5">
            <p className="font-semibold text-ink-900 mb-2">{t('client.runs.disconnectTitle')}</p>
            <p className="text-sm text-ink-700 leading-relaxed">{t('client.runs.disconnectBody')}</p>
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setOpen(false)} disabled={busy}>
                {t('common.cancel')}
              </Button>
              <button type="button" onClick={() => void confirm()} disabled={busy}
                className="flex-1 h-11 rounded-pill text-sm font-semibold bg-danger-fill text-white disabled:opacity-60">
                {busy ? t('common.working') : t('client.runs.disconnect')}
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </>
  )
}

/**
 * Development only, shown when the server runs its mock Strava: make the
 * changes a runner would make on Strava, each delivered as the webhook Strava
 * would send. Never rendered against real Strava (the server says `mock`).
 */
function MockStravaPanel({ onChanged }: { onChanged: () => void }) {
  const { showToast } = useToast()
  const [busy, setBusy] = useState(false)

  async function run(label: string, action: () => Promise<unknown>) {
    setBusy(true)
    try { await action(); showToast(label); onChanged() }
    catch (e) { showToast(e instanceof ApiError ? e.message : 'Mock action failed') }
    finally { setBusy(false) }
  }
  async function newestRunId(): Promise<string> {
    const list = await fitnessApi.mockStrava.activities()
    const runs = list.filter(a => a.type !== 'Ride').sort((a, b) => b.startedAt.localeCompare(a.startedAt))
    if (!runs[0]) throw new Error('No mock runs left')
    return runs[0].providerActivityId
  }

  // Development tooling, English only on purpose (like the admin screens).
  return (
    <section className="mt-4 rounded-2xl border border-dashed border-ink-300 p-4" dir="ltr">
      <p className="text-xs font-semibold text-ink-700">Development: simulated Strava</p>
      <p className="text-[11px] text-ink-500 mt-0.5">Each button changes the mock and sends the webhook Strava would.</p>
      <div className="grid grid-cols-2 gap-2 mt-3">
        <Button size="sm" variant="outline" disabled={busy}
          onClick={() => run('Mock: run created', fitnessApi.mockStrava.createRun)}>New run</Button>
        <Button size="sm" variant="outline" disabled={busy}
          onClick={() => run('Mock: newest run edited', async () => fitnessApi.mockStrava.editRun(await newestRunId()))}>Edit newest</Button>
        <Button size="sm" variant="outline" disabled={busy}
          onClick={() => run('Mock: newest run deleted', async () => fitnessApi.mockStrava.deleteRun(await newestRunId()))}>Delete newest</Button>
        <Button size="sm" variant="outline" disabled={busy}
          onClick={() => run('Mock: access revoked on Strava', fitnessApi.mockStrava.revoke)}>Revoke access</Button>
      </div>
    </section>
  )
}

/** The Progress page's empty pattern (icon in a tinted circle, title, hint). */
function RunsEmpty({ title, hint, action }: { title: string; hint: string; action: React.ReactNode }) {
  return (
    <div className="flex flex-col items-center text-center pt-10 pb-6">
      <span className="w-16 h-16 rounded-full bg-surface-tint-1 flex items-center justify-center" aria-hidden>
        <Route className="w-7 h-7 text-brand" />
      </span>
      <p className="font-semibold text-ink-900 mt-4">{title}</p>
      <p className="text-sm text-ink-500 mt-1 max-w-[280px]">{hint}</p>
      {action}
    </div>
  )
}

/* ── Run detail ─────────────────────────────────────────────────────────── */

/**
 * One run, from FitLink's stored copy — the route on the app's own map, then
 * the numbers. Nothing here asks Strava.
 */
export function RunDetailView({ runId }: { runId: number }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const run = useSection<RunDetail | null>(
    () => fitnessApi.getRun(runId), [runId], null, t('client.runs.runFailed'))
  const route = useMemo(
    () => (run.data?.routePolyline ? decodePolyline(run.data.routePolyline) : []), [run.data?.routePolyline])

  return (
    <div className="px-5 pb-8">
      <SectionBody section={run} skeleton={<SkeletonChart rows={3} />}>
        {run.data && (() => {
          const r = run.data
          const speed = r.averageSpeedMps
          return (
            <>
              <h2 dir="auto" className="text-h1 text-ink-900 text-start">{r.name || t('client.runs.untitled')}</h2>
              <p className="text-body text-ink-500 mt-1">
                {fmt.date(r.startTime, { weekday: 'long', month: 'long', day: 'numeric', year: 'numeric' })}
              </p>

              {route.length >= 2 && <div className="mt-5"><RouteMap points={route} /></div>}

              <div className="mt-5 rounded-panel bg-surface shadow-card p-5">
                <HeroNumber label={t('client.runs.distance')}
                  value={r.distanceMeters != null ? km(r.distanceMeters) : '–'} unit={t('client.runs.kmUnit')} />
                <MetricStrip size="m" className="mt-4 pt-4 border-t border-ink-100" items={[
                  { label: t('client.runs.duration'), value: r.movingTimeSeconds != null ? duration(r.movingTimeSeconds) : '–' },
                  { label: t('client.runs.avgPacePerKm'), value: r.paceSecondsPerKm != null ? pace(r.paceSecondsPerKm) : '–' },
                  { label: t('client.runs.avgSpeedKmh'), value: speed != null ? kmh(speed) : '–' },
                ]} />
                <MetricStrip size="m" className="mt-4 pt-4 border-t border-ink-100" items={[
                  { label: t('client.runs.elevationGainM'),
                    value: r.totalElevationGainMeters != null ? String(Math.round(r.totalElevationGainMeters)) : '–' },
                  { label: t('client.runs.avgHeartRate'),
                    value: r.averageHeartrate != null ? `${Math.round(r.averageHeartrate)}` : '–' },
                  { label: t('client.runs.maxHeartRate'),
                    value: r.maxHeartrate != null ? `${Math.round(r.maxHeartrate)}` : '–' },
                ]} />
              </div>

              <dl className="mt-6">
                <DetailRow label={t('client.runs.date')}
                  value={fmt.date(r.startTime, { day: 'numeric', month: 'short', year: 'numeric' })} />
                <DetailRow label={t('client.runs.startTime')}
                  value={fmt.time(r.startTime, { hour: 'numeric', minute: '2-digit' })} />
                {r.elapsedTimeSeconds != null && (
                  <DetailRow label={t('client.runs.elapsed')} value={<bdi dir="ltr">{duration(r.elapsedTimeSeconds)}</bdi>} />
                )}
                {r.calories != null && (
                  <DetailRow label={t('client.runs.calories')} value={t('client.runs.kcal', { value: Math.round(r.calories) })} />
                )}
                <DetailRow label={t('client.runs.source')} value={sourceLabel(t, r.source)} />
              </dl>

              {r.description && (
                <p dir="auto" className="mt-5 text-body text-ink-700 whitespace-pre-line text-start">{r.description}</p>
              )}
            </>
          )
        })()}
      </SectionBody>
    </div>
  )
}

function DetailRow({ label, value }: { label: string; value: React.ReactNode }) {
  return (
    <div className="flex items-center justify-between gap-3 py-3 border-b border-ink-100 last:border-0">
      <dt className="text-sm text-ink-500">{label}</dt>
      <dd className="text-sm font-semibold text-ink-900 tabular-nums">{value}</dd>
    </div>
  )
}

function sourceLabel(t: (k: string) => string, source: RunSummary['source']): string {
  return source === 'STRAVA' ? 'Strava' : t('client.runs.sourceManual')
}
