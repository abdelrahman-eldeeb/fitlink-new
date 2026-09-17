import type { StepSource } from './types.ts'

/**
 * What FitLink itself remembers about a health connection, on this device.
 *
 * The phone's health store is the authority on permission. This record holds
 * only what the OS cannot tell us: whether the user chose to connect FitLink
 * (versus merely having granted access once), when, when FitLink last read
 * successfully, and whether access was ever confirmed — the last is what tells
 * "revoked" apart from "denied" on Health Connect.
 *
 * <h2>Why on the device, not on the server</h2>
 * Health permissions belong to one phone: granting on an iPhone grants nothing
 * on the user's Android tablet. A server-side "connected" flag would be wrong
 * on every other device the account signs in on. No step count is stored here
 * or sent anywhere — they are read from the store each time.
 *
 * Kept per source, so a record written by the iOS build is never read as
 * Health Connect's.
 */
export interface ConnectionRecord {
  connected: boolean
  connectedAt: string | null
  lastSyncedAt: string | null
  /** The OS once confirmed access. Never set on iPhone, which cannot confirm. */
  everGranted: boolean
}

export interface KeyValueStore {
  getItem(key: string): string | null
  setItem(key: string, value: string): void
  removeItem(key: string): void
}

const PREFIX = 'fitlink.health.connection.v1.'

export const EMPTY_RECORD: ConnectionRecord = {
  connected: false, connectedAt: null, lastSyncedAt: null, everGranted: false,
}

export function createConnectionStore(source: StepSource, store: KeyValueStore | null = browserStore()) {
  const key = PREFIX + source
  return {
    read(): ConnectionRecord {
      try {
        const raw = store?.getItem(key)
        return raw ? sanitize(JSON.parse(raw)) : { ...EMPTY_RECORD }
      } catch {
        // Unreadable or blocked storage reads as "never connected" — the
        // safe direction: it can only cause an extra permission check.
        return { ...EMPTY_RECORD }
      }
    },
    write(record: ConnectionRecord): void {
      try { store?.setItem(key, JSON.stringify(record)) } catch { /* private mode, quota */ }
    },
    clear(): void {
      try { store?.removeItem(key) } catch { /* as above */ }
    },
  }
}

export type ConnectionStore = ReturnType<typeof createConnectionStore>

function sanitize(value: unknown): ConnectionRecord {
  const v = (value ?? {}) as Record<string, unknown>
  return {
    connected: v.connected === true,
    connectedAt: isIso(v.connectedAt) ? v.connectedAt : null,
    lastSyncedAt: isIso(v.lastSyncedAt) ? v.lastSyncedAt : null,
    everGranted: v.everGranted === true,
  }
}

function isIso(v: unknown): v is string {
  return typeof v === 'string' && !Number.isNaN(Date.parse(v))
}

function browserStore(): KeyValueStore | null {
  try {
    return typeof localStorage === 'undefined' ? null : localStorage
  } catch {
    return null
  }
}
