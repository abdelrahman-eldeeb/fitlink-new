/**
 * The client's current position (src/lib/location.ts), driven by a fake
 * geolocation and clock: permission outcomes, refresh rules, no duplicate
 * requests, and movement producing a new search point.
 *
 *   npm test
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'

import {
  createLocationStore, isSettled, queryPoint, MAX_AGE_MS,
  type GeoLike, type PermissionsLike, type PermissionStatusLike,
} from '../../src/lib/location.ts'

type Reply = { ok: [number, number, number?] } | { fail: number }

/** A geolocation that answers only when the test says so. */
function fakeGeo() {
  const pending: Array<{ ok: (p: any) => void; fail: (e: any) => void; options: any }> = []
  const geo: GeoLike = {
    getCurrentPosition(ok, fail, options) { pending.push({ ok, fail, options }) },
  }
  function answer(reply: Reply) {
    const req = pending.shift()
    assert.ok(req, 'no request was out')
    if ('ok' in reply) {
      req.ok({ coords: { latitude: reply.ok[0], longitude: reply.ok[1], accuracy: reply.ok[2] ?? 30 }, timestamp: 0 })
    } else {
      req.fail({ code: reply.fail })
    }
  }
  return { geo, pending, answer }
}

function fakePermissions(initial: string) {
  const status: PermissionStatusLike = { state: initial, onchange: null }
  const permissions: PermissionsLike = { query: () => Promise.resolve(status) }
  return { status, permissions }
}

const tick = () => new Promise(r => setTimeout(r, 0))

function setup(opts: { permission?: string | null; geo?: boolean } = {}) {
  let now = 1_000_000
  const g = fakeGeo()
  const p = opts.permission === null ? null : fakePermissions(opts.permission ?? 'prompt')
  const store = createLocationStore({
    geolocation: opts.geo === false ? null : g.geo,
    permissions: p?.permissions ?? null,
    now: () => now,
  })
  return { store, ...g, perm: p, advance: (ms: number) => { now += ms } }
}

const SIDI_GABER: [number, number] = [31.21953, 29.94204]
const MONTAZA: [number, number] = [31.28497, 30.01502]

describe('client location', () => {
  test('permission granted: a position, rounded to ~100 m for the server', async () => {
    const { store, answer } = setup({ permission: 'granted' })
    store.refresh()
    await tick()
    assert.equal(store.getState().status, 'requesting')
    assert.equal(isSettled(store.getState()), false, 'granted: worth waiting for the fix')
    answer({ ok: SIDI_GABER })
    const s = store.getState()
    assert.equal(s.status, 'granted')
    assert.equal(s.position?.accuracy, 30)
    assert.deepEqual(queryPoint(s), { latitude: 31.22, longitude: 29.942 })
    assert.equal(isSettled(s), true)
  })

  test('permission denied: status denied, no position, never asked again on its own', async () => {
    const { store, answer, pending } = setup({ permission: 'prompt' })
    store.refresh()
    answer({ fail: 1 })
    assert.equal(store.getState().status, 'denied')
    assert.equal(queryPoint(store.getState()), null)
    assert.equal(isSettled(store.getState()), true, 'the page falls back, it does not hang')
    store.refresh()
    store.refresh()
    assert.equal(pending.length, 0, 'no re-prompt on later renders')
    // Only the client's own tap asks again.
    store.refresh({ force: true })
    assert.equal(pending.length, 1)
  })

  test('denied in browser settings: known up front, nothing requested', async () => {
    const { store } = setup({ permission: 'denied' })
    store.refresh()
    await tick()
    assert.equal(store.getState().status, 'denied')
    assert.equal(isSettled(store.getState()), true)
  })

  test('no geolocation at all: unavailable, and settled', () => {
    const { store } = setup({ geo: false, permission: null })
    store.refresh()
    assert.equal(store.getState().status, 'unavailable')
    assert.equal(isSettled(store.getState()), true)
  })

  test('timeout / no fix: error when nothing is held; an old fix survives a failed refresh', () => {
    const { store, answer, advance } = setup({ permission: null })
    store.refresh()
    answer({ fail: 3 })
    assert.equal(store.getState().status, 'error')
    assert.equal(isSettled(store.getState()), true)

    store.refresh({ force: true })
    answer({ ok: SIDI_GABER })
    advance(MAX_AGE_MS + 1)
    store.refresh()
    answer({ fail: 2 })
    assert.equal(store.getState().status, 'granted', 'a tunnel does not empty the page')
    assert.deepEqual(queryPoint(store.getState()), { latitude: 31.22, longitude: 29.942 })
  })

  test('an unanswered prompt does not hold the page: settled while requesting', async () => {
    const { store } = setup({ permission: 'prompt' })
    store.refresh()
    await tick()
    assert.equal(store.getState().status, 'requesting')
    assert.equal(isSettled(store.getState()), true)
  })

  test('while the permission is still being read the page waits', () => {
    const { store } = setup({ permission: 'granted' })
    assert.equal(store.getState().permission, 'checking')
    assert.equal(isSettled(store.getState()), false)
  })

  test('one request at a time; a fresh fix is reused, a stale one refreshed', () => {
    const { store, pending, answer, advance } = setup({ permission: null })
    store.refresh(); store.refresh(); store.refresh()
    assert.equal(pending.length, 1, 'renders do not stack requests')
    answer({ ok: SIDI_GABER })
    store.refresh()
    assert.equal(pending.length, 0, 'fresh fix reused')
    advance(MAX_AGE_MS - 1)
    store.refresh()
    assert.equal(pending.length, 0)
    advance(2)
    store.refresh()
    assert.equal(pending.length, 1, 'stale fix refreshed')
    assert.equal(pending[0].options.enableHighAccuracy, false, 'no battery-hungry GPS')
  })

  test('the client moves: the search point moves; jitter does not', () => {
    const { store, answer, advance } = setup({ permission: null })
    store.refresh()
    answer({ ok: SIDI_GABER })
    const first = queryPoint(store.getState())

    advance(MAX_AGE_MS + 1)
    store.refresh()
    answer({ ok: [SIDI_GABER[0] + 0.0001, SIDI_GABER[1] - 0.0001] }) // ~15 m of jitter
    assert.deepEqual(queryPoint(store.getState()), first, 'no refetch for standing still')

    advance(MAX_AGE_MS + 1)
    store.refresh()
    answer({ ok: MONTAZA })
    assert.deepEqual(queryPoint(store.getState()), { latitude: 31.285, longitude: 30.015 })
  })

  test('location turned on in settings later: picked up without a reload', async () => {
    const { store, perm, pending } = setup({ permission: 'denied' })
    store.refresh()
    await tick()
    assert.equal(store.getState().status, 'denied')
    perm!.status.state = 'granted'
    perm!.status.onchange!()
    assert.equal(pending.length, 1)
  })

  test('subscribers hear every change; unsubscribe stops it', () => {
    const { store, answer } = setup({ permission: null })
    let calls = 0
    const off = store.subscribe(() => { calls++ })
    store.refresh()
    answer({ ok: SIDI_GABER })
    assert.ok(calls >= 2)
    off()
    const before = calls
    store.refresh({ force: true })
    answer({ ok: MONTAZA })
    assert.equal(calls, before)
  })
})
