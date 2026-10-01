/**
 * The 360° gym tour's pure logic (phase_cb) — kept free of the viewer library
 * so it runs under `npm test`.
 *
 * A tour is a graph: areas are scenes, each with one equirectangular
 * panorama; links are arrows placed inside a scene at (yaw, pitch) that walk
 * the visitor into another scene.
 */
import type { GymTourResponse, TourAreaResponse } from '../types'

const TWO_PI = Math.PI * 2

/** Any angle, folded into [0, 2π) — the server stores the same. */
export function normalizeYaw(yaw: number): number {
  const y = yaw % TWO_PI
  const folded = y < 0 ? y + TWO_PI : y
  return folded >= TWO_PI ? 0 : folded
}

export function clampPitch(pitch: number): number {
  return Math.max(-Math.PI / 2, Math.min(Math.PI / 2, pitch))
}

/**
 * A 360° panorama has to be equirectangular — the whole sphere flattened into a
 * 2:1 rectangle. The viewer wraps whatever it is given onto a sphere regardless,
 * so an ordinary photo doesn't fail, it just renders as a smeared, unnavigable
 * mess with no clue as to why. The server refuses it too; this says it sooner.
 */
export const PANORAMA = { minRatio: 1.9, maxRatio: 2.1, minWidth: 2048, maxEdge: 4096, thumbEdge: 512, ideal: '4096 × 2048' }

export function panoramaProblem(width: number, height: number): string | null {
  const ratio = width / height
  const dims = `${width} × ${height}`
  if (!(ratio >= PANORAMA.minRatio && ratio <= PANORAMA.maxRatio)) {
    return `That image is ${dims} (${ratio.toFixed(2)}:1). A 360° panorama has to be `
      + `equirectangular — exactly twice as wide as it is tall. Try ${PANORAMA.ideal}.`
  }
  if (width < PANORAMA.minWidth) {
    return `That panorama is ${dims}, too small to look sharp once wrapped around the `
      + `viewer. It needs at least ${PANORAMA.minWidth}px wide; ${PANORAMA.ideal} is ideal.`
  }
  return null
}

/** Where a visitor lands: the tour's start area, else the first one. */
export function startAreaOf(tour: GymTourResponse): TourAreaResponse | null {
  return tour.areas.find(a => a.id === tour.startAreaId) ?? tour.areas[0] ?? null
}

/** What the arrow says: the admin's label, else the destination's name. */
export function linkLabel(link: { label?: string | null; toAreaName: string }): string {
  return link.label?.trim() || link.toAreaName
}

/** For text the viewer library may put into HTML. */
export function escapeHtml(text: string): string {
  return text.replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]!))
}

/** One scene as the viewer's virtual-tour plugin wants it. */
export interface TourNode {
  id: string
  panorama: string
  name: string
  thumbnail?: string
  links: { nodeId: string; position: { yaw: number; pitch: number }; data: { linkId: number; label: string } }[]
  data: { areaId: number; initialYaw: number; initialPitch: number }
}

/**
 * The tour as viewer nodes. An arrow whose destination is not in the tour is
 * dropped rather than drawn as a dead end (the server never sends one, but a
 * stale client copy could).
 */
export function tourNodes(tour: GymTourResponse): TourNode[] {
  const ids = new Set(tour.areas.map(a => a.id))
  return tour.areas.map(a => ({
    id: String(a.id),
    panorama: a.panoramaUrl,
    // The plugin writes `name` into link tooltips and its gallery as HTML
    // (both off today). Area names are admin-typed, so escaped regardless.
    name: escapeHtml(a.areaName),
    ...(a.thumbnailUrl ? { thumbnail: a.thumbnailUrl } : {}),
    links: a.links
      .filter(l => ids.has(l.toAreaId))
      .map(l => ({
        nodeId: String(l.toAreaId),
        position: { yaw: l.yaw, pitch: l.pitch },
        data: { linkId: l.id, label: linkLabel(l) },
      })),
    data: { areaId: a.id, initialYaw: a.initialYaw, initialPitch: a.initialPitch },
  }))
}

/** Areas no arrow leads into and that are not the start: a visitor reaches
 *  them only from the area picker. Shown to admin as a hint, not an error. */
export function unreachableAreas(tour: GymTourResponse): TourAreaResponse[] {
  const start = startAreaOf(tour)
  if (!start) return []
  const seen = new Set<number>([start.id])
  const queue = [start]
  const byId = new Map(tour.areas.map(a => [a.id, a]))
  while (queue.length) {
    const a = queue.shift()!
    for (const l of a.links) {
      const next = byId.get(l.toAreaId)
      if (next && !seen.has(next.id)) { seen.add(next.id); queue.push(next) }
    }
  }
  return tour.areas.filter(a => !seen.has(a.id))
}
