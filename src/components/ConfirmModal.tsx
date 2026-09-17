import { useTranslation } from 'react-i18next'
import { Button } from './Button'
import { Dialog } from './Dialog'

interface ConfirmModalProps {
  open: boolean
  title: string
  message: string
  confirmLabel?: string
  cancelLabel?: string
  /** Red confirm button for destructive/irreversible actions. */
  destructive?: boolean
  busy?: boolean
  onCancel: () => void
  onConfirm: () => void
}

/**
 * Yes/no counterpart to PromptModal, for actions that need a deliberate
 * "are you sure?" but no text input. Same reason PromptModal exists rather
 * than window.prompt(): window.confirm() can be suppressed by the browser
 * or an embedded webview, and when it is, it silently returns false — the
 * action just never happens and the button looks broken. This is plain
 * React state, so it can't be blocked.
 */
export function ConfirmModal({
  open, title, message,
  confirmLabel, cancelLabel,
  destructive = false, busy = false,
  onCancel, onConfirm,
}: ConfirmModalProps) {
  // Defaults resolve through t() rather than sitting in the parameter list, so
  // they follow the active language instead of freezing at module load.
  const { t } = useTranslation()
  if (!open) return null

  return (
    <Dialog
      alert
      label={title}
      onClose={busy ? undefined : onCancel}
      className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6"
    >
      <div className="bg-surface rounded-card w-full max-w-sm p-5">
        <p className="font-semibold text-ink-900 mb-2">{title}</p>
        <p className="text-sm text-ink-600 leading-relaxed">{message}</p>
        <div className="flex gap-2 mt-4">
          <Button variant="ghost" className="flex-1 h-11" onClick={onCancel} disabled={busy}>
            {cancelLabel ?? t('common.cancel')}
          </Button>
          <button
            type="button"
            onClick={onConfirm}
            disabled={busy}
            className={`flex-1 h-11 rounded-pill text-sm font-semibold
                        disabled:opacity-60 ${
                          destructive
                            ? 'bg-danger-fill text-white'
                            : 'bg-brand-fill text-on-fill'
                        }`}
          >
            {busy ? t('common.working') : (confirmLabel ?? t('common.confirm'))}
          </button>
        </div>
      </div>
    </Dialog>
  )
}
