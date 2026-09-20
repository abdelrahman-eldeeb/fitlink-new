import { useTranslation } from 'react-i18next'
import { ErrorModal } from './ErrorModal'

/**
 * What a client who owes money sees when they try to book or buy anything
 * (isUnpaidFeeError). One dialog for every entry point, in the client's own
 * language, with the way out: My Credit, where the debt is explained and paid.
 */
export function OutstandingDebtModal({ open, onDismiss }: { open: boolean; onDismiss: () => void }) {
  const { t } = useTranslation()
  return (
    <ErrorModal
      open={open}
      title={t('client.debt.title')}
      message={t('client.debt.message')}
      fix={{ label: t('client.debt.pay'), to: '/client/credit' }}
      onDismiss={onDismiss}
    />
  )
}
