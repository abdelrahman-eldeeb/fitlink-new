import { useEffect, useRef } from 'react'

const FOCUSABLE =
  'a[href], button:not([disabled]), input:not([disabled]):not([type="hidden"]), ' +
  'select:not([disabled]), textarea:not([disabled]), iframe, [tabindex]:not([tabindex="-1"])'

interface DialogProps {
  /** The accessible name: the dialog's visible title, as rendered. */
  label: string
  /** Escape calls this. Leave it off when the dialog must be answered with a
   *  button, or while it is busy. */
  onClose?: () => void
  /** An error or a decision that needs acknowledging, rather than a panel. */
  alert?: boolean
  /** The overlay's own layout classes — centred card or bottom sheet. */
  className: string
  /** A click on the overlay itself, for dialogs that close from the backdrop. */
  onClick?: React.MouseEventHandler<HTMLDivElement>
  children: React.ReactNode
}

/**
 * The outer layer of every modal: a screen reader announces it as a dialog,
 * focus moves into it and back to whatever opened it, Tab stays inside, and
 * Escape closes it when there is something to close.
 *
 * The UI audit (HANDOFF §0.0, 2026-09-14) found only ErrorModal marked as a
 * dialog. Every other overlay was a plain div: announced as nothing, reachable
 * only by tabbing through the page behind it, and deaf to Escape.
 */
export function Dialog({ label, onClose, alert = false, className, onClick, children }: DialogProps) {
  const ref = useRef<HTMLDivElement>(null)
  // Read at key time, so a parent re-rendering with a new handler (or none,
  // while busy) is honoured without re-running the focus effect.
  const closeRef = useRef(onClose)
  closeRef.current = onClose
  // Taken while rendering, not in the effect: an autoFocus field inside has
  // already moved focus by the time any effect runs, and the opener would be
  // recorded as that field — which is gone once the dialog closes.
  const openerRef = useRef<HTMLElement | null>(null)
  if (openerRef.current === null && document.activeElement instanceof HTMLElement) {
    openerRef.current = document.activeElement
  }

  useEffect(() => {
    const root = ref.current
    if (!root) return
    const opener = openerRef.current
    // An autoFocus field inside has already taken focus; keep it there.
    // Otherwise focus a control marked data-autofocus, or the dialog itself —
    // never simply its first button, which is sometimes destructive: the
    // notifications panel opened with focus on "Clear all", one Enter away
    // from deleting every notification (HANDOFF §0.0, 2026-09-14).
    if (!root.contains(document.activeElement)) {
      (root.querySelector<HTMLElement>('[data-autofocus]') ?? root).focus()
    }

    function onKeyDown(e: KeyboardEvent) {
      // Only the dialog that holds focus answers, so a dialog opened from a
      // dialog does not close both.
      if (!root || !root.contains(e.target as Node)) return
      if (e.key === 'Escape' && closeRef.current) {
        e.preventDefault()
        closeRef.current()
        return
      }
      if (e.key !== 'Tab') return
      const items = [...root.querySelectorAll<HTMLElement>(FOCUSABLE)].filter(el => el.offsetParent !== null)
      if (items.length === 0) { e.preventDefault(); return }
      const first = items[0]
      const last = items[items.length - 1]
      if (e.shiftKey && (document.activeElement === first || document.activeElement === root)) {
        e.preventDefault(); last.focus()
      } else if (!e.shiftKey && document.activeElement === last) {
        e.preventDefault(); first.focus()
      }
    }

    document.addEventListener('keydown', onKeyDown)
    return () => {
      document.removeEventListener('keydown', onKeyDown)
      if (opener && opener !== document.body && document.contains(opener)) opener.focus()
    }
  }, [])

  /* A bottom sheet's card is w-full of the viewport; on a desktop that ran
     the full window width instead of the 430px phone shell. */
  const sheet = /\bitems-end\b/.test(className)
  return (
    <div
      ref={ref}
      role={alert ? 'alertdialog' : 'dialog'}
      aria-modal="true"
      aria-label={label}
      tabIndex={-1}
      onClick={onClick}
      className={`${className} outline-none${sheet ? ' *:max-w-[430px] *:mx-auto' : ''}`}
      /* Above the fixed tab bar (z-50) — every overlay used to share its z-50,
         and the nav, later in the DOM, sat over a bottom sheet's buttons — and
         below the toast (z-[60]), so a message about the dialog stays visible.
         Inline, so it wins over whatever z-* the caller's classes carry. */
      style={{ zIndex: 55 }}
    >
      {children}
    </div>
  )
}
