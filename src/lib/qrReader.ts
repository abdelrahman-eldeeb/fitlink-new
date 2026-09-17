/**
 * Reads QR codes from the device camera — the one piece of the scanner that
 * depends on where the app runs.
 *
 * ScanClientQr talks only to the {@link QrReader} interface. Today there is one
 * implementation, the web reader below: getUserMedia for the camera, the
 * browser's BarcodeDetector where it exists (Chrome, Android) and jsQR where it
 * does not (Safari, and every iOS web view). When FitLink ships as a store app
 * the plan is a native reader (e.g. @capacitor-mlkit/barcode-scanning) behind
 * this same interface, chosen in {@link createQrReader}; the screen, its states
 * and the server call do not change. Not added yet — owner decision 2026-09-16.
 *
 * Nothing security-relevant lives here. A reader hands back text; the server
 * decides whether that text redeems anything.
 */

export type QrReaderFailure = 'denied' | 'unavailable'

export class QrReaderError extends Error {
  constructor(readonly reason: QrReaderFailure) {
    super(reason)
  }
}

export interface QrReaderSession {
  /** Whether the flashlight can be switched from the app. */
  torchSupported: boolean
  setTorch(on: boolean): Promise<void>
  /** Stops decoding and releases the camera. Safe to call more than once. */
  stop(): void
}

export interface QrReader {
  /**
   * Opens the camera and calls `onRead` once, with the first code seen — then
   * stops decoding by itself. `onLost` fires if the camera goes away on its own
   * (permission revoked, another app took it).
   *
   * Rejects with {@link QrReaderError}.
   */
  start(opts: {
    video: HTMLVideoElement
    onRead: (text: string) => void
    onLost: () => void
  }): Promise<QrReaderSession>
}

export function createQrReader(): QrReader {
  return webQrReader
}

// ── the web reader ──────────────────────────────────────────────────────────

/** Every animation frame would burn battery for nothing: a code held up to a
 *  camera stays in view far longer than this. */
const DECODE_INTERVAL_MS = 150

/** Frames are shrunk to this width before decoding; jsQR's cost grows with
 *  pixels and a QR filling the frame needs nothing like 1280. */
const DECODE_WIDTH = 640

type Decode = (frame: HTMLCanvasElement, ctx: CanvasRenderingContext2D) => Promise<string | null>

let decoder: Promise<Decode> | null = null

/** The best decoder this browser has, built once. */
function getDecoder(): Promise<Decode> {
  decoder ??= (async () => {
    type Native = {
      new (o: { formats: string[] }): { detect: (s: CanvasImageSource) => Promise<{ rawValue: string }[]> }
      getSupportedFormats: () => Promise<string[]>
    }
    const Native = (window as unknown as { BarcodeDetector?: Native }).BarcodeDetector
    if (Native) {
      try {
        if ((await Native.getSupportedFormats()).includes('qr_code')) {
          const detector = new Native({ formats: ['qr_code'] })
          return async frame => (await detector.detect(frame))[0]?.rawValue ?? null
        }
      } catch {
        // Present but broken on some Android builds — fall through to jsQR.
      }
    }
    const { default: jsQR } = await import('jsqr')
    return async (frame, ctx) => {
      const image = ctx.getImageData(0, 0, frame.width, frame.height)
      return jsQR(image.data, image.width, image.height, { inversionAttempts: 'dontInvert' })?.data ?? null
    }
  })()
  return decoder
}

const webQrReader: QrReader = {
  async start({ video, onRead, onLost }) {
    // Absent entirely on an insecure origin (plain http that is not
    // localhost) as well as on browsers with no camera support.
    if (!navigator.mediaDevices?.getUserMedia) throw new QrReaderError('unavailable')

    let stream: MediaStream
    try {
      stream = await navigator.mediaDevices.getUserMedia({
        audio: false,
        video: { facingMode: { ideal: 'environment' }, width: { ideal: 1280 }, height: { ideal: 720 } },
      })
    } catch (err) {
      const name = err instanceof DOMException ? err.name : ''
      throw new QrReaderError(name === 'NotAllowedError' || name === 'SecurityError' ? 'denied' : 'unavailable')
    }

    let stopped = false
    let timer: number | null = null
    const [track] = stream.getVideoTracks()

    const stop = () => {
      if (stopped) return
      stopped = true
      if (timer != null) window.clearTimeout(timer)
      track.onended = null
      stream.getTracks().forEach(t => t.stop())
      if (video.srcObject === stream) video.srcObject = null
    }

    track.onended = () => {
      if (stopped) return
      stop()
      onLost()
    }

    try {
      video.srcObject = stream
      // Not awaited. In a background tab Chrome holds play() pending until the
      // tab is shown, which would stall the decoder behind it; and iOS can
      // reject it before the stream is ready while autoPlay + muted +
      // playsInline start it anyway. The loop below waits on readyState.
      video.play().catch(() => {})
      const decode = await getDecoder()
      const canvas = document.createElement('canvas')
      const ctx = canvas.getContext('2d', { willReadFrequently: true })
      if (!ctx) throw new QrReaderError('unavailable')

      const tick = async () => {
        if (stopped) return
        if (video.readyState >= video.HAVE_CURRENT_DATA && video.videoWidth > 0) {
          const scale = Math.min(1, DECODE_WIDTH / video.videoWidth)
          canvas.width = Math.round(video.videoWidth * scale)
          canvas.height = Math.round(video.videoHeight * scale)
          ctx.drawImage(video, 0, 0, canvas.width, canvas.height)
          try {
            const text = await decode(canvas, ctx)
            // Checked again after the await: stop() may have run meanwhile,
            // and a read after stop must not reach the screen.
            if (text && !stopped) {
              stop()
              onRead(text)
              return
            }
          } catch {
            // One bad frame is not a reason to stop looking.
          }
        }
        if (!stopped) timer = window.setTimeout(tick, DECODE_INTERVAL_MS)
      }
      void tick()
    } catch (err) {
      stop()
      throw err instanceof QrReaderError ? err : new QrReaderError('unavailable')
    }

    const capabilities = (track.getCapabilities?.() ?? {}) as MediaTrackCapabilities & { torch?: boolean }
    return {
      torchSupported: !!capabilities.torch,
      stop,
      async setTorch(on) {
        await track.applyConstraints({ advanced: [{ torch: on } as MediaTrackConstraintSet] })
      },
    }
  },
}
