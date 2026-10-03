/**
 * Back's no-history fallback, checked against the real route table.
 *
 *   npm test
 *
 * The routes are read out of src/router/index.tsx, so a screen added there
 * without thinking about its parent still gets checked: its fallback has to be
 * a real screen in the same area, and never itself.
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

import { parentOf } from '../../src/lib/navigation.ts'

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..')
const routerSource = readFileSync(join(root, 'src/router/index.tsx'), 'utf8')

/** Every concrete route as a path pattern, e.g. /client/coach/:coachProfileId. */
function routes(): string[] {
  const out: string[] = []
  // Top-level: { path: '/login', ...
  for (const m of routerSource.matchAll(/\{\s*path:\s*'(\/[^']*)'/g)) out.push(m[1])
  // Children, attributed to the branch they sit under.
  const branches = [...routerSource.matchAll(/path:\s*'\/(client|coach|gym|admin)',[\s\S]*?children:\s*\[([\s\S]*?)\n\s{4}\],/g)]
  for (const b of branches) {
    for (const c of b[2].matchAll(/\{\s*path:\s*'([^'/][^']*)'/g)) {
      if (c[1] !== '*') out.push(`/${b[1]}/${c[1]}`)
    }
  }
  return [...new Set(out.filter(p => p !== '*'))]
}

/** A sample URL for a pattern: every :param becomes 7. */
const sample = (pattern: string) => pattern.replace(/:[A-Za-z]+/g, '7')

/** Whether a concrete URL (query ignored) matches one of the route patterns. */
function isRoute(url: string, all: string[]): boolean {
  const path = url.split('?')[0]
  return all.some(p => new RegExp(`^${p.replace(/:[A-Za-z]+/g, '[^/]+')}$`).test(path))
}

const TAB_ROOTS = new Set([
  '/client/home', '/client/explore', '/client/bookings', '/client/profile',
  '/coach/home', '/coach/availability', '/coach/bookings', '/coach/clients', '/coach/hiring', '/coach/profile',
  '/gym/home', '/gym/coaches', '/gym/classes', '/gym/memberships', '/gym/profile',
  '/admin/dashboard', '/admin/users', '/admin/documents', '/admin/coaches', '/admin/gyms', '/admin/disputes', '/admin/qr-codes',
])

describe('parentOf', () => {
  const all = routes()

  test('the route table was actually read', () => {
    assert.ok(all.length >= 85, `only ${all.length} routes found`)
    for (const p of ['/login', '/client/coach/:coachProfileId/book', '/coach/bookings/:bookingId/plan', '/gym/tour', '/admin/gym-tours']) {
      assert.ok(all.includes(p), `missing ${p}`)
    }
  })

  test('every sub-page falls back to a real screen in its own area, never itself', () => {
    for (const pattern of all) {
      if (pattern === '/' || pattern === '/welcome' || TAB_ROOTS.has(pattern)) continue
      const url = sample(pattern)
      const parent = parentOf(url)
      assert.notEqual(parent, url, `${pattern} falls back to itself`)
      assert.ok(isRoute(parent, all), `${pattern} → ${parent}, which is not a route`)
      const area = /^\/(client|coach|gym|admin)\//.exec(url)?.[1]
      if (area) assert.ok(parent.startsWith(`/${area}/`), `${pattern} → ${parent} leaves the ${area} area`)
    }
  })

  test('detail pages return to the list or screen that opens them', () => {
    assert.equal(parentOf('/client/coach/12'), '/client/explore')
    assert.equal(parentOf('/client/coach/12/book'), '/client/coach/12')
    assert.equal(parentOf('/client/package-pay/12/3'), '/client/coach/12')
    assert.equal(parentOf('/client/gym/4/tour'), '/client/gym/4')
    assert.equal(parentOf('/client/perks'), '/client/referrals')
    assert.equal(parentOf('/client/passes'), '/client/home')
    assert.equal(parentOf('/client/diet'), '/client/health')
    assert.equal(parentOf('/client/tokens'), '/client/wallet')
    assert.equal(parentOf('/client/credit'), '/client/wallet')
    assert.equal(parentOf('/client/referrals'), '/client/wallet')
    assert.equal(parentOf('/client/messages'), '/client/packages')
    assert.equal(parentOf('/client/wallet'), '/client/profile')
    assert.equal(parentOf('/coach/clients/9/profile'), '/coach/clients')
    assert.equal(parentOf('/coach/bookings/9/plan'), '/coach/bookings')
    assert.equal(parentOf('/coach/earnings'), '/coach/home')
    assert.equal(parentOf('/coach/packages'), '/coach/availability')
    assert.equal(parentOf('/gym/coaches/5/bookings'), '/gym/coaches/5')
    assert.equal(parentOf('/gym/revenue'), '/gym/home')
    assert.equal(parentOf('/gym/tour'), '/gym/profile')
    assert.equal(parentOf('/admin/appeals'), '/admin/dashboard')
  })

  test('sign-in screens lead back toward Welcome, and nothing leads to sign-out', () => {
    assert.equal(parentOf('/login'), '/welcome')
    assert.equal(parentOf('/register/coach'), '/welcome')
    assert.equal(parentOf('/forgot-password'), '/login')
    for (const pattern of all) assert.ok(!/logout|sign-?out/.test(parentOf(sample(pattern))))
  })

  test('unknown paths fall back to their area home, trailing slashes ignored', () => {
    assert.equal(parentOf('/coach/nope/deeper'), '/coach/home')
    assert.equal(parentOf('/admin/'), '/admin/dashboard')
    assert.equal(parentOf('/gym/revenue/'), '/gym/home')
    assert.equal(parentOf('/somewhere'), '/welcome')
  })
})
