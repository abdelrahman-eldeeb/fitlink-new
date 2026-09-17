import { XCircle } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from './Button'
import { Dialog } from './Dialog'

interface RejectionModalProps {
  role: 'coach' | 'gym'
  reason: string
  onAcknowledge: () => void
}

export function RejectionModal({ role, reason, onAcknowledge }: RejectionModalProps) {
  const { t } = useTranslation()
  // No onClose: the rejection is acknowledged with the button, not escaped.
  return (
    <Dialog
      alert
      label={t('rejection.title')}
      className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6"
    >
      <div className="bg-surface rounded-card w-full max-w-sm p-6 shadow-xl">
        <div className="text-center mb-4">
          <div className="mb-2 flex justify-center"><XCircle className="w-9 h-9 text-red-600" /></div>
          <h2 className="text-lg font-bold text-ink-900">{t('rejection.title')}</h2>
          {/* Two whole sentences: the noun that changes sits in a different
              place in Arabic, so it cannot be substituted mid-clause. */}
          <p className="text-sm text-ink-500 mt-1">
            {role === 'coach' ? t('rejection.bodyCoach') : t('rejection.bodyGym')}
          </p>
        </div>

        <div className="bg-red-50 border border-red-100 rounded-xl p-4 mb-5">
          <p className="text-sm font-medium text-red-700 mb-1">{t('rejection.reason')}</p>
          <p className="text-sm text-red-800">{reason}</p>
        </div>

        <p className="text-xs text-ink-500 text-center mb-4">
          {t('rejection.contactSupport')}
        </p>

        <Button fullWidth onClick={onAcknowledge}>
          {t('rejection.understood')}
        </Button>
      </div>
    </Dialog>
  )
}
