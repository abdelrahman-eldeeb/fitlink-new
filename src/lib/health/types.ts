/**
 * FitLink's health layer — the shapes every screen sees.
 *
 * Nothing in here knows about HealthKit, Health Connect or a browser. A screen
 * asks a {@link HealthService} for steps and gets {@link StepData}; which phone
 * store answered, or that none could, is carried in `source` and in the
 * {@link HealthStatus} — never in the shape of the data.
 *
 * Steps are the only metric today. A second one (say, active energy) is a new
 * `HealthMetric` member, a new read on the service and a new native query; the
 * status machine, the connection record and the screens around them do not
 * change, because none of them are about steps specifically.
 */

/** Where a step count came from. Stored and compared as these strings. */
export type StepSource = 'apple_health' | 'health_connect'

/** The metrics FitLink asks a phone's health store for. Minimum by design:
 *  every entry here is a permission prompt the user has to agree to. */
export type HealthMetric = 'steps'

export type HealthPlatform = 'ios' | 'android' | 'web'

/** A calendar day in the user's own time zone, `YYYY-MM-DD`. Never a UTC day. */
export type LocalDateKey = string

/** One local calendar day's steps, as FitLink uses them. */
export interface StepData {
  date: LocalDateKey
  /** A whole, non-negative number. 0 when nothing was recorded. */
  steps: number
  /** False when the store had no samples at all for the day — which is not the
   *  same as a day of 0 steps having been measured, and on iPhone can also mean
   *  read access was never allowed (HealthKit will not say which). */
  recorded: boolean
  source: StepSource
  /** When FitLink read this from the store (ISO-8601), not when it was walked. */
  syncedAt: string
}

/** Why there is no health store to talk to. */
export type UnavailableReason =
  /** A normal browser, localhost included. The only reason on web. */
  | 'web'
  /** Native app, but the device cannot hold health data (e.g. iPad without Health). */
  | 'unsupported_device'
  /** Native app built without FitLink's health plugin. A packaging mistake. */
  | 'native_module_missing'
  /** Android: Health Connect is not installed (Android 13 and older). */
  | 'not_installed'
  /** Android: Health Connect is installed but too old. */
  | 'update_required'
  /** Android below Health Connect's minimum, or an OS the plugin does not know. */
  | 'unsupported_os'

export type HealthStatus =
  | { kind: 'unavailable'; platform: HealthPlatform; reason: UnavailableReason }
  /** Never connected on this device, or disconnected in FitLink. */
  | { kind: 'not_connected'; platform: HealthPlatform; source: StepSource }
  /** Connected in FitLink, but this install has never been asked — after a
   *  reinstall, or when the store's data was wiped. Asking again is fine. */
  | { kind: 'permission_required'; platform: HealthPlatform; source: StepSource }
  | { kind: 'connected'; platform: HealthPlatform; source: StepSource; connectedAt: string; lastSyncedAt: string | null
      /** iPhone only: HealthKit hides whether read access was granted, so a
       *  connection there is "asked", never provably "allowed". */
      accessUnverifiable: boolean }
  /** The user was asked and said no. FitLink does not ask again by itself:
   *  the way back is the phone's own health settings. */
  | { kind: 'denied'; platform: HealthPlatform; source: StepSource }
  /** Was allowed, and has since been switched off in the phone's settings. */
  | { kind: 'revoked'; platform: HealthPlatform; source: StepSource }
  | { kind: 'error'; platform: HealthPlatform; source: StepSource | null; code: HealthErrorCode }

export type HealthErrorCode =
  /** The store refused the read (iPhone locked, store busy). Worth retrying. */
  | 'query_failed'
  /** The plugin answered with something FitLink cannot trust. */
  | 'bad_response'
  | 'unknown'

export class HealthError extends Error {
  // A plain field, not a constructor parameter property: this folder runs under
  // Node's type stripping for its tests, which only accepts erasable syntax.
  readonly code: HealthErrorCode
  constructor(code: HealthErrorCode, message?: string) {
    super(message ?? code)
    this.code = code
  }
}

export interface DisconnectResult {
  /** Whether the operating system's permission was withdrawn too. Only
   *  Health Connect offers that to apps; HealthKit never does. */
  permissionRevoked: boolean
}

/**
 * The one interface screens use. Every method resolves — a status or data — or
 * rejects with {@link HealthError}; none returns undefined, NaN or a guess.
 */
export interface HealthService {
  readonly platform: HealthPlatform
  /** The store this service reads, or null where there is none (web). */
  readonly source: StepSource | null
  /** Whether a store exists here at all. Cheap; asks nothing of the user. */
  isAvailable(): Promise<boolean>
  getConnectionStatus(): Promise<HealthStatus>
  /** Shows the system permission sheet for steps (only) and records the
   *  connection. Does not re-prompt after a denial — see {@link openHealthSettings}. */
  requestPermissions(): Promise<HealthStatus>
  getTodaySteps(): Promise<StepData>
  getStepsForDate(date: LocalDateKey): Promise<StepData>
  /** Inclusive at both ends, oldest first, one entry per day. */
  getStepsForDateRange(start: LocalDateKey, end: LocalDateKey): Promise<StepData[]>
  /** Stops FitLink reading. `revokePermission` asks the OS to withdraw access
   *  too, where the platform allows an app to (Health Connect only). */
  disconnect(opts?: { revokePermission?: boolean }): Promise<DisconnectResult>
  /** Whether {@link disconnect} can withdraw the OS permission here. */
  readonly canRevokePermission: boolean
  /** Opens the place the user changes FitLink's health access. False when the
   *  platform has no such link (iPhone: Health app → Sharing → Apps). */
  openHealthSettings(): Promise<boolean>
  /** Android when Health Connect is missing or outdated: opens its store page. */
  installOrUpdateStore(): Promise<boolean>
}
