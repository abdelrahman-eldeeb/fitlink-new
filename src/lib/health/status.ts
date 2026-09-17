import type {
  HealthPlatform, HealthStatus, LocalDateKey, StepData, StepSource, UnavailableReason,
} from './types.ts'
import { HealthError } from './types.ts'
import type { NativeAuthorization, NativeAvailability, NativeDay } from './nativeBridge.ts'
import type { ConnectionRecord } from './connectionRecord.ts'
import { enumerateDays } from './dates.ts'

/**
 * The two decisions every adapter shares, kept free of I/O so they can be
 * tested exhaustively: what state the connection is in, and whether a native
 * answer is trustworthy enough to show.
 */

export function resolveStatus(input: {
  platform: Exclude<HealthPlatform, 'web'>
  source: StepSource
  availability: NativeAvailability
  authorization: NativeAuthorization | null
  record: ConnectionRecord
}): HealthStatus {
  const { platform, source, availability, authorization, record } = input

  if (availability !== 'available') {
    return { kind: 'unavailable', platform, reason: availability satisfies UnavailableReason }
  }

  // The user's choice in FitLink comes first. A grant left over from before a
  // disconnect is not a connection: FitLink does not read until asked again.
  if (!record.connected) return { kind: 'not_connected', platform, source }

  switch (authorization) {
    case 'granted':
    case 'requested':
      return {
        kind: 'connected', platform, source,
        connectedAt: record.connectedAt ?? new Date(0).toISOString(),
        lastSyncedAt: record.lastSyncedAt,
        accessUnverifiable: authorization === 'requested',
      }
    case 'denied':
      return { kind: record.everGranted ? 'revoked' : 'denied', platform, source }
    case 'not_determined':
      return { kind: 'permission_required', platform, source }
    default:
      return { kind: 'error', platform, source, code: 'bad_response' }
  }
}

/** The record after a permission request, whatever its outcome. */
export function recordAfterRequest(record: ConnectionRecord, authorization: NativeAuthorization, now: Date): ConnectionRecord {
  return {
    connected: true,
    connectedAt: record.connected && record.connectedAt ? record.connectedAt : now.toISOString(),
    lastSyncedAt: record.connected ? record.lastSyncedAt : null,
    everGranted: record.everGranted || authorization === 'granted',
  }
}

/**
 * Native days → {@link StepData}, or a thrown `bad_response`.
 *
 * Refuses rather than repairs: a negative, fractional-beyond-rounding, NaN or
 * Infinity count, a missing day or an extra one means the plugin and this code
 * disagree, and showing any number then would be showing a guess.
 */
export function normalizeDays(
  days: unknown,
  start: LocalDateKey,
  end: LocalDateKey,
  source: StepSource,
  syncedAt: Date,
): StepData[] {
  if (!Array.isArray(days)) throw new HealthError('bad_response', 'days is not a list')
  const expected = enumerateDays(start, end)
  const byDate = new Map<string, NativeDay>()
  for (const d of days as NativeDay[]) {
    if (!d || typeof d.date !== 'string' || byDate.has(d.date)) {
      throw new HealthError('bad_response', 'malformed or duplicate day')
    }
    byDate.set(d.date, d)
  }
  if (byDate.size !== expected.length) throw new HealthError('bad_response', 'wrong number of days')

  const iso = syncedAt.toISOString()
  return expected.map(date => {
    const day = byDate.get(date)
    if (!day) throw new HealthError('bad_response', `missing ${date}`)
    if (day.steps === null) return { date, steps: 0, recorded: false, source, syncedAt: iso }
    if (typeof day.steps !== 'number' || !Number.isFinite(day.steps) || day.steps < 0) {
      throw new HealthError('bad_response', `bad count for ${date}`)
    }
    // HealthKit sums are doubles; a step is whole.
    return { date, steps: Math.round(day.steps), recorded: true, source, syncedAt: iso }
  })
}

const AVAILABILITY: readonly NativeAvailability[] =
  ['available', 'unsupported_device', 'not_installed', 'update_required', 'unsupported_os']
const AUTHORIZATION: readonly NativeAuthorization[] = ['granted', 'denied', 'not_determined', 'requested']

export function parseAvailability(value: unknown): NativeAvailability {
  const v = (value as { availability?: unknown } | null)?.availability
  if (AVAILABILITY.includes(v as NativeAvailability)) return v as NativeAvailability
  throw new HealthError('bad_response', 'unknown availability')
}

export function parseAuthorization(value: unknown, platform: 'ios' | 'android'): NativeAuthorization {
  const v = (value as { authorization?: unknown } | null)?.authorization
  // `requested` is HealthKit's word only; from Health Connect it is a bug.
  if (AUTHORIZATION.includes(v as NativeAuthorization) && !(platform === 'android' && v === 'requested')) {
    return v as NativeAuthorization
  }
  throw new HealthError('bad_response', 'unknown authorization')
}
