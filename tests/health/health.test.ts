/**
 * The health layer's logic, run with Node's own test runner (no dependency):
 *
 *   npm test
 *
 * The plugin here is a test double standing in for the native side — it is how
 * the adapters' state handling is checked without a phone. Nothing in it ships.
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'

import {
  addDays, daysBetween, enumerateDays, isLocalDateKey, localDateKey, msUntilNextLocalDay, MAX_RANGE_DAYS,
} from '../../src/lib/health/dates.ts'
import { normalizeDays, recordAfterRequest, resolveStatus, parseAuthorization } from '../../src/lib/health/status.ts'
import { createConnectionStore, EMPTY_RECORD, type KeyValueStore } from '../../src/lib/health/connectionRecord.ts'
import { createNativeHealthService } from '../../src/lib/health/nativeHealthService.ts'
import { webHealthService, createUnavailableHealthService } from '../../src/lib/health/webHealthService.ts'
import { HealthError } from '../../src/lib/health/types.ts'
import { getNativeRuntime } from '../../src/lib/health/nativeBridge.ts'
import type { FitLinkHealthPlugin, NativeAuthorization, NativeAvailability, NativeDay } from '../../src/lib/health/nativeBridge.ts'

// ── dates ──────────────────────────────────────────────────────────────────

describe('local calendar days', () => {
  test('a key comes from the local wall clock, not UTC', () => {
    // 00:30 local on 1 March — whatever zone the test runs in.
    assert.equal(localDateKey(new Date(2026, 2, 1, 0, 30)), '2026-03-01')
    assert.equal(localDateKey(new Date(2026, 2, 1, 23, 59)), '2026-03-01')
  })

  test('calendar arithmetic crosses months, years and leap days', () => {
    assert.equal(addDays('2026-02-28', 1), '2026-03-01')
    assert.equal(addDays('2028-02-28', 1), '2028-02-29')
    assert.equal(addDays('2026-12-31', 1), '2027-01-01')
    assert.equal(addDays('2026-01-01', -1), '2025-12-31')
  })

  test('DST days are still one calendar day each', () => {
    // Egypt: 24 Apr 2026 00:00 → 01:00; US: 8 Mar 2026. Keys ignore the clock.
    assert.deepEqual(enumerateDays('2026-04-23', '2026-04-25'), ['2026-04-23', '2026-04-24', '2026-04-25'])
    assert.deepEqual(enumerateDays('2026-03-07', '2026-03-09'), ['2026-03-07', '2026-03-08', '2026-03-09'])
    assert.equal(daysBetween('2026-03-01', '2026-11-30'), 274)
  })

  test('rejects impossible dates and bad ranges', () => {
    assert.equal(isLocalDateKey('2026-02-30'), false)
    assert.equal(isLocalDateKey('2026-2-3'), false)
    assert.equal(isLocalDateKey(undefined), false)
    assert.throws(() => enumerateDays('2026-03-02', '2026-03-01'), RangeError)
    assert.throws(() => enumerateDays('2026-01-01', addDays('2026-01-01', MAX_RANGE_DAYS)), RangeError)
  })

  test('next local midnight is in the future and at most a day and an hour away', () => {
    const ms = msUntilNextLocalDay(new Date(2026, 5, 10, 23, 59, 59, 500))
    assert.ok(ms >= 1_000 && ms <= 25 * 3600_000)
  })
})

// ── status ─────────────────────────────────────────────────────────────────

const connected = { ...EMPTY_RECORD, connected: true, connectedAt: '2026-09-17T08:00:00.000Z' }

describe('resolveStatus', () => {
  const base = { platform: 'android' as const, source: 'health_connect' as const }

  test('no store means unavailable, whatever FitLink remembers', () => {
    for (const availability of ['not_installed', 'update_required', 'unsupported_os', 'unsupported_device'] as const) {
      const s = resolveStatus({ ...base, availability, authorization: null, record: connected })
      assert.deepEqual(s, { kind: 'unavailable', platform: 'android', reason: availability })
    }
  })

  test('a leftover OS grant is not a connection', () => {
    const s = resolveStatus({ ...base, availability: 'available', authorization: 'granted', record: EMPTY_RECORD })
    assert.equal(s.kind, 'not_connected')
  })

  test('granted, denied, revoked and never-asked are told apart', () => {
    const at = (authorization: NativeAuthorization, everGranted = false) =>
      resolveStatus({ ...base, availability: 'available', authorization, record: { ...connected, everGranted } }).kind
    assert.equal(at('granted'), 'connected')
    assert.equal(at('denied'), 'denied')
    assert.equal(at('denied', true), 'revoked')
    assert.equal(at('not_determined'), 'permission_required')
  })

  test('HealthKit "requested" connects, flagged as unverifiable', () => {
    const s = resolveStatus({
      platform: 'ios', source: 'apple_health', availability: 'available', authorization: 'requested', record: connected,
    })
    assert.equal(s.kind, 'connected')
    assert.equal(s.kind === 'connected' && s.accessUnverifiable, true)
  })

  test('"requested" from Health Connect is refused as a bad response', () => {
    assert.throws(() => parseAuthorization({ authorization: 'requested' }, 'android'), HealthError)
    assert.equal(parseAuthorization({ authorization: 'requested' }, 'ios'), 'requested')
    assert.throws(() => parseAuthorization({}, 'ios'), HealthError)
  })

  test('a request keeps the first connection time and remembers a grant', () => {
    const now = new Date('2026-09-18T10:00:00Z')
    const first = recordAfterRequest(EMPTY_RECORD, 'granted', now)
    assert.deepEqual(first, { connected: true, connectedAt: now.toISOString(), lastSyncedAt: null, everGranted: true })
    const later = recordAfterRequest(first, 'denied', new Date('2026-09-19T10:00:00Z'))
    assert.equal(later.connectedAt, now.toISOString())
    assert.equal(later.everGranted, true)
  })
})

// ── normalizing native days ────────────────────────────────────────────────

describe('normalizeDays', () => {
  const at = new Date('2026-09-17T12:00:00Z')
  const norm = (days: unknown, start = '2026-09-16', end = '2026-09-17') =>
    normalizeDays(days, start, end, 'apple_health', at)

  test('orders by date, rounds, and separates "no samples" from zero', () => {
    const out = norm([{ date: '2026-09-17', steps: 0 }, { date: '2026-09-16', steps: 8420.6 }])
    assert.deepEqual(out.map(d => [d.date, d.steps, d.recorded]), [['2026-09-16', 8421, true], ['2026-09-17', 0, true]])
    const none = norm([{ date: '2026-09-16', steps: null }, { date: '2026-09-17', steps: null }])
    assert.deepEqual(none.map(d => [d.steps, d.recorded]), [[0, false], [0, false]])
    assert.ok(out.every(d => d.syncedAt === at.toISOString() && d.source === 'apple_health'))
  })

  test('never lets NaN, Infinity, negatives or wrong days through', () => {
    const bad: unknown[] = [
      undefined,
      [{ date: '2026-09-16', steps: NaN }, { date: '2026-09-17', steps: 1 }],
      [{ date: '2026-09-16', steps: Infinity }, { date: '2026-09-17', steps: 1 }],
      [{ date: '2026-09-16', steps: -5 }, { date: '2026-09-17', steps: 1 }],
      [{ date: '2026-09-16', steps: '12' }, { date: '2026-09-17', steps: 1 }],
      [{ date: '2026-09-16', steps: 1 }],
      [{ date: '2026-09-16', steps: 1 }, { date: '2026-09-16', steps: 1 }],
      [{ date: '2026-09-15', steps: 1 }, { date: '2026-09-17', steps: 1 }],
    ]
    for (const days of bad) assert.throws(() => norm(days), HealthError)
  })
})

// ── the native adapter, against a stand-in plugin ─────────────────────────

function memoryStore(): KeyValueStore {
  const m = new Map<string, string>()
  return { getItem: k => m.get(k) ?? null, setItem: (k, v) => void m.set(k, v), removeItem: k => void m.delete(k) }
}

function fakePlugin(opts: {
  availability?: NativeAvailability
  authorization?: NativeAuthorization
  afterRequest?: NativeAuthorization
  days?: (start: string, end: string) => NativeDay[]
  readError?: unknown
}) {
  const calls: string[] = []
  let auth = opts.authorization ?? 'not_determined'
  const plugin: FitLinkHealthPlugin = {
    getAvailability: async () => ({ availability: opts.availability ?? 'available' }),
    getAuthorization: async () => ({ authorization: auth }),
    requestAuthorization: async () => { calls.push('request'); auth = opts.afterRequest ?? auth; return { authorization: auth } },
    readDailySteps: async ({ start, end, timeZone }) => {
      calls.push(`read ${start}..${end} ${timeZone}`)
      if (opts.readError) throw opts.readError
      return { days: opts.days ? opts.days(start, end) : enumerateDays(start, end).map(date => ({ date, steps: null })) }
    },
    revokeAuthorization: async () => { calls.push('revoke'); auth = 'denied'; return { revoked: true } },
    openHealthSettings: async () => ({ opened: true }),
    openStoreListing: async () => ({ opened: true }),
  }
  return { plugin, calls, setAuth: (a: NativeAuthorization) => { auth = a } }
}

function service(p: FitLinkHealthPlugin, platform: 'ios' | 'android' = 'android', clock = '2026-09-17T21:30:00Z') {
  const store = createConnectionStore(platform === 'ios' ? 'apple_health' : 'health_connect', memoryStore())
  return {
    store,
    svc: createNativeHealthService(
      { platform, source: platform === 'ios' ? 'apple_health' : 'health_connect', canRevokePermission: platform === 'android' },
      { plugin: p, store, now: () => new Date(clock), timeZone: () => 'Africa/Cairo' },
    ),
  }
}

describe('native health service', () => {
  test('connect → read today → disconnect (Health Connect)', async () => {
    const f = fakePlugin({ afterRequest: 'granted', days: (s) => [{ date: s, steps: 8421 }] })
    const { svc, store } = service(f.plugin)

    assert.equal((await svc.getConnectionStatus()).kind, 'not_connected')
    await assert.rejects(svc.getTodaySteps(), HealthError)   // no reading before connecting
    assert.equal((await svc.requestPermissions()).kind, 'connected')

    const today = await svc.getTodaySteps()
    const expectedKey = localDateKey(new Date('2026-09-17T21:30:00Z'))
    assert.deepEqual([today.date, today.steps, today.recorded, today.source], [expectedKey, 8421, true, 'health_connect'])
    assert.ok(f.calls.includes(`read ${expectedKey}..${expectedKey} Africa/Cairo`))
    assert.equal(store.read().lastSyncedAt, '2026-09-17T21:30:00.000Z')

    const res = await svc.disconnect({ revokePermission: true })
    assert.equal(res.permissionRevoked, true)
    assert.equal((await svc.getConnectionStatus()).kind, 'not_connected')
    assert.equal(store.read().lastSyncedAt, null)
  })

  test('a denial is not asked again', async () => {
    const f = fakePlugin({ afterRequest: 'denied' })
    const { svc } = service(f.plugin)
    assert.equal((await svc.requestPermissions()).kind, 'denied')
    assert.equal((await svc.requestPermissions()).kind, 'denied')
    assert.equal(f.calls.filter(c => c === 'request').length, 1)
  })

  test('a grant switched off in settings reads as revoked, and reading stops', async () => {
    const f = fakePlugin({ afterRequest: 'granted' })
    const { svc } = service(f.plugin)
    await svc.requestPermissions()
    f.setAuth('denied')
    assert.equal((await svc.getConnectionStatus()).kind, 'revoked')
    await assert.rejects(svc.getTodaySteps(), (e: HealthError) => e.code === 'query_failed')
  })

  test('iPhone: disconnect cannot revoke, and a day with no samples is not a measured zero', async () => {
    const f = fakePlugin({ afterRequest: 'requested' })
    const { svc } = service(f.plugin, 'ios')
    const s = await svc.requestPermissions()
    assert.equal(s.kind === 'connected' && s.accessUnverifiable, true)
    const today = await svc.getTodaySteps()
    assert.deepEqual([today.steps, today.recorded], [0, false])
    assert.equal((await svc.disconnect({ revokePermission: true })).permissionRevoked, false)
    assert.ok(!f.calls.includes('revoke'))
  })

  test('a range comes back one day each, oldest first', async () => {
    const f = fakePlugin({
      afterRequest: 'granted',
      days: (s, e) => enumerateDays(s, e).reverse().map((date, i) => ({ date, steps: i * 100 })),
    })
    const { svc } = service(f.plugin)
    await svc.requestPermissions()
    const week = await svc.getStepsForDateRange('2026-09-11', '2026-09-17')
    assert.deepEqual(week.map(d => d.date), enumerateDays('2026-09-11', '2026-09-17'))
    assert.equal(week[6].steps, 0)
  })

  test('store failures surface as typed errors and do not move the sync time', async () => {
    const f = fakePlugin({ afterRequest: 'granted', readError: { code: 'QUERY_FAILED', message: 'Protected health data is inaccessible' } })
    const { svc, store } = service(f.plugin)
    await svc.requestPermissions()
    await assert.rejects(svc.getTodaySteps(), (e: HealthError) => e.code === 'query_failed')
    assert.equal(store.read().lastSyncedAt, null)
  })

  test('an unavailable store is reported, never asked', async () => {
    const f = fakePlugin({ availability: 'not_installed' })
    const { svc } = service(f.plugin)
    assert.deepEqual(await svc.requestPermissions(), { kind: 'unavailable', platform: 'android', reason: 'not_installed' })
    assert.equal(f.calls.length, 0)
  })

  test('a corrupt stored record reads as not connected', async () => {
    const kv = memoryStore()
    kv.setItem('fitlink.health.connection.v1.health_connect', '{not json')
    assert.deepEqual(createConnectionStore('health_connect', kv).read(), EMPTY_RECORD)
  })
})

describe('web', () => {
  test('is unavailable and yields no data, permission or sync time', async () => {
    assert.equal(await webHealthService.isAvailable(), false)
    assert.deepEqual(await webHealthService.getConnectionStatus(), { kind: 'unavailable', platform: 'web', reason: 'web' })
    assert.deepEqual(await webHealthService.requestPermissions(), { kind: 'unavailable', platform: 'web', reason: 'web' })
    await assert.rejects(webHealthService.getTodaySteps(), HealthError)
    await assert.rejects(webHealthService.getStepsForDateRange('2026-09-01', '2026-09-02'), HealthError)
    assert.equal(webHealthService.source, null)
  })

  test('a native shell without the plugin says so', async () => {
    const svc = createUnavailableHealthService('ios', 'native_module_missing')
    assert.deepEqual(await svc.getConnectionStatus(), { kind: 'unavailable', platform: 'ios', reason: 'native_module_missing' })
  })
})

describe('finding the native plugin', () => {
  const g = globalThis as { Capacitor?: unknown }
  function withCapacitor(cap: unknown, fn: () => void) {
    const before = g.Capacitor
    g.Capacitor = cap
    try { fn() } finally { g.Capacitor = before }
  }
  const ios = { isNativePlatform: () => true, getPlatform: () => 'ios' }

  // What the simulator showed on 2026-10-02: a natively registered plugin is
  // only in PluginHeaders until JavaScript registers it.
  test('a plugin known only from the native headers is registered through Capacitor', () => {
    const proxy = { readDailySteps: () => Promise.resolve({ days: [] }) }
    const asked: string[] = []
    withCapacitor({ ...ios, Plugins: {}, PluginHeaders: [{ name: 'FitLinkHealth' }],
      registerPlugin: (name: string) => { asked.push(name); return proxy } }, () => {
      assert.equal(getNativeRuntime()?.plugin, proxy)
      assert.deepEqual(asked, ['FitLinkHealth'])
    })
  })

  test('an app built without the plugin reports none, and registers nothing', () => {
    let registered = false
    withCapacitor({ ...ios, Plugins: {}, PluginHeaders: [{ name: 'StatusBar' }],
      registerPlugin: () => { registered = true; return {} } }, () => {
      assert.equal(getNativeRuntime()?.plugin, null)
      assert.equal(registered, false)
    })
  })

  test('a plain browser is not a native runtime', () => {
    withCapacitor(undefined, () => assert.equal(getNativeRuntime(), null))
  })
})
