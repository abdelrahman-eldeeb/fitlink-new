import { useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Check } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { useToast } from '../../components/Toast'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { WalletIcon } from '../../components/Icons'
import { PenaltyChargesList } from '../../components/PenaltyChargesList'
import { ErrorBanner } from '../../components/Spinner'
import { SectionBody } from '../../components/SectionBody'
import { Skeleton, SkeletonRows } from '../../components/Skeleton'
import { useSection } from '../../lib/useSection'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { penaltyApi } from '../../api/penalty'
import type { PenaltyChargeResponse } from '../../types'

export function ClientCredit() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user, profileId } = useAuth()
  const navigate = useNavigate()


  /* The balance and the penalty history came from two endpoints behind one
     Promise.all, so the balance card — the reason people open this page — waited
     on the charge list, and either failing hid both. */
  const balanceSection = useSection(
    () => (user ? usersApi.getClientProfile(user.id).then(p => p.creditBalance) : null),
    [user],
    null as number | null,
    t('client.credit.balanceFailed'),
  )
  const chargesSection = useSection(
    () => (profileId ? penaltyApi.listCharges(profileId) : null),
    [profileId],
    [] as PenaltyChargeResponse[],
    t('client.credit.historyFailed'),
  )

  const charges = chargesSection.data
  const { showToast } = useToast()
  const [redeeming, setRedeeming] = useState(false)
  /* The section owns the fetched balance, so a redemption that has landed is
     held here rather than refetching just to see the zero it already returned. */
  const [redeemedTo, setRedeemedTo] = useState<number | null>(null)

  const creditBalance = redeemedTo ?? balanceSection.data
  const owed = (creditBalance ?? 0) < 0
  const redeemable = (creditBalance ?? 0) > 0

  /** Simulated cash-out, the same one coaches and gyms have. */
  async function handleRedeem() {
    if (!profileId) return
    setRedeeming(true)
    try {
      const res = await penaltyApi.redeemClientCredit(profileId)
      setRedeemedTo(res.balance)
      showToast(t('client.credit.redeemed'))
    } catch (e: any) {
      showToast(e?.message || t('client.credit.redeemFailed'), 'error')
    } finally {
      setRedeeming(false)
    }
  }

  /**
   * Hands off to the same card screen a session or a class goes through.
   *
   * It used to settle inline behind a Visa/Cash chooser, which offered a cash
   * option the server has never accepted — a penalty is card-only, there being
   * no desk to hand a fee to. One channel, one screen, and the charge is only
   * cleared once the payment goes through.
   */
  function goToPayment() {
    if (!profileId) return
    navigate('/client/pay/penalty', {
      state: {
        pendingPenalty: { clientProfileId: profileId },
        displayPrice: Math.abs(creditBalance ?? 0),
        sessionLabel: t('client.credit.outstandingFee'),
      },
    })
  }

  return (
    <div>
      <TopHeader title={t('client.profile.myCredit.title')} />
      <div className="px-5 pb-8 space-y-4">

        <SectionBody section={balanceSection} skeleton={
          <Card className="flex flex-col items-center gap-3 py-8">
            <Skeleton className="w-14 h-14 rounded-full" />
            <Skeleton className="h-3 w-24 rounded-full" />
            <Skeleton className="h-7 w-32 rounded-lg" />
          </Card>
        }>
        <Card className="flex flex-col items-center text-center py-8">
          <div className={`w-14 h-14 rounded-full flex items-center justify-center mb-3 ${
            owed ? 'bg-red-50' : 'bg-surface-tint-1'
          }`}>
            <WalletIcon active size={26} />
          </div>
          <p className="text-sm text-ink-500">{t(owed ? 'client.credit.amountOwed' : 'client.credit.availableBalance')}</p>
          <p className={`text-3xl font-bold mt-1 ${owed ? 'text-red-600' : 'text-brand'}`}>
            {fmt.egp(creditBalance)}
          </p>
          {owed && (
            <Button className="mt-4" onClick={goToPayment}>
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> {t('gym.profile.payNow')}
              </span>
            </Button>
          )}
          {redeemable && (
            <>
              <Button className="mt-4 px-8" loading={redeeming} onClick={handleRedeem}>
                {redeeming ? t('client.credit.redeeming') : t('client.credit.redeem')}
              </Button>
              {/* Unlike a coach or a gym, a client has a second use for this
                  money, so say what redeeming costs them before they do it. */}
              <p className="text-xs text-ink-500 mt-3 max-w-[16rem]">
                Pays the balance out. You can also leave it here and put it
                toward a booking at checkout.
              </p>
            </>
          )}
        </Card>
        </SectionBody>

        <Card>
          <p className="text-sm text-ink-700">
            {t(owed ? 'client.credit.explainerOwed' : 'client.credit.explainerCredit')}
          </p>
        </Card>

        <SectionBody section={chargesSection} skeleton={<SkeletonRows rows={3} />}>
          {user && <PenaltyChargesList charges={charges} userId={user.id} />}
        </SectionBody>
      </div>

    </div>
  )
}
