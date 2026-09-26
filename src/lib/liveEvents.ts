import { API_BASE_URL, getAuthToken } from '../api/client'
import { createSseParser } from './sse'

/**
 * The signed-in device's live event stream (backend LiveEventHub,
 * GET /api/events/stream): package messages the instant they are sent, and a
 * nudge whenever a notification lands.
 *
 * Read with fetch rather than EventSource because EventSource cannot send the
 * Authorization header, and the alternative — the token in the URL — would put
 * it in every access log on the way. fetch streams in browsers and in the iOS
 * web view alike (CapacitorHttp is not enabled, so fetch is WebKit's own).
 *
 * The server ends every stream after ten minutes, and networks drop; this
 * reconnects with backoff. Each (re)connect announces `ready`, which is the
 * screens' cue to re-sync over plain HTTP — whatever was pushed while the
 * stream was down is fetched then, so nothing is lost, only late.
 */

type Handler = (data: unknown) => void

const listeners = new Map<string, Set<Handler>>()
let controller: AbortController | null = null

/** Subscribe to one event name; returns the unsubscribe. */
export function onLiveEvent(name: string, handler: Handler): () => void {
  let set = listeners.get(name)
  if (!set) { set = new Set(); listeners.set(name, set) }
  set.add(handler)
  return () => { set!.delete(handler) }
}

function dispatch(name: string, raw: string) {
  let data: unknown = null
  try { data = raw ? JSON.parse(raw) : null } catch { return }
  listeners.get(name)?.forEach(h => {
    try { h(data) } catch { /* one screen's bug must not stop the others hearing */ }
  })
}

/** Start (or restart) the stream for the current session. */
export function startLiveEvents() {
  stopLiveEvents()
  const c = new AbortController()
  controller = c
  void run(c.signal)
}

export function stopLiveEvents() {
  controller?.abort()
  controller = null
}

const sleep = (ms: number, signal: AbortSignal) => new Promise<void>(resolve => {
  const t = setTimeout(resolve, ms)
  signal.addEventListener('abort', () => { clearTimeout(t); resolve() }, { once: true })
})

async function run(signal: AbortSignal) {
  let backoff = 1000
  while (!signal.aborted) {
    const token = getAuthToken()
    if (!token) return
    try {
      const response = await fetch(`${API_BASE_URL}/api/events/stream`, {
        headers: { Authorization: `Bearer ${token}`, Accept: 'text/event-stream' },
        cache: 'no-store',
        signal,
      })
      // Signed out, revoked or not allowed: retrying cannot help. The ordinary
      // API calls will meet the same 401 and sign the app out.
      if (response.status === 401 || response.status === 403) return
      if (!response.ok || !response.body) throw new Error(`stream ${response.status}`)

      const reader = response.body.getReader()
      const decoder = new TextDecoder()
      const feed = createSseParser((name, data) => {
        if (name === 'ready') backoff = 1000
        dispatch(name, data)
      })
      for (;;) {
        const { value, done } = await reader.read()
        if (done) break
        feed(decoder.decode(value, { stream: true }))
      }
    } catch {
      if (signal.aborted) return
    }
    // Ended (server timeout, network, deploy): come back, a little later each time.
    await sleep(backoff, signal)
    backoff = Math.min(backoff * 2, 30000)
  }
}
