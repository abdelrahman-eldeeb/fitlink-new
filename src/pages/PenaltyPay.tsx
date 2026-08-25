import { useLocation, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { CardPaymentScreen } from '../components/CardPaymentScreen'
import { useAuth } from '../context/AuthContext'
import { penaltyApi } from '../api/penalty'

/**
 * Settling a coach's or a gym's penalty balance, through the same card screen
 * a client's session or class goes through.
 *
 * One component for both because nothing differs but which endpoint clears the
 * balance — and both land back on the profile they came from, where the balance
 * that sent them here is shown.
 */
export function PenaltyPay({ payer }: { payer: 'COACH' | 'GYM' }) {
  const { t } = useTranslation()
  const { profileId } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()

  // The amount comes from the page that already had it on screen. Debt is held
  // as a negative balance, so what is owed is its size.
  const owed = Math.abs(Number((location.state as { owed?: number } | null)?.owed ?? 0))
  const profilePath = payer === 'COACH' ? '/coach/profile' : '/gym/profile'

  async function handlePay() {
    if (!profileId) return
    if (payer === 'COACH') await penaltyApi.payOffCoach(profileId)
    else await penaltyApi.payOffGym(profileId)
    navigate(profilePath, { replace: true })
  }

  return (
    <CardPaymentScreen
      title={t('penaltyPay.title')}
      description={t('client.pay.payingOff')}
      label={t('penaltyPay.label')}
      amount={owed}
      onPay={handlePay}
    />
  )
}
