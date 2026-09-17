import type { HealthService } from './types.ts'
import type { FitLinkHealthPlugin } from './nativeBridge.ts'
import { createConnectionStore } from './connectionRecord.ts'
import { createNativeHealthService } from './nativeHealthService.ts'

/**
 * Android Health Connect (`native/health/android`).
 *
 * What is particular to Health Connect:
 *
 * - **Permission is reported truthfully**, so `denied` and `revoked` are real
 *   states here: denied = asked and refused; revoked = once granted (FitLink
 *   recorded it) and now switched off in Health Connect.
 * - **Availability has three outcomes.** Android 14+ ships Health Connect in the
 *   OS; Android 9–13 need the Play Store app, which may be missing
 *   (`not_installed`) or too old (`update_required`) — both offer the store
 *   page. Below Android 9 it does not exist (`unsupported_os`).
 * - **An app can revoke its own access** (`revokeAllPermissions`), so
 *   Disconnect can offer that as a separate, explicit choice.
 * - **Totals come from `aggregateGroupByPeriod` over `StepsRecord.COUNT_TOTAL`**,
 *   which de-duplicates between apps writing the same steps by the user's data
 *   source priority. Reading StepsRecords and adding them would not.
 * - **History is limited by the platform**: without READ_HEALTH_DATA_HISTORY
 *   (not requested — steps only), Health Connect serves 30 days before the
 *   first grant. Older days come back as "nothing recorded".
 */
export function createHealthConnectService(plugin: FitLinkHealthPlugin): HealthService {
  return createNativeHealthService(
    { platform: 'android', source: 'health_connect', canRevokePermission: true },
    { plugin, store: createConnectionStore('health_connect') },
  )
}
