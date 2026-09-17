import { useCallback, useEffect, useMemo, useRef, useState } from 'react'
import { addDays, getHealthService, localDateKey, msUntilNextLocalDay, HealthError } from '../lib/health'
import type { HealthErrorCode, HealthService, HealthStatus, StepData } from '../lib/health'

/** Days shown in the history strip, today included. */
export const HISTORY_DAYS = 7

/** Automatic refreshes (foreground, midnight) closer together than this are
 *  skipped. A manual refresh always runs. */
const AUTO_REFRESH_GAP_MS = 15_000

export interface HealthStepsState {
  service: HealthService
  /** null only before the first status check has answered. */
  status: HealthStatus | null
  /** Today's steps, oldest-first history ending today. Only ever from the store. */
  today: StepData | null
  history: StepData[]
  /** A read failed while connected. The status stays what it is. */
  readError: HealthErrorCode | null
  loading: boolean
  refreshing: boolean
  busy: 'connecting' | 'disconnecting' | null
  refresh: () => void
  connect: () => Promise<void>
  disconnect: (revokePermission: boolean) => Promise<{ permissionRevoked: boolean } | null>
  openSettings: () => Promise<boolean>
  installOrUpdate: () => Promise<boolean>
}

/**
 * Health & Steps for one screen.
 *
 * <h2>When steps are read</h2>
 * On mount (the section being opened); when the app comes back to the foreground (`visibilitychange`,
 * which a Capacitor web view fires on resume too — and which is also how a
 * permission changed in Settings shows up); when the user taps refresh; and
 * once at local midnight while the screen stays open, so "today" rolls over.
 * There is no polling loop. Background delivery (HKObserverQuery / Health
 * Connect changes tokens) would call {@link HealthStepsState.refresh} from a
 * native event; it is not built, because it needs entitlements that only a
 * packaged app can hold.
 *
 * <h2>What this never does</h2>
 * Fill a number in. Before the store answers `today` is null, a failed read
 * leaves the last real values with `readError` set, and a status other than
 * connected clears them.
 */
export function useHealthSteps(): HealthStepsState {
  const service = useMemo(() => getHealthService(), [])
  const [status, setStatus] = useState<HealthStatus | null>(null)
  const [today, setToday] = useState<StepData | null>(null)
  const [history, setHistory] = useState<StepData[]>([])
  const [readError, setReadError] = useState<HealthErrorCode | null>(null)
  const [loading, setLoading] = useState(true)
  const [refreshing, setRefreshing] = useState(false)
  const [busy, setBusy] = useState<HealthStepsState['busy']>(null)

  // Guards against an older load finishing after a newer one.
  const seq = useRef(0)
  const lastLoad = useRef(0)
  const mounted = useRef(true)

  const load = useCallback(async (known?: HealthStatus) => {
    const mine = ++seq.current
    lastLoad.current = Date.now()
    const live = () => mounted.current && mine === seq.current
    setRefreshing(true)
    try {
      const next = known ?? await service.getConnectionStatus()
      if (!live()) return
      setStatus(next)
      if (next.kind !== 'connected') {
        setToday(null); setHistory([]); setReadError(null)
        return
      }
      const end = localDateKey()
      try {
        // One query for the week; today is its last day.
        const days = await service.getStepsForDateRange(addDays(end, -(HISTORY_DAYS - 1)), end)
        if (!live()) return
        setHistory(days)
        setToday(days[days.length - 1] ?? null)
        setReadError(null)
        // The sync time is written by the service on success; re-read it.
        const after = await service.getConnectionStatus()
        if (live()) setStatus(after)
      } catch (err) {
        if (live()) setReadError(err instanceof HealthError ? err.code : 'unknown')
      }
    } catch (err) {
      if (live()) {
        setStatus({
          kind: 'error', platform: service.platform, source: service.source,
          code: err instanceof HealthError ? err.code : 'unknown',
        })
      }
    } finally {
      if (live()) { setLoading(false); setRefreshing(false) }
    }
  }, [service])

  const refresh = useCallback(() => { void load() }, [load])

  useEffect(() => {
    mounted.current = true
    void load()
    return () => { mounted.current = false }
  }, [load])

  // Foreground + midnight. Web has nothing to refresh, so it listens to nothing.
  useEffect(() => {
    if (service.platform === 'web') return
    let midnight: number | undefined
    const auto = () => {
      if (Date.now() - lastLoad.current >= AUTO_REFRESH_GAP_MS) void load()
    }
    const armMidnight = () => {
      window.clearTimeout(midnight)
      midnight = window.setTimeout(() => { void load(); armMidnight() }, msUntilNextLocalDay())
    }
    const onVisible = () => {
      if (document.visibilityState !== 'visible') return
      auto()
      armMidnight()   // timers stall in the background; re-aim on return
    }
    document.addEventListener('visibilitychange', onVisible)
    armMidnight()
    return () => {
      document.removeEventListener('visibilitychange', onVisible)
      window.clearTimeout(midnight)
    }
  }, [service, load])

  const connect = useCallback(async () => {
    setBusy('connecting')
    try {
      const next = await service.requestPermissions()
      await load(next)
    } catch (err) {
      if (mounted.current) {
        setStatus({ kind: 'error', platform: service.platform, source: service.source,
          code: err instanceof HealthError ? err.code : 'unknown' })
      }
    } finally {
      if (mounted.current) setBusy(null)
    }
  }, [service, load])

  const disconnect = useCallback(async (revokePermission: boolean) => {
    setBusy('disconnecting')
    try {
      const res = await service.disconnect({ revokePermission })
      await load()
      return res
    } catch {
      return null
    } finally {
      if (mounted.current) setBusy(null)
    }
  }, [service, load])

  const openSettings = useCallback(() => service.openHealthSettings().catch(() => false), [service])
  const installOrUpdate = useCallback(() => service.installOrUpdateStore().catch(() => false), [service])

  return {
    service, status, today, history, readError, loading, refreshing, busy,
    refresh, connect, disconnect, openSettings, installOrUpdate,
  }
}
