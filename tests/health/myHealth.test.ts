/**
 * My Health's screen states and number formats (phase_cg).
 *
 *   npm test
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'

import { clientHealthView, coachHealthView, sleepParts, strain, whole } from '../../src/lib/myHealth.ts'
import type { CoachHealthResponse, HealthSnapshot, MyHealthResponse } from '../../src/types/index.ts'

const snapshot = (stale = false): HealthSnapshot => ({
  provider: 'WHOOP', recoveryScore: 64, hrvRmssdMs: 52.4, restingHeartRate: 51, sleepDurationMs: 7.2 * 3_600_000,
  sleepPerformancePercent: 88, dayStrain: 11.36, strainDayOngoing: true, stale,
})
const res = (over: Partial<MyHealthResponse>): MyHealthResponse => ({
  provider: 'WHOOP', status: 'SYNCED', available: true, mock: false, shareWithCoaches: false, recentDays: [], ...over,
})

describe('client My Health states', () => {
  test('loading, then FitLink failing to answer', () => {
    assert.deepEqual(clientHealthView(null, true, false), { kind: 'loading' })
    assert.deepEqual(clientHealthView(null, false, true), { kind: 'error' })
  })

  test('disconnected, and a server without WHOOP', () => {
    assert.deepEqual(clientHealthView(res({ status: 'NOT_CONNECTED' }), false, false), { kind: 'notConnected' })
    assert.deepEqual(clientHealthView(res({ status: 'NOT_CONNECTED', available: false }), false, false),
      { kind: 'unavailable' })
  })

  test('populated, and stale data flagged', () => {
    assert.deepEqual(clientHealthView(res({ snapshot: snapshot() }), false, false),
      { kind: 'data', stale: false, problem: null })
    assert.deepEqual(clientHealthView(res({ snapshot: snapshot(true) }), false, false),
      { kind: 'data', stale: true, problem: null })
  })

  test('a reconnect or a WHOOP outage keeps stored data on screen, with the problem stated', () => {
    assert.deepEqual(clientHealthView(res({ status: 'TOKEN_EXPIRED', snapshot: snapshot() }), false, false),
      { kind: 'data', stale: false, problem: 'expired' })
    assert.deepEqual(clientHealthView(res({ status: 'API_ERROR', snapshot: snapshot() }), false, false),
      { kind: 'data', stale: false, problem: 'apiError' })
    assert.deepEqual(clientHealthView(res({ status: 'REVOKED' }), false, false),
      { kind: 'problem', problem: 'revoked' })
  })

  test('first import still running, and nothing recent', () => {
    assert.deepEqual(clientHealthView(res({ status: 'SYNCING' }), false, false), { kind: 'syncing' })
    assert.deepEqual(clientHealthView(res({ status: 'CONNECTED' }), false, false), { kind: 'syncing' })
    assert.deepEqual(clientHealthView(res({ status: 'NO_DATA' }), false, false), { kind: 'noData' })
  })

  test('a reload keeps showing the last answer instead of a skeleton', () => {
    assert.equal(clientHealthView(res({ snapshot: snapshot() }), true, false).kind, 'data')
  })
})

describe("coach's view", () => {
  const c = (over: Partial<CoachHealthResponse>): CoachHealthResponse => ({ status: 'AVAILABLE', ...over })
  test('the server refusing (404) is its own state, never the data', () => {
    assert.deepEqual(coachHealthView(null, false, true, false), { kind: 'notPermitted' })
  })
  test('not shared / not connected look the same; no data; data', () => {
    assert.deepEqual(coachHealthView(c({ status: 'NOT_AVAILABLE' }), false, false, false), { kind: 'notAvailable' })
    assert.deepEqual(coachHealthView(c({ status: 'NO_DATA' }), false, false, false), { kind: 'noData' })
    assert.deepEqual(coachHealthView(c({ snapshot: snapshot(true) }), false, false, false), { kind: 'data', stale: true })
  })
  test('loading and error', () => {
    assert.deepEqual(coachHealthView(null, true, false, false), { kind: 'loading' })
    assert.deepEqual(coachHealthView(null, false, false, true), { kind: 'error' })
  })
})

describe('numbers', () => {
  test('sleep reads as hours and minutes; strain one decimal; scores whole', () => {
    assert.deepEqual(sleepParts(7.2 * 3_600_000), { h: 7, m: 12 })
    assert.deepEqual(sleepParts(59.6 * 60_000), { h: 1, m: 0 })
    assert.equal(strain(11.36), '11.4')
    assert.equal(whole(52.4), '52')
  })
})
