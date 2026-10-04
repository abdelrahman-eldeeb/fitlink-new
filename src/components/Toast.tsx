import { createContext, useCallback, useContext, useMemo, useRef, useState } from 'react'
import { CheckCircleIcon } from './Icons'

/**
 * One shared toast, replacing the `const [toast, setToast] = useState(null)` +
 * `setTimeout(() => setToast(null), 3000)` pair that had been hand-copied into
 * five files. Being app-level, it also survives the navigation that follows
 * many actions — a local toast unmounts with its page before it can be read.
 *
 * Keep the message short and concrete: "Availability saved", not "Your
 * availability has been saved successfully."
 */

/** `info` is for things that arrived on their own (a live notification) rather
 *  than something the user just did — same weight, no success tick. */
type ToastVariant = 'success' | 'error' | 'info'

interface ToastItem {
  id: number
  message: string
  variant: ToastVariant
}

interface ToastApi {
  showToast: (message: string, variant?: ToastVariant) => void
}

const ToastContext = createContext<ToastApi | null>(null)

const AUTO_DISMISS_MS = 3000

export function ToastProvider({ children }: { children: React.ReactNode }) {
  const [toasts, setToasts] = useState<ToastItem[]>([])
  const nextId = useRef(0)

  const dismiss = useCallback((id: number) => {
    setToasts(current => current.filter(t => t.id !== id))
  }, [])

  const showToast = useCallback((message: string, variant: ToastVariant = 'success') => {
    const id = nextId.current++
    // Caps the stack so a loop of actions can't bury the screen.
    setToasts(current => [...current.slice(-2), { id, message, variant }])
    setTimeout(() => dismiss(id), AUTO_DISMISS_MS)
  }, [dismiss])

  const api = useMemo(() => ({ showToast }), [showToast])

  return (
    <ToastContext.Provider value={api}>
      {children}
      {/* Sits above the bottom nav (z-50) and clears it, so a success message
          never lands under the tab bar. */}
      <div
        role="status"
        aria-live="polite"
        className="fixed inset-x-0 bottom-0 z-[60] max-w-[430px] mx-auto px-5 pointer-events-none
                   flex flex-col gap-2 items-stretch"
        style={{ paddingBottom: 'calc(5.5rem + env(safe-area-inset-bottom))' }}
      >
        {toasts.map(toast => (
          <button
            key={toast.id}
            type="button"
            onClick={() => dismiss(toast.id)}
            className={`pointer-events-auto w-full text-start rounded-input px-4 py-3 text-sm font-medium
                        shadow-card-md flex items-center gap-2.5 fl-view-in ${
                          toast.variant === 'error' ? 'bg-danger-fill text-white' : 'bg-ink-900 text-surface'
                        }`}
          >
            {toast.variant === 'success' && <CheckCircleIcon size={18} color="currentColor" />}
            <span className="flex-1">{toast.message}</span>
          </button>
        ))}
      </div>
    </ToastContext.Provider>
  )
}

export function useToast(): ToastApi {
  const context = useContext(ToastContext)
  if (!context) throw new Error('useToast must be used inside <ToastProvider>')
  return context
}
