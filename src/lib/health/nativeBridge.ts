/**
 * The contract between FitLink's JavaScript and its native health plugin.
 *
 * The iOS app registers the plugin natively (2026-10-02:
 * `ios/App/App/FitLinkHealthPlugin.swift`, via `FitLinkBridgeViewController`)
 * under the name {@link PLUGIN_NAME}; it implements exactly
 * {@link FitLinkHealthPlugin}. Android is not set up, so there the app reports
 * `native_module_missing`. The two adapters are the only callers; screens
 * never see this file.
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
 * runs, with `PluginHeaders` listing every plugin the app registered natively.
 * A native plugin is NOT on `Capacitor.Plugins` until JavaScript calls
 * `registerPlugin(name)` — checked in the simulator on 2026-10-02, where the
 * plain `Plugins` lookup found nothing although the plugin was installed. So
 * {@link getNativeHealthPlugin} registers it through the global (which
 * `@capacitor/core`, loaded by `lib/platform.ts`, puts there), only when the
 * header says the native side has it. Read off the global instead of importing
 * `@capacitor/core` so this folder still runs under `npm test` in plain Node.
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
  PluginHeaders?: { name: string }[]
  registerPlugin?: (name: string) => unknown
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
  if (!candidate && cap.PluginHeaders?.some(h => h.name === PLUGIN_NAME) && cap.registerPlugin) {
    // registerPlugin returns a proxy whose every property is a callable method,
    // so the typeof check below cannot tell it apart — the header check above
    // is what says the native side is really there.
    return cap.registerPlugin(PLUGIN_NAME) as FitLinkHealthPlugin
  }
  return candidate && typeof candidate.readDailySteps === 'function'
    ? (candidate as FitLinkHealthPlugin)
    : null
}
