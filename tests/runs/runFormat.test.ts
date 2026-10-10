/**
 * My Runs' number formatting and route decoding (phase_cf).
 *
 *   npm test
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'

import { km, duration, pace, kmh, decodePolyline } from '../../src/lib/runFormat.ts'

describe('run formatting', () => {
  test('5.24 km in 28:41 reads as 5:28 /km', () => {
    assert.equal(km(5240), '5.24')
    assert.equal(duration(1721), '28:41')
    assert.equal(pace(1721 / 5.24), '5:28')
  })

  test('durations past an hour carry hours; paces never show :60', () => {
    assert.equal(duration(5520), '1:32:00')
    assert.equal(duration(59), '0:59')
    assert.equal(pace(359.7), '6:00')
  })

  test('speed is km/h to one decimal', () => {
    assert.equal(kmh(3.045), '11.0')
  })
})

describe('decodePolyline', () => {
  test("Google's reference example", () => {
    assert.deepEqual(decodePolyline('_p~iF~ps|U_ulLnnqC_mqNvxq`@'),
      [[38.5, -120.2], [40.7, -120.95], [43.252, -126.453]])
  })

  test('empty string is no route', () => {
    assert.deepEqual(decodePolyline(''), [])
  })
})
