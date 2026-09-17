import type {
  DisconnectResult, HealthService, HealthStatus, LocalDateKey, StepData, StepSource,
} from './types.ts'
import { HealthError } from './types.ts'
import type { FitLinkHealthPlugin, NativeAuthorization } from './nativeBridge.ts'
import type { ConnectionStore } from './connectionRecord.ts'
import { deviceTimeZone, localDateKey } from './dates.ts'
import {
  normalizeDays, parseAuthorization, parseAvailability, recordAfterRequest, resolveStatus,
} from './status.ts'

/**
 * What {@link createNativeHealthService} needs to know about one platform.
 * The Apple Health and Health Connect adapters are each one of these; the
 * lifecycle below is identical for both because the plugin contract is.
 */
export interface NativePlatformSpec {
  platform: 'ios' | 'android'
  source: StepSource
  canRevokePermission: boolean
}

export interface NativeDeps {
  plugin: FitLinkHealthPlugin
  store: ConnectionStore
  now?: () => Date
  timeZone?: () => string
}

export function createNativeHealthService(spec: NativePlatformSpec, deps: NativeDeps): HealthService {
  const { plugin, store } = deps
  const now = deps.now ?? (() => new Date())
  const timeZone = deps.timeZone ?? deviceTimeZone
  const { platform, source } = spec

  async function call<T>(run: () => Promise<T>): Promise<T> {
    try {
      return await run()
    } catch (err) {
      if (err instanceof HealthError) throw err
      // Capacitor rejects with { code, message }. The message may describe the
      // query; it never carries step values, but it is still not logged.
      const code = (err as { code?: unknown } | null)?.code
      throw new HealthError(code === 'QUERY_FAILED' ? 'query_failed' : 'unknown')
    }
  }

  async function availability() {
    return parseAvailability(await call(() => plugin.getAvailability()))
  }

  async function status(authorization?: NativeAuthorization): Promise<HealthStatus> {
    const avail = await availability()
    const record = store.read()
    // Permission is only worth asking about when there is a store and FitLink
    // is meant to be connected to it.
    const auth = avail === 'available' && record.connected
      ? authorization ?? parseAuthorization(await call(() => plugin.getAuthorization()), platform)
      : null
    return resolveStatus({ platform, source, availability: avail, authorization: auth, record })
  }

  async function readRange(start: LocalDateKey, end: LocalDateKey): Promise<StepData[]> {
    const current = await status()
    if (current.kind !== 'connected') {
      // Reading without a connection would come back empty on iPhone and look
      // like a day of zero steps. Refuse instead.
      throw new HealthError('query_failed', `not connected (${current.kind})`)
    }
    const result = await call(() => plugin.readDailySteps({ start, end, timeZone: timeZone() }))
    const syncedAt = now()
    const days = normalizeDays((result as { days?: unknown } | null)?.days, start, end, source, syncedAt)
    store.write({ ...store.read(), lastSyncedAt: syncedAt.toISOString() })
    return days
  }

  return {
    platform,
    source,
    canRevokePermission: spec.canRevokePermission,

    async isAvailable() {
      return (await availability()) === 'available'
    },

    getConnectionStatus: () => status(),

    async requestPermissions() {
      const avail = await availability()
      if (avail !== 'available') {
        return resolveStatus({ platform, source, availability: avail, authorization: null, record: store.read() })
      }
      const record = store.read()
      const before = parseAuthorization(await call(() => plugin.getAuthorization()), platform)
      // After a denial the system sheet either will not appear again (Health
      // Connect, after two) or shows nothing new (HealthKit) — asking again
      // would be a button that does nothing. The way back is Settings.
      const auth = before === 'denied'
        ? before
        : parseAuthorization(await call(() => plugin.requestAuthorization()), platform)
      store.write(recordAfterRequest(record, auth, now()))
      return status(auth)
    },

    async getTodaySteps() {
      const today = localDateKey(now())
      return (await readRange(today, today))[0]
    },

    async getStepsForDate(date) {
      return (await readRange(date, date))[0]
    },

    getStepsForDateRange: readRange,

    async disconnect(opts): Promise<DisconnectResult> {
      // FitLink's side is cleared first and whatever the OS then does: the user
      // asked FitLink to stop, and a failed revoke must not leave it reading.
      store.clear()
      if (!opts?.revokePermission || !spec.canRevokePermission) return { permissionRevoked: false }
      try {
        const res = await plugin.revokeAuthorization()
        return { permissionRevoked: (res as { revoked?: unknown } | null)?.revoked === true }
      } catch {
        return { permissionRevoked: false }
      }
    },

    async openHealthSettings() {
      const res = await call(() => plugin.openHealthSettings())
      return (res as { opened?: unknown } | null)?.opened === true
    },

    async installOrUpdateStore() {
      const res = await call(() => plugin.openStoreListing())
      return (res as { opened?: unknown } | null)?.opened === true
    },
  }
}
