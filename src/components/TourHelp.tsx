import { useTranslation } from 'react-i18next'
import { Dialog } from './Dialog'
import { Button } from './Button'

/** "How to explore" — opened from the tour viewer's ? button. */
export function TourHelp({ open, onClose }: { open: boolean; onClose: () => void }) {
  const { t } = useTranslation()
  if (!open) return null
  const title = t('client.gymTour.helpTitle')
  return (
    <Dialog label={title} onClose={onClose} onClick={e => { if (e.target === e.currentTarget) onClose() }}
      className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
      <div className="bg-surface rounded-card w-full max-w-sm p-5">
        <p className="font-semibold text-ink-900 mb-3">{title}</p>
        <ul className="space-y-2 text-sm text-ink-600 leading-relaxed list-disc ps-5">
          <li>{t('client.gymTour.helpLook')}</li>
          <li>{t('client.gymTour.helpWalk')}</li>
          <li>{t('client.gymTour.helpMotion')}</li>
          <li>{t('client.gymTour.helpJump')}</li>
        </ul>
        <Button fullWidth className="mt-4" onClick={onClose} data-autofocus>{t('client.gymTour.gotIt')}</Button>
      </div>
    </Dialog>
  )
}
