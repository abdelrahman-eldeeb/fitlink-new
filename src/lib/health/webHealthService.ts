import type { HealthService, HealthStatus, UnavailableReason } from './types.ts'
import { HealthError } from './types.ts'

/**
 * The health service where there is no health store: a browser (localhost
 * included), or a native shell that could not load the plugin.
 *
 * It exists so the rest of FitLink never has to ask "am I native?" — and it
 * does nothing except say, truthfully, that nothing is available. It returns
 * no step counts, grants no permission and records no sync time. Browsers have
 * no API for Apple Health or Health Connect; anything else here would be
 * invented.
 */
export function createUnavailableHealthService(
  platform: HealthService['platform'],
  reason: UnavailableReason,
): HealthService {
  const status: HealthStatus = { kind: 'unavailable', platform, reason }
  const refuse = async (): Promise<never> => {
    throw new HealthError('query_failed', `health data unavailable (${reason})`)
  }
  return {
    platform,
    source: null,
    canRevokePermission: false,
    isAvailable: async () => false,
    getConnectionStatus: async () => status,
    requestPermissions: async () => status,
    getTodaySteps: refuse,
    getStepsForDate: refuse,
    getStepsForDateRange: refuse,
    disconnect: async () => ({ permissionRevoked: false }),
    openHealthSettings: async () => false,
    installOrUpdateStore: async () => false,
  }
}

export const webHealthService: HealthService = createUnavailableHealthService('web', 'web')
