import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Coins, Gift } from 'lucide-react'
import { Card } from '../../components/Card'
import { TopHeader } from '../../components/TopHeader'
import { WalletIcon, ChevronRightIcon } from '../../components/Icons'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { referralApi } from '../../api/referral'
import { tokensApi } from '../../api/tokens'
import { useFormat } from '../../lib/format'

/**
 * Wallet: the client's three balances in one place — FitLink Tokens, My Credit
 * and loyalty points. Each row opens the screen that was already there for it
 * (buying Tokens, paying off what is owed, sharing the referral link); this
 * page only gathers them. A balance that fails to load just shows its row
 * without a number.
 */
export function ClientWallet() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user, profileId } = useAuth()
  const [creditBalance, setCreditBalance] = useState<number | null>(null)
  const [loyaltyPoints, setLoyaltyPoints] = useState<number | null>(null)
  const [tokenBalance, setTokenBalance] = useState<number | null>(null)

  useEffect(() => {
    if (!user) return
    usersApi.getClientProfile(user.id).then(p => setCreditBalance(p.creditBalance)).catch(() => {})
  }, [user])

  useEffect(() => {
    if (!profileId) return
    referralApi.getSummary(profileId).then(s => setLoyaltyPoints(s.loyaltyPoints)).catch(() => {})
    tokensApi.wallet(profileId).then(w => setTokenBalance(w.balance)).catch(() => {})
  }, [profileId])

  const owing = (creditBalance ?? 0) < 0

  return (
    <div className="pb-6">
      <TopHeader title={t('client.profile.wallet.title')} subtitle={t('client.profile.wallet.subtitle')} />
      <div className="px-5 space-y-2">
        <WalletRow to="/client/tokens" icon={<Coins className="w-5 h-5 text-brand" />}
          title={t('tokens.title')} hint={t('tokens.profileSubtitle')}
          value={tokenBalance == null ? null : t('tokens.count', { count: tokenBalance })} />

        {/* Owing blocks booking — the row says so in red, as Profile used to. */}
        <WalletRow to="/client/credit" warn={owing} icon={<WalletIcon active size={20} />}
          title={t('client.profile.myCredit.title')}
          hint={t(owing ? 'client.profile.wallet.owingHint' : 'client.profile.myCredit.subtitle')}
          value={creditBalance == null ? null : fmt.egp(creditBalance)} />

        <WalletRow to="/client/referrals" icon={<Gift className="w-5 h-5 text-brand" />}
          title={t('client.profile.loyalty.title')} hint={t('client.profile.loyalty.subtitle')}
          value={loyaltyPoints == null ? null : t('client.profile.loyalty.points', { count: loyaltyPoints })} />
      </div>
    </div>
  )
}

function WalletRow({ to, icon, title, hint, value, warn = false }: {
  to: string
  icon: React.ReactNode
  title: string
  hint: string
  value: string | null
  warn?: boolean
}) {
  return (
    <Link to={to}>
      <Card className={`flex items-center gap-3 hover:shadow-card-md transition-shadow ${warn ? 'border border-red-100 bg-red-50' : ''}`}>
        <div className={`w-10 h-10 rounded-2xl flex items-center justify-center flex-shrink-0 ${warn ? 'bg-red-100' : 'bg-surface-tint-1'}`}>
          {icon}
        </div>
        <div className="flex-1 min-w-0">
          <p className={`font-semibold ${warn ? 'text-red-700' : 'text-ink-900'}`}>{title}</p>
          {value != null && (
            <p className={`text-lg font-bold leading-tight ${warn ? 'text-red-700' : 'text-ink-900'}`}><bdi>{value}</bdi></p>
          )}
          <p className={`text-xs ${warn ? 'text-red-600' : 'text-ink-500'}`}>{hint}</p>
        </div>
        <ChevronRightIcon />
      </Card>
    </Link>
  )
}
