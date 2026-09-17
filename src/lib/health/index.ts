import type { HealthService } from './types.ts'
import { getNativeRuntime } from './nativeBridge.ts'
import { createAppleHealthService } from './appleHealthService.ts'
import { createHealthConnectService } from './healthConnectService.ts'
import { createUnavailableHealthService, webHealthService } from './webHealthService.ts'

export type * from './types.ts'
export { HealthError } from './types.ts'
export { localDateKey, addDays, msUntilNextLocalDay } from './dates.ts'

let instance: HealthService | null = null

/**
 * The health service for wherever FitLink is running. The only place that
 * chooses between Apple Health, Health Connect and "none" — screens call this
 * and use the {@link HealthService} it returns.
 */
export function getHealthService(): HealthService {
  if (instance) return instance
  const runtime = getNativeRuntime()
  if (!runtime) instance = webHealthService
  else if (!runtime.plugin) instance = createUnavailableHealthService(runtime.platform, 'native_module_missing')
  else if (runtime.platform === 'ios') instance = createAppleHealthService(runtime.plugin)
  else instance = createHealthConnectService(runtime.plugin)
  return instance
}
