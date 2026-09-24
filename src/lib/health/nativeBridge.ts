/**
 * The contract between FitLink's JavaScript and its native health plugin.
 *
 * FitLink's iOS shell exists (Capacitor, `ios/`, 2026-09-22) but does not
 * include this plugin yet, so the app reports `native_module_missing`. When
 * the plugin in `native/health/ios` is added it registers under the name
 * {@link PLUGIN_NAME} and implements exactly {@link FitLinkHealthPlugin}. The
 * two adapters are the only callers; screens never see this file.
 *
 * <h2>Why a FitLink plugin rather than a community one</h2>
 * The contract is four reads and three navigations, each defined by what
 * FitLink needs rather than by a third-party API that may be renamed. The
 * native code is ~200 lines per platform, uses the platforms' own aggregation
 * (HKStatisticsCollectionQuery / Health Connect aggregateGroupByPeriod), and
 * asks for step count and nothing else.
 *
 * <h2>Finding the plugin</h2>
 * Capacitor's native runtime injects `window.Capacitor` before any page script
 * runs. It is read here instead of importing `@capacitor/core` (now installed)
 * so this folder still runs under `npm test` in plain Node. Switching the body
 * of {@link getNativeHealthPlugin} to
 * `registerPlugin<FitLinkHealthPlugin>(PLUGIN_NAME)` stays an option — see
 * `native/health/README.md`. Neither path has been exercised on a device.
 */

export const PLUGIN_NAME = 'FitLinkHealth'

/** What the device can offer, before anyone is asked anything. */
export type NativeAvailability =
  | 'available'
  | 'unsupported_device'
  | 'not_installed'
  | 'update_required'
  | 'unsupported_os'

/**
 * What the OS says about FitLink's step permission.
 *
 * `requested` exists for HealthKit alone. Apple does not tell an app whether
 * read access was granted — a denied app simply sees no samples — so after the
 * sheet has been shown once the only honest answer is "asked". Health Connect
 * reports `granted` / `denied` truthfully and never uses `requested`.
 */
export type NativeAuthorization = 'granted' | 'denied' | 'not_determined' | 'requested'

export interface NativeDay {
  date: string
  /** null when the store holds no step samples for the day. */
  steps: number | null
}

export interface FitLinkHealthPlugin {
  getAvailability(): Promise<{ availability: NativeAvailability }>
  getAuthorization(): Promise<{ authorization: NativeAuthorization }>
  /** Shows the system sheet for READ step count only. */
  requestAuthorization(): Promise<{ authorization: NativeAuthorization }>
  /**
   * One entry per local calendar day from `start` to `end` inclusive, cut in
   * `timeZone`. Totals come from the platform's aggregation, which removes
   * overlap between sources (phone + watch) — never a sum of raw samples.
   * Rejects with code `QUERY_FAILED` when the store refuses (locked iPhone).
   */
  readDailySteps(opts: { start: string; end: string; timeZone: string }): Promise<{ days: NativeDay[] }>
  /** Health Connect: revokes all of FitLink's permissions. HealthKit: `false`. */
  revokeAuthorization(): Promise<{ revoked: boolean }>
  /** Health Connect's permission screen for FitLink. HealthKit: `false`. */
  openHealthSettings(): Promise<{ opened: boolean }>
  /** Health Connect's Play Store listing. HealthKit: `false`. */
  openStoreListing(): Promise<{ opened: boolean }>
}

interface CapacitorGlobal {
  isNativePlatform?: () => boolean
  getPlatform?: () => string
  Plugins?: Record<string, unknown>
}

export interface NativeRuntime {
  platform: 'ios' | 'android'
  /** null when the shell was built without the health plugin. */
  plugin: FitLinkHealthPlugin | null
}

/** The native runtime FitLink is inside, or null in a plain browser. */
export function getNativeRuntime(): NativeRuntime | null {
  const cap = (globalThis as { Capacitor?: CapacitorGlobal }).Capacitor
  if (!cap?.isNativePlatform?.()) return null
  const platform = cap.getPlatform?.()
  if (platform !== 'ios' && platform !== 'android') return null
  return { platform, plugin: getNativeHealthPlugin(cap) }
}

function getNativeHealthPlugin(cap: CapacitorGlobal): FitLinkHealthPlugin | null {
  const candidate = cap.Plugins?.[PLUGIN_NAME] as Partial<FitLinkHealthPlugin> | undefined
  return candidate && typeof candidate.readDailySteps === 'function'
    ? (candidate as FitLinkHealthPlugin)
    : null
}
