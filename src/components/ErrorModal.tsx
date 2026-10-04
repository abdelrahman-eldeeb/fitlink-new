import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { buttonClass } from './Button'
import { Dialog } from './Dialog'

interface ErrorFix {
  /** What the button does, in the user's words: "Top up my credit". */
  label: string
  /** Where the fix actually happens. */
  to?: string
  onClick?: () => void
}

interface ErrorModalProps {
  open: boolean
  title: string
  message: string
  /** The way out. Required in spirit: this modal is for errors the user cannot
   *  fix on the current screen, and an error that blocks you with nowhere to go
   *  is just a dead end with a border. Leave it off only when dismissing really
   *  is the whole remedy. */
  fix?: ErrorFix
  dismissLabel?: string
  onDismiss: () => void
}

/**
 * For errors that block the user and are fixed *somewhere else* — no credit,
 * no packages, an incomplete profile. It states the problem and hands over a
 * button that goes to where it's solved.
 *
 * Errors the user can fix without leaving the page do NOT belong here: put
 * those inline, on the field or control that caused them (Fields' `error`
 * prop), so the fix is next to the cause.
 */
export function ErrorModal({
  open, title, message, fix,
  dismissLabel,
  onDismiss,
}: ErrorModalProps) {
  const { t } = useTranslation()
  if (!open) return null

  return (
    <Dialog
      alert
      label={title}
      onClose={onDismiss}
      className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6"
    >
      <div className="bg-surface rounded-panel w-full max-w-sm p-6 fl-pop">
        <p className="font-semibold text-ink-900 mb-2">{title}</p>
        <p className="text-sm text-ink-700 leading-relaxed">{message}</p>
        <div className="flex gap-2 mt-4">
          <button
            type="button"
            onClick={onDismiss}
            className={buttonClass({ variant: 'ghost', className: 'flex-1 h-11' })}
          >
            {dismissLabel ?? t('common.notNow')}
          </button>
          {fix && (
            fix.to ? (
              <Link
                to={fix.to}
                onClick={fix.onClick}
                className={`${buttonClass({ className: 'flex-1 h-11' })} inline-flex items-center justify-center`}
              >
                {fix.label}
              </Link>
            ) : (
              <button
                type="button"
                onClick={fix.onClick}
                className={buttonClass({ className: 'flex-1 h-11' })}
              >
                {fix.label}
              </button>
            )
          )}
        </div>
      </div>
    </Dialog>
  )
}
