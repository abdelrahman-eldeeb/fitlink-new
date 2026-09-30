/**
 * Explore's list and map are one dataset (src/lib/mapMarkers.ts): the pins are
 * exactly the list's rows that have a valid location, in the same order.
 *
 *   npm test
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'

import { toMarkers, markersKey, isValidPoint } from '../../src/lib/mapMarkers.ts'

type Row = { id: number; name: string; latitude?: number | null; longitude?: number | null }

const gymA: Row = { id: 1, name: 'Gym A', latitude: 31.2201, longitude: 29.9431 }
const gymB: Row = { id: 2, name: 'Gym B', latitude: 31.2861, longitude: 30.0162 }
const gymC: Row = { id: 3, name: 'Gym C', latitude: 31.2400, longitude: 29.9700 }
const noPin: Row = { id: 4, name: 'No pin' }

describe('map markers', () => {
  test('one pin per located row, at that row\'s own stored coordinates, in list order', () => {
    const { markers, unlocated } = toMarkers([gymA, gymB, gymC], r => r.name)
    assert.deepEqual(markers.map(m => m.id), [1, 2, 3])
    assert.deepEqual(markers[1], { id: 2, latitude: 31.2861, longitude: 30.0162, label: 'Gym B' })
    assert.equal(unlocated, 0)
  })

  test('a row a filter removed from the list has no pin — nothing stale survives', () => {
    const before = toMarkers([gymA, gymB, gymC], r => r.name)
    const after = toMarkers([gymA, gymC], r => r.name) // Gym B filtered out
    assert.deepEqual(after.markers.map(m => m.id), [1, 3])
    assert.notEqual(markersKey(after.markers), markersKey(before.markers), 'map re-frames on a new result set')
  })

  test('rows without a location, or with an invalid one, are counted and never pinned', () => {
    const bad: Row[] = [
      noPin,
      { id: 5, name: 'Half', latitude: 31.2, longitude: null },
      { id: 6, name: 'Out of range', latitude: 95, longitude: 29.9 },
      { id: 7, name: 'NaN', latitude: Number.NaN, longitude: 29.9 },
    ]
    const { markers, unlocated } = toMarkers([gymA, ...bad], r => r.name)
    assert.deepEqual(markers.map(m => m.id), [1])
    assert.equal(unlocated, 4)
  })

  test('the same result set keeps the same key — a position refresh does not re-frame', () => {
    assert.equal(
      markersKey(toMarkers([gymA, gymB], r => r.name).markers),
      markersKey(toMarkers([{ ...gymA }, { ...gymB }], r => r.name).markers),
    )
  })

  test('coordinate validity', () => {
    assert.equal(isValidPoint(90, 180), true)
    assert.equal(isValidPoint(-90, -180), true)
    assert.equal(isValidPoint(90.01, 0), false)
    assert.equal(isValidPoint(0, -180.01), false)
    assert.equal(isValidPoint(null, 0), false)
    assert.equal(isValidPoint(Number.POSITIVE_INFINITY, 0), false)
  })
})
