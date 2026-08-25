import { useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { ArrowLeftIcon } from './Icons'

interface TopHeaderProps {
  title: string
  subtitle?: string
  showBack?: boolean
  action?: React.ReactNode
}

export function TopHeader({ title, subtitle, showBack = true, action }: TopHeaderProps) {
  const navigate = useNavigate()
  const { t } = useTranslation()
  return (
    <div className="flex items-center justify-between px-5 pt-5 pb-4">
      <div className="flex items-center gap-3">
        {showBack && (
          <button
            onClick={() => navigate(-1)}
            aria-label={t('common.goBack')}
            /* 44px is the iOS HIG minimum tap target; this was 36px. */
            className="w-11 h-11 flex items-center justify-center rounded-full bg-ink-100 hover:bg-ink-300 transition-colors"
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
