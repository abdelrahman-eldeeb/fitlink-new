import { useNavigate } from 'react-router-dom'

interface TopHeaderProps {
  title: string
  subtitle?: string
  showBack?: boolean
  action?: React.ReactNode
}

export function TopHeader({ title, subtitle, showBack = true, action }: TopHeaderProps) {
  const navigate = useNavigate()
  return (
    <div className="flex items-center justify-between px-5 pt-6 pb-4">
      <div className="flex items-center gap-3">
        {showBack && (
          <button
            onClick={() => navigate(-1)}
            aria-label="Go back"
            className="w-9 h-9 flex items-center justify-center rounded-full hover:bg-ink-100"
          >
            ←
          </button>
        )}
        <div>
          <h1 className="text-lg font-bold text-ink-900">{title}</h1>
          {subtitle && <p className="text-sm text-ink-500">{subtitle}</p>}
        </div>
      </div>
      {action}
    </div>
  )
}
