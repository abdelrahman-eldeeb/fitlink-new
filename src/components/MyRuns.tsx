import { useEffect, useState } from 'react'
import { useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Footprints, Link2, Unlink } from 'lucide-react'
import { useFormat } from '../lib/format'
import { useSection } from '../lib/useSection'
import { SectionBody } from './SectionBody'
import { CollapsibleSection } from './CollapsibleSection'
import { EmptyState } from './EmptyState'
import { Button } from './Button'
import { useToast } from './Toast'
import { fitnessApi } from '../api/fitness'
import { ApiError } from '../api/client'
import type { FitnessActivityResponse, FitnessConnectionResponse } from '../types'

const STRAVA = 'STRAVA'

/**
 * My Runs — the client's Strava activity, inside My Progress.
 *
 * <h2>Why the runs are not fetched until the connection is known</h2>
 * The activities endpoint is a live round trip to Strava on the user's own API
 * quota, and it answers 409 rather than an empty list when the account is not
 * connected or the grant was revoked. Firing it unconditionally would spend a
 * request to be told something `listConnections` already knows, on every visit
 * to My Progress by every client who has never used Strava — which is most of
 * them. So the connection section loads first and the runs section's `load`
 * returns null until it says there is something to fetch; `useSection` treats
 * null as settled, not pending, so the region renders its connect prompt
 * instead of spinning.
 *
 * <h2>The three states that are not "no runs"</h2>
 * Not connected, connected-but-needs-reauth, and not available on this server
 * are different situations with different next steps, and an empty list can
 * express none of them. Each gets its own copy.
 */
export function MyRuns() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { showToast } = useToast()
  const [params, setParams] = useSearchParams()
  const [connecting, setConnecting] = useState(false)

  const connections = useSection<FitnessConnectionResponse[]>(
    () => fitnessApi.listConnections(), [], [], t('client.runs.connectionsFailed'))

  const strava = connections.data.find(c => c.provider === STRAVA) ?? null
  const live = strava?.connected === true && strava.needsReauth === false

  const runs = useSection<FitnessActivityResponse[]>(
    () => (live ? fitnessApi.listActivities(STRAVA) : null),
    [live], [], t('client.runs.runsFailed'))

  /*
   * The OAuth callback is a browser redirect, so the app is re-entered with a
   * query flag rather than a promise resolving. Read it once, tell the user
   * what happened, and strip it from the URL — otherwise a refresh or a back
   * navigation replays the toast, and a shared link carries somebody else's
   * connect result.
   */
  useEffect(() => {
    const status = params.get('status')
    if (!status || params.get('provider') !== STRAVA) return
    if (status === 'connected') showToast(t('client.runs.connected'))
    else if (status === 'declined') showToast(t('client.runs.declined'))
    else showToast(t('client.runs.connectFailed'))
    params.delete('status')
    params.delete('provider')
    setParams(params, { replace: true })
    connections.reload()
    // Runs on the one render that carries the callback's query string.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [])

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

  async function handleDisconnect() {
    try {
      await fitnessApi.disconnect(STRAVA)
      showToast(t('client.runs.disconnected'))
      connections.reload()
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('client.runs.disconnectFailed'))
    }
  }

  // A deployment with no Strava credentials offers nothing, rather than a
  // button that can only fail.
  if (!connections.loading && strava && !strava.available) return null

  return (
    <CollapsibleSection title={t('client.runs.title')}
      icon={<Footprints className="w-4 h-4 text-brand" />}>
      <div className="pt-3 space-y-3">
        <SectionBody section={connections} rows={1}>
          {!live ? (
            <EmptyState
              icon={<Footprints className="w-6 h-6 text-brand" />}
              title={t(strava?.needsReauth ? 'client.runs.reconnectTitle' : 'client.runs.notConnectedTitle')}
              description={t(strava?.needsReauth ? 'client.runs.reconnectHint' : 'client.runs.notConnectedHint')}
              action={{
                label: t(strava?.needsReauth ? 'client.runs.reconnect' : 'client.runs.connect'),
                onClick: handleConnect,
              }} />
          ) : (
            <>
              <div className="flex items-center justify-between">
                <p className="text-xs text-ink-500 inline-flex items-center gap-1">
                  <Link2 className="w-3.5 h-3.5" />
                  {strava?.connectedAt
                    ? t('client.runs.connectedSince', {
                        date: fmt.date(strava.connectedAt, { month: 'short', day: 'numeric', year: 'numeric' }),
                      })
                    : t('client.runs.connectedLabel')}
                </p>
                <button type="button" onClick={handleDisconnect}
                  className="text-xs text-ink-500 inline-flex items-center gap-1 underline">
                  <Unlink className="w-3.5 h-3.5" /> {t('client.runs.disconnect')}
                </button>
              </div>

              <SectionBody section={runs} rows={3}>
                {runs.data.length === 0 ? (
                  <EmptyState icon={<Footprints className="w-6 h-6 text-brand" />}
                    title={t('client.runs.noRuns')}
                    description={t('client.runs.noRunsHint')} />
                ) : (
                  <div className="space-y-2">
                    {runs.data.map(run => <RunRow key={run.providerActivityId} run={run} />)}
                  </div>
                )}
              </SectionBody>
            </>
          )}
        </SectionBody>

        {connecting && (
          <Button fullWidth loading disabled>{t('client.runs.connect')}</Button>
        )}
      </div>
    </CollapsibleSection>
  )
}

/**
 * One activity. Every measure is optional because providers omit what the
 * device never recorded — a treadmill run has no elevation, a watch-less run
 * has no heart rate — so each is rendered only when present rather than shown
 * as a zero, which would read as a measurement rather than an absence.
 */
function RunRow({ run }: { run: FitnessActivityResponse }) {
  const { t } = useTranslation()
  const fmt = useFormat()

  const stats = [
    run.distanceMeters != null && t('client.runs.km', { value: (run.distanceMeters / 1000).toFixed(2) }),
    run.movingTimeSeconds != null && duration(run.movingTimeSeconds),
    run.elevationGainMeters != null && run.elevationGainMeters > 0
      && t('client.runs.elevation', { value: Math.round(run.elevationGainMeters) }),
    run.averageHeartRate != null && t('client.runs.bpm', { value: Math.round(run.averageHeartRate) }),
  ].filter(Boolean) as string[]

  return (
    <div className="border border-ink-100 rounded-card p-3">
      <div className="flex items-start justify-between gap-3">
        <p className="font-medium text-ink-900 text-sm">{run.name}</p>
        {/* Translated when we know the type, shown raw when we do not —
            providers add activity types faster than anyone adds strings. */}
        <span className="text-[11px] text-ink-500 shrink-0">
          {t(`client.runs.type.${run.type.toUpperCase()}`, { defaultValue: run.type })}
        </span>
      </div>
      <p className="text-xs text-ink-500 mt-0.5">
        {fmt.date(run.startedAt, { weekday: 'short', month: 'short', day: 'numeric' })}
        {' · '}
        {fmt.time(run.startedAt, { hour: 'numeric', minute: '2-digit' })}
      </p>
      {stats.length > 0 && (
        <p className="text-xs text-ink-700 mt-1">{stats.join(' · ')}</p>
      )}
    </div>
  )
}

/** h:mm:ss, or m:ss under an hour. Digits only, so it needs no translation. */
function duration(totalSeconds: number): string {
  const h = Math.floor(totalSeconds / 3600)
  const m = Math.floor((totalSeconds % 3600) / 60)
  const s = totalSeconds % 60
  const pad = (n: number) => String(n).padStart(2, '0')
  return h > 0 ? `${h}:${pad(m)}:${pad(s)}` : `${m}:${pad(s)}`
}
