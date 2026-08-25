import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'

type SpinnerSize = 'sm' | 'md'
type SpinnerTone = 'brand' | 'light'

const RING: Record<SpinnerSize, string> = {
  sm: 'w-4 h-4 border-2',
  md: 'w-7 h-7 border-2',
}

const TONE: Record<SpinnerTone, string> = {
  brand: 'border-border-brand-subtle border-t-brand',
  // On a filled button. Inherits the button's own text colour, so it tracks
  // text-on-fill automatically instead of assuming the label is white — which
  // stopped being true once filled buttons went to dark-on-teal.
  light: 'border-transparent border-t-current',
}

interface SpinnerProps {
  size?: SpinnerSize
  tone?: SpinnerTone
  /** Static caption under the ring. Show one once a wait is expected to run
   *  past ~5s: past that a bare ring stops reading as "working" and starts
   *  reading as "stuck". */
  label?: string
  /** Captions that advance as the wait goes on, for waits that can reach ~10s.
   *  Overrides `label`. Each entry should name a real stage of the work, not
   *  offer reassurance. Anything expected to run longer than ~10s does not
   *  belong behind a spinner at all — use progress, or do it in the background. */
  messages?: string[]
  /** How long each message holds before the next one. */
  messageIntervalMs?: number
  /** Hold the ring back this long before painting it. Anything that finishes
   *  inside the delay never flashes a spinner at all — a ring that appears and
   *  disappears inside 300ms reads as a glitch, not as loading. */
  delayMs?: number
  /** Sit in the text flow at text size (inside a button, beside a row) rather
   *  than taking a centred block of its own. */
  inline?: boolean
}

/**
 * One ring, four ways to show it, because how long a wait is expected to last
 * decides what the user should see:
 *
 *   under 1s   nothing at all           (`delayMs`, or don't render one)
 *   2-5s       plain ring               `<Spinner />`
 *   5-6s       ring + static caption    `<Spinner label="…" />`
 *   up to 10s  ring + advancing caption `<Spinner messages={[…]} />`
 *
 * Note that prefers-reduced-motion (index.css) freezes the ring globally. That
 * is deliberate — a caption still reads as progress; motion is not the only
 * signal.
 */
export function Spinner({
  size = 'md',
  tone = 'brand',
  label,
  messages,
  messageIntervalMs = 2500,
  delayMs = 0,
  inline = false,
}: SpinnerProps) {
  const { t } = useTranslation()
  const [shown, setShown] = useState(delayMs === 0)
  const [messageIndex, setMessageIndex] = useState(0)
  const messageCount = messages?.length ?? 0

  useEffect(() => {
    if (delayMs === 0) return
    const timer = setTimeout(() => setShown(true), delayMs)
    return () => clearTimeout(timer)
  }, [delayMs])

  useEffect(() => {
    if (messageCount < 2) return
    const timer = setInterval(() => {
      // Holds on the last message instead of looping back to the first, which
      // would suggest the work had restarted.
      setMessageIndex(i => (i < messageCount - 1 ? i + 1 : i))
    }, messageIntervalMs)
    return () => clearInterval(timer)
  }, [messageCount, messageIntervalMs])

  if (!shown) return null

  const ring = (
    <div className={`${RING[inline ? 'sm' : size]} ${TONE[tone]} rounded-full animate-spin`} />
  )

  if (inline) {
    return (
      <span className="inline-flex" role="status" aria-label={label ?? t('common.working')}>
        {ring}
      </span>
    )
  }

  const caption = messageCount > 0 ? messages![messageIndex] : label

  return (
    <div className="flex flex-col items-center justify-center gap-3 py-10" role="status" aria-live="polite">
      {ring}
      {caption && <p className="text-sm text-ink-500">{caption}</p>}
    </div>
  )
}

/**
 * Page- or section-level error. `onRetry` turns it from a statement into
 * something the user can act on — pass it wherever the failure was a fetch,
 * since "try again" is genuinely the whole fix for a dropped request.
 */
export function ErrorBanner({
  message,
  onRetry,
  inline = false,
}: {
  message: string
  onRetry?: () => void
  /** Drops the page gutter, for a banner sitting inside a card or section that
   *  already has its own padding. */
  inline?: boolean
}) {
  const { t } = useTranslation()
  return (
    <div
      role="alert"
      className={`bg-red-50 border border-red-100 text-red-700 text-sm rounded-xl px-4 py-3 ${
        inline ? '' : 'mx-5'
      }`}
    >
      <p>{message}</p>
      {onRetry && (
        <button
          type="button"
          onClick={onRetry}
          className="mt-2 text-sm font-semibold text-red-700 underline underline-offset-2"
        >
          {t('common.tryAgain')}
        </button>
      )}
    </div>
  )
}
