import { useNavigate } from 'react-router-dom'
import { ArrowLeftIcon } from './Icons'

interface TopHeaderProps {
  title: string
  subtitle?: string
  showBack?: boolean
  action?: React.ReactNode
}

export function TopHeader({ title, subtitle, showBack = true, action }: TopHeaderProps) {
  const navigate = useNavigate()
  return (
    <div className="flex items-center justify-between px-5 pt-5 pb-4">
      <div className="flex items-center gap-3">
        {showBack && (
          <button
            onClick={() => navigate(-1)}
            aria-label="Go back"
            className="w-9 h-9 flex items-center justify-center rounded-full bg-ink-100 hover:bg-ink-300 transition-colors"
          >
            <ArrowLeftIcon size={18} />
          </button>
        )}
        <div>
          {title && <h1 className="text-lg font-bold text-ink-900 leading-tight">{title}</h1>}
          {subtitle && <p className="text-xs text-ink-500 mt-0.5">{subtitle}</p>}
        </div>
      </div>
      {action}
    </div>
  )
}
