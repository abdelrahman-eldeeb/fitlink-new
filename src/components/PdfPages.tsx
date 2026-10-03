import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { CapacitorHttp } from '@capacitor/core'
import { Spinner } from './Spinner'

/**
 * Every page of a PDF, drawn to canvases that fit the screen's width.
 *
 * For the iOS app, where an <iframe> PDF is WebKit's own viewer: it shows only
 * page 1, at full size and cut off, and will not scroll on (checked in the iOS
 * simulator, 2026-10-02). pdf.js draws every page instead.
 *
 * The file is fetched through Capacitor's native HTTP, not fetch(): a private
 * file is a signed Cloudflare R2 link, and the bucket sends no CORS headers for
 * capacitor://localhost. Native HTTP is not subject to CORS. pdf.js (about a
 * megabyte) is only loaded when a PDF is actually opened.
 */
export function PdfPages({ src }: { src: string }) {
  const { t } = useTranslation()
  const box = useRef<HTMLDivElement>(null)
  const [state, setState] = useState<'loading' | 'ready' | 'failed'>('loading')

  useEffect(() => {
    let cancelled = false
    let destroy: (() => void) | null = null
    setState('loading')

    ;(async () => {
      const [pdfjs, worker] = await Promise.all([
        import('pdfjs-dist/legacy/build/pdf.mjs'),
        import('pdfjs-dist/legacy/build/pdf.worker.min.mjs?url'),
      ])
      pdfjs.GlobalWorkerOptions.workerSrc = worker.default
      const data = await loadBytes(src)
      if (cancelled) return
      const task = pdfjs.getDocument({ data })
      destroy = () => { task.destroy() }
      const doc = await task.promise
      const host = box.current
      if (cancelled || !host) return
      host.replaceChildren()
      const width = host.clientWidth
      const ratio = Math.min(window.devicePixelRatio || 1, 3)
      for (let n = 1; n <= doc.numPages; n++) {
        const page = await doc.getPage(n)
        if (cancelled) return
        const base = page.getViewport({ scale: 1 })
        const viewport = page.getViewport({ scale: (width / base.width) * ratio })
        const canvas = document.createElement('canvas')
        canvas.width = Math.floor(viewport.width)
        canvas.height = Math.floor(viewport.height)
        canvas.style.width = '100%'
        canvas.className = 'block bg-white shadow-card rounded-sm'
        canvas.setAttribute('aria-label', t('cert.pageN', { n, count: doc.numPages }))
        host.appendChild(canvas)
        await page.render({ canvasContext: canvas.getContext('2d')!, viewport }).promise
        // Show the first page as soon as it is drawn; the rest follow below it.
        if (n === 1 && !cancelled) setState('ready')
      }
    })().catch(() => { if (!cancelled) setState('failed') })

    return () => { cancelled = true; destroy?.() }
  }, [src, t])

  return (
    <div className="w-full px-3 py-3">
      {state === 'loading' && <div className="flex justify-center pt-16"><Spinner /></div>}
      {state === 'failed' && <p className="text-sm text-ink-500 text-center mt-8">{t('cert.notAvailable')}</p>}
      <div ref={box} className="space-y-3" />
    </div>
  )
}

async function loadBytes(src: string): Promise<Uint8Array> {
  if (src.startsWith('data:')) return base64ToBytes(src.slice(src.indexOf(',') + 1))
  const res = await CapacitorHttp.get({ url: src, responseType: 'arraybuffer' })
  if (res.status < 200 || res.status >= 300) throw new Error(`HTTP ${res.status}`)
  // The native bridge hands binary bodies back as base64.
  return typeof res.data === 'string' ? base64ToBytes(res.data) : new Uint8Array(res.data)
}

function base64ToBytes(b64: string): Uint8Array {
  const bin = atob(b64)
  const out = new Uint8Array(bin.length)
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i)
  return out
}
