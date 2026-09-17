import type { HealthService } from './types.ts'
import type { FitLinkHealthPlugin } from './nativeBridge.ts'
import { createConnectionStore } from './connectionRecord.ts'
import { createNativeHealthService } from './nativeHealthService.ts'

/**
 * Apple Health, through HealthKit (`native/health/ios`).
 *
 * What is particular to Apple, and why the adapter looks the way it does:
 *
 * - **Read access cannot be confirmed.** HealthKit answers "has the sheet been
 *   shown", not "was reading allowed" — a refused app just sees no samples.
 *   So a connection here is always `accessUnverifiable`, and a day with no
 *   samples is shown as "nothing recorded", with a pointer to where access is
 *   changed, rather than as proof of zero steps. `denied` and `revoked` never
 *   occur on iPhone for the same reason.
 * - **No revoke, no settings link.** An app cannot withdraw its own HealthKit
 *   access, and there is no supported URL into Health's per-app sharing screen.
 *   Disconnect stops FitLink reading; the screen tells the user where the
 *   permission itself lives (Health app → Sharing → Apps → FitLink).
 * - **Totals are HKStatisticsCollectionQuery cumulative sums**, which merge an
 *   iPhone and an Apple Watch counting the same walk by source priority.
 *   Summing HKQuantitySamples would count that walk twice.
 * - **A locked iPhone refuses reads** (health data is encrypted at rest); the
 *   plugin reports `QUERY_FAILED` and the screen offers a retry.
 */
export function createAppleHealthService(plugin: FitLinkHealthPlugin): HealthService {
  return createNativeHealthService(
    { platform: 'ios', source: 'apple_health', canRevokePermission: false },
    { plugin, store: createConnectionStore('apple_health') },
  )
}
