/**
 * The 360° gym tour's graph logic (phase_cb).
 *
 *   npm test
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'

import {
  normalizeYaw, clampPitch, panoramaProblem, startAreaOf, linkLabel, tourNodes, unreachableAreas, escapeHtml, arrivalView,
} from '../../src/lib/tour.ts'
import type { GymTourResponse, TourAreaResponse } from '../../src/types/index.ts'

function area(id: number, name: string, links: [number, string][] = []): TourAreaResponse {
  return {
    id, areaName: name, panoramaUrl: `https://pub.test/${id}.jpg`, thumbnailUrl: null,
    initialYaw: 0, initialPitch: 0, orderIndex: id,
    links: links.map(([to, toName], i) => ({ id: id * 100 + i, toAreaId: to, toAreaName: toName, yaw: 1, pitch: -0.2 })),
  }
}

// Entrance → Reception → Main Floor → {Free Weights, Cardio}, each with a way back.
const tour: GymTourResponse = {
  id: 1, gymId: 7, status: 'PUBLISHED', startAreaId: 1,
  areas: [
    area(1, 'Entrance', [[2, 'Reception']]),
    area(2, 'Reception', [[1, 'Entrance'], [3, 'Main Floor']]),
    area(3, 'Main Floor', [[2, 'Reception'], [4, 'Free Weights'], [5, 'Cardio']]),
    area(4, 'Free Weights', [[3, 'Main Floor']]),
    area(5, 'Cardio', [[3, 'Main Floor']]),
  ],
}

describe('angles', () => {
  test('yaw folds into [0, 2π)', () => {
    assert.equal(normalizeYaw(0), 0)
    assert.equal(normalizeYaw(2 * Math.PI), 0)
    assert.ok(Math.abs(normalizeYaw(-Math.PI / 2) - 3 * Math.PI / 2) < 1e-12)
    assert.ok(Math.abs(normalizeYaw(7) - (7 - 2 * Math.PI)) < 1e-12)
  })
  test('pitch is clamped to straight down .. straight up', () => {
    assert.equal(clampPitch(3), Math.PI / 2)
    assert.equal(clampPitch(-3), -Math.PI / 2)
    assert.equal(clampPitch(0.3), 0.3)
  })
})

describe('panorama shape', () => {
  test('2:1 and at least 2048 wide passes', () => {
    assert.equal(panoramaProblem(4096, 2048), null)
    assert.equal(panoramaProblem(6144, 3072), null)
  })
  test('a normal photo or a tiny panorama is refused with a reason', () => {
    assert.match(panoramaProblem(4000, 3000)!, /equirectangular/)
    assert.match(panoramaProblem(1024, 512)!, /at least 2048px/)
  })
})

describe('the tour graph', () => {
  test('lands on the start area, else the first', () => {
    assert.equal(startAreaOf(tour)?.areaName, 'Entrance')
    assert.equal(startAreaOf({ ...tour, startAreaId: null })?.areaName, 'Entrance')
    assert.equal(startAreaOf({ ...tour, startAreaId: 3 })?.areaName, 'Main Floor')
    assert.equal(startAreaOf({ ...tour, areas: [] }), null)
  })

  test('every area becomes a node, every arrow a link at its own yaw/pitch', () => {
    const nodes = tourNodes(tour)
    assert.equal(nodes.length, 5)
    const main = nodes.find(n => n.name === 'Main Floor')!
    assert.deepEqual(main.links.map(l => l.nodeId).sort(), ['2', '4', '5'])
    assert.deepEqual(main.links[0].position, { yaw: 1, pitch: -0.2 })
    assert.equal(main.links[1].data.label, 'Free Weights')
  })

  test('an area name reaches the viewer escaped, never as markup', () => {
    const hostile = { ...tour, areas: [area(1, '<img src=x onerror=alert(1)>')] }
    assert.equal(tourNodes(hostile)[0].name, '&lt;img src=x onerror=alert(1)&gt;')
    assert.equal(escapeHtml(`a&b"'`), 'a&amp;b&quot;&#39;')
  })

  test('an arrow to an area not in the tour is dropped', () => {
    const stale = { ...tour, areas: [area(1, 'Entrance', [[99, 'Gone']])] }
    assert.equal(tourNodes(stale)[0].links.length, 0)
  })

  test('the label is the admin\'s, else the destination name', () => {
    assert.equal(linkLabel({ label: '  To the pool ', toAreaName: 'Pool' }), 'To the pool')
    assert.equal(linkLabel({ label: '', toAreaName: 'Pool' }), 'Pool')
    assert.equal(linkLabel({ toAreaName: 'Pool' }), 'Pool')
  })

  test('areas no arrow reaches from the start are reported', () => {
    assert.deepEqual(unreachableAreas(tour), [])
    const island = { ...tour, areas: [...tour.areas, area(6, 'Pool')] }
    assert.deepEqual(unreachableAreas(island).map(a => a.areaName), ['Pool'])
  })
})

describe('arrival heading', () => {
  test('faces away from the arrow that leads back', () => {
    // Reception's arrow back to Entrance sits at yaw 1, so arriving from Entrance faces 1 + π.
    const v = arrivalView(tour, 1, 2)!
    assert.ok(Math.abs(v.yaw - (1 + Math.PI)) < 1e-12)
    assert.equal(v.pitch, 0)
  })

  test('folds the heading into [0, 2π)', () => {
    const t: GymTourResponse = { ...tour, areas: [
      area(1, 'A', [[2, 'B']]),
      { ...area(2, 'B', [[1, 'A']]), links: [{ id: 9, toAreaId: 1, toAreaName: 'A', yaw: 5, pitch: 0 }] },
    ] }
    assert.ok(Math.abs(arrivalView(t, 1, 2)!.yaw - (5 + Math.PI - 2 * Math.PI)) < 1e-12)
  })

  test('a one-way arrow gives no heading (the viewer keeps the walked one)', () => {
    const oneWay: GymTourResponse = { ...tour, areas: [area(1, 'A', [[2, 'B']]), area(2, 'B')] }
    assert.equal(arrivalView(oneWay, 1, 2), null)
  })

  test('different arrows lead to different areas, and routes branch', () => {
    const mainFloor = tourNodes(tour).find(n => n.id === '3')!
    assert.deepEqual(mainFloor.links.map(l => l.nodeId).sort(), ['2', '4', '5'])
    assert.ok(arrivalView(tour, 3, 4) && arrivalView(tour, 3, 5))
  })
})
