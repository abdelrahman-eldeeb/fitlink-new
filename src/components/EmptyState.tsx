import { Link } from 'react-router-dom'
import { buttonClass } from './Button'

interface EmptyAction {
  label: string
  /** Route to send the user to. Prefer this over onClick where the fix lives
   *  on another screen — it gets real link behaviour for free. */
  to?: string
  onClick?: () => void
}

export function EmptyState({
  icon,
  title,
  description,
  action,
}: {
  icon: React.ReactNode   // accepts both emoji strings and SVG icon components
  title: string
  description?: string
  /** The thing that would fill this screen up. An empty list with no way out
   *  of it is a dead end — if there is a next step, put it here. */
  action?: EmptyAction
}) {
  return (
    <div className="flex flex-col items-center text-center py-12 px-6">
      <div className="mb-3 flex items-center justify-center">
        {typeof icon === 'string' ? (
          <span className="text-4xl">{icon}</span>
        ) : (
          <div className="w-12 h-12 rounded-2xl bg-surface-tint-1 flex items-center justify-center">
            {icon}
          </div>
        )}
      </div>
      <p className="text-h3 text-ink-900">{title}</p>
      {description && <p className="text-sm text-ink-500 mt-1.5 max-w-[19rem] leading-relaxed">{description}</p>}
      {action && (
        <div className="mt-5 w-full max-w-[260px]">
          {action.to ? (
            <Link
              to={action.to}
              onClick={action.onClick}
              className={`${buttonClass({ fullWidth: true })} inline-flex items-center justify-center`}
            >
              {action.label}
            </Link>
          ) : (
            <button type="button" onClick={action.onClick} className={buttonClass({ fullWidth: true })}>
              {action.label}
            </button>
          )}
        </div>
      )}
    </div>
  )
}
