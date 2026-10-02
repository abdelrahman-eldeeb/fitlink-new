/**
 * Explore leaderboards: every entry opens the existing public profile.
 *
 *   npm test
 *
 * Checked against the real route table, so renaming a profile route without
 * updating the leaderboard fails here rather than in a client's hands.
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

import { leaderboardProfilePath, podiumFor } from '../../src/lib/leaderboard.ts'

const root = join(dirname(fileURLToPath(import.meta.url)), '..', '..')
const routerSource = readFileSync(join(root, 'src/router/index.tsx'), 'utf8')
const exploreSource = readFileSync(join(root, 'src/pages/client/Explore.tsx'), 'utf8')

/** The client branch's child route patterns, e.g. coach/:coachProfileId. */
function clientRoutes(): string[] {
  const branch = routerSource.match(/path:\s*'\/client',[\s\S]*?children:\s*\[([\s\S]*?)\n\s{4}\],/)
  assert.ok(branch, 'client branch not found in the router')
  return [...branch[1].matchAll(/\{\s*path:\s*'([^'/][^']*)'/g)].map(m => `/client/${m[1]}`)
}

function matches(pattern: string, path: string): boolean {
  const re = new RegExp('^' + pattern.replace(/:[^/]+/g, '[^/]+') + '$')
  return re.test(path)
}

describe('leaderboard profile links', () => {
  test('a coach entry opens /client/coach/:id — the route Explore’s coach cards use', () => {
    const path = leaderboardProfilePath('coaches', 42)
    assert.equal(path, '/client/coach/42')
    assert.ok(clientRoutes().some(r => r === '/client/coach/:coachProfileId' && matches(r, path)))
    assert.ok(exploreSource.includes('navigate(`/client/coach/${c.id}`)'), 'Explore coach cards moved')
  })

  test('a gym entry opens /client/gym/:id — the route Explore’s gym cards use', () => {
    const path = leaderboardProfilePath('gyms', 7)
    assert.equal(path, '/client/gym/7')
    assert.ok(clientRoutes().some(r => r === '/client/gym/:gymId' && matches(r, path)))
    assert.ok(exploreSource.includes('navigate(`/client/gym/${g.id}`)'), 'Explore gym cards moved')
  })
})

describe('podium', () => {
  test('medals for #1–#3 only', () => {
    assert.deepEqual([1, 2, 3, 4, 10].map(podiumFor), ['gold', 'silver', 'bronze', null, null])
  })
})
