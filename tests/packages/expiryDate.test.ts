/**
 * No package credit on the package's expiry date or later (owner rule
 * 2026-10-12), mirrored from the server's ClientPackage.coversSessionOn.
 *
 *   npm test
 */
import { test } from 'node:test'
import assert from 'node:assert/strict'

import { coversSessionDate } from '../../src/lib/packageDelivery.ts'

test('the day before the expiry date is the last covered day', () => {
  assert.equal(coversSessionDate('2026-10-19T00:00:00', '2026-10-18'), true)
  assert.equal(coversSessionDate('2026-10-19T00:00:00', '2026-10-19'), false)
  assert.equal(coversSessionDate('2026-10-19T00:00:00', '2026-10-26'), false)
})

test('an expiry later in the day still closes that whole date', () => {
  assert.equal(coversSessionDate('2026-10-19T18:00:00', '2026-10-19'), false)
})

test('no expiry covers any date', () => {
  assert.equal(coversSessionDate(null, '2030-01-01'), true)
  assert.equal(coversSessionDate(undefined, '2030-01-01'), true)
})
