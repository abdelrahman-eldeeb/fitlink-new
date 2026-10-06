import { useEffect, useMemo, useRef } from 'react'
import { useTranslation } from 'react-i18next'
import { Viewer } from '@photo-sphere-viewer/core'
import { MarkersPlugin } from '@photo-sphere-viewer/markers-plugin'
import { VirtualTourPlugin, type VirtualTourNode } from '@photo-sphere-viewer/virtual-tour-plugin'
import { GyroscopePlugin } from '@photo-sphere-viewer/gyroscope-plugin'
import '@photo-sphere-viewer/core/index.css'
import '@photo-sphere-viewer/markers-plugin/index.css'
import '@photo-sphere-viewer/virtual-tour-plugin/index.css'
import type { GymTourResponse } from '../types'
import { arrivalView, startAreaOf, tourNodes, type TourNode } from '../lib/tour'
import { hotspotElement, toObjectUrl } from './panoramaShared'

export interface TourViewerLabels {
  loading: string
  loadError: string
  help: string
  gyroscope: string
  fullscreen: string
  zoomIn: string
  zoomOut: string
}

/** The viewer's own words, in the app's language. */
export function useTourViewerLabels(): TourViewerLabels {
  const { t, i18n } = useTranslation()
  return useMemo(() => ({
    loading: t('client.gymTour.loadingView'),
    loadError: t('client.gymTour.viewError'),
    help: t('client.gymTour.help'),
    gyroscope: t('client.gymTour.gyroscope'),
    fullscreen: t('client.gymTour.fullscreen'),
    zoomIn: t('client.gymTour.zoomIn'),
    zoomOut: t('client.gymTour.zoomOut'),
  }), [t, i18n.language])
}

/**
 * A gym's 360° tour, walked like an indoor Street View (phase_cb).
 *
 * Every area is a scene; an arrow inside one walks the visitor into another
 * without leaving the viewer. They arrive facing away from the arrow that
 * leads back (as if they had just come through that doorway); a one-way arrow
 * keeps the direction they were walking. Only
 * the panoramas one step away are preloaded, never the whole gym. Drag or
 * swipe to look around, pinch or scroll to zoom; on a phone with motion
 * sensors the navbar offers a gyroscope toggle (hidden where unsupported —
 * iOS asks for permission the first time it is switched on).
 *
 * `areaId` is the scene to show: changing it jumps there and faces the
 * area's opening view (visitors only ever move by arrow). `onAreaChange` reports every arrival,
 * however it happened. The viewer is rebuilt only when `tour` changes.
 */
export function TourViewer({
  tour, areaId, onAreaChange, onError, onHelp, labels, className,
}: {
  tour: GymTourResponse
  areaId?: number | null
  onAreaChange?: (areaId: number) => void
  onError?: () => void
  onHelp?: () => void
  labels: TourViewerLabels
  className?: string
}) {
  const containerRef = useRef<HTMLDivElement>(null)
  const pluginRef = useRef<VirtualTourPlugin | null>(null)
  // Callbacks read through refs so a parent re-render does not rebuild the viewer.
  const onAreaChangeRef = useRef(onAreaChange)
  const onErrorRef = useRef(onError)
  const onHelpRef = useRef(onHelp)
  onAreaChangeRef.current = onAreaChange
  onErrorRef.current = onError
  onHelpRef.current = onHelp
  const initialAreaRef = useRef(areaId)
  /** The scene on screen (or loading), so a parent echoing it back is not a jump. */
  const shownRef = useRef<string | null>(null)

  useEffect(() => {
    const container = containerRef.current
    const start = startAreaOf(tour)
    if (!container || !start) return

    const revokers: (() => void)[] = []
    const nodes: VirtualTourNode[] = tourNodes(tour).map((n: TourNode) => {
      const { url, revoke } = toObjectUrl(n.panorama)
      revokers.push(revoke)
      return { ...n, panorama: url }
    })
    const firstId = String(
      initialAreaRef.current && tour.areas.some(a => a.id === initialAreaRef.current)
        ? initialAreaRef.current : start.id)
    const first = nodes.find(n => n.id === firstId)!
    shownRef.current = firstId

    const viewer = new Viewer({
      container,
      loadingTxt: labels.loading,
      defaultYaw: first.data.initialYaw,
      defaultPitch: first.data.initialPitch,
      defaultZoomLvl: 0,
      touchmoveTwoFingers: false,
      mousewheelCtrlKey: false,
      lang: {
        loading: labels.loading, loadError: labels.loadError, fullscreen: labels.fullscreen,
        zoomIn: labels.zoomIn, zoomOut: labels.zoomOut, gyroscope: labels.gyroscope,
      },
      navbar: [
        'zoom',
        'gyroscope',
        {
          id: 'tour-help',
          title: labels.help,
          content: '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round"><circle cx="12" cy="12" r="10"/><path d="M9.1 9a3 3 0 0 1 5.8 1c0 2-3 3-3 3"/><path d="M12 17h.01"/></svg>',
          // The help dialog lives in the page; fullscreen would cover it.
          onClick: v => {
            if (v.isFullscreenEnabled()) v.exitFullscreen()
            onHelpRef.current?.()
          },
        },
        'caption',
        'fullscreen',
      ],
      plugins: [
        MarkersPlugin,
        GyroscopePlugin.withConfig({ touchmove: true }),
        VirtualTourPlugin.withConfig({
          positionMode: 'manual',
          renderMode: '2d',
          nodes,
          startNodeId: firstId,
          preload: true,
          showLinkTooltip: false,
          transitionOptions: (toNode, fromNode, fromLink) => {
            const arrival = fromNode && fromLink
              ? arrivalView(tour, (fromNode.data as TourNode['data']).areaId, (toNode.data as TourNode['data']).areaId)
              : null
            // No `rotateTo` → the plugin keeps the heading of the arrow walked through.
            return { showLoader: true, effect: 'fade', rotation: true, speed: '20rpm', ...(arrival ? { rotateTo: arrival } : {}) }
          },
          arrowStyle: {
            element: link => hotspotElement(String(link.data?.label ?? '')),
            size: { width: 72, height: 64 },
          },
        }),
      ],
    })

    const plugin = viewer.getPlugin(VirtualTourPlugin) as VirtualTourPlugin
    pluginRef.current = plugin
    plugin.addEventListener('node-changed', ({ node, data }) => {
      const d = node.data as TourNode['data']
      // Arriving by an arrow already faces the way set in transitionOptions;
      // a jump (preview, retry) faces the area's opening view.
      if (!data.fromLink) viewer.rotate({ yaw: d.initialYaw, pitch: d.initialPitch })
      shownRef.current = node.id
      onAreaChangeRef.current?.(d.areaId)
    })
    viewer.addEventListener('panorama-error', () => onErrorRef.current?.())

    return () => {
      pluginRef.current = null
      // A scene still loading when the page goes (or StrictMode's dev
      // remount) would resolve into a destroyed plugin and throw an uncaught
      // TypeError. Clearing the plugin's in-flight id turns that into its own
      // abort, which it swallows. Private state — checked against 5.15.0,
      // the version package.json pins all four viewer packages to.
      const state = (plugin as unknown as { state?: { loadingNode: string | null } }).state
      if (state) state.loadingNode = null
      viewer.destroy()
      revokers.forEach(r => r())
    }
    // Rebuilt per tour only; labels are fixed for a page's life.
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [tour])

  useEffect(() => {
    const plugin = pluginRef.current
    if (!plugin || areaId == null) return
    if (shownRef.current === String(areaId)) return
    shownRef.current = String(areaId)
    plugin.setCurrentNode(String(areaId)).catch(() => onErrorRef.current?.())
  }, [areaId])

  // `isolate`: the viewer's own z-indexes (navbar, loader) stay inside it
  // instead of drawing over the page's dialogs.
  return <div ref={containerRef} className={(className ?? 'w-full h-[65vh] rounded-card overflow-hidden') + ' isolate'} />
}
