import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { ClipboardList, Mail, Flag } from 'lucide-react'
import { MetricStrip, SectionLabel } from '../../components/CoachUI'
import { Button } from '../../components/Button'
import { TopHeader } from '../../components/TopHeader'
import { ThemeToggle } from '../../components/ThemeToggle'
import { LanguageToggle } from '../../components/LanguageToggle'
import { ChartIcon, WalletIcon, ChevronRightIcon } from '../../components/Icons'
import { FitAvatar } from '../../components/FitAvatar'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { referralApi } from '../../api/referral'
import { tokensApi } from '../../api/tokens'
import { useFormat } from '../../lib/format'

export function ClientProfile() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user, profileId, logout } = useAuth()
  const [creditBalance, setCreditBalance] = useState<number | null>(null)
  const [loyaltyPoints, setLoyaltyPoints] = useState<number | null>(null)
  const [tokenBalance, setTokenBalance] = useState<number | null>(null)
  const [avatarKey, setAvatarKey] = useState<string | null>(null)

  useEffect(() => {
    if (!user) return
    usersApi.getClientProfile(user.id).then(p => { setCreditBalance(p.creditBalance); setAvatarKey(p.avatarKey ?? null) }).catch(() => {})
  }, [user])

  useEffect(() => {
    if (!profileId) return
    referralApi.getSummary(profileId).then(s => setLoyaltyPoints(s.loyaltyPoints)).catch(() => {})
    tokensApi.wallet(profileId).then(w => setTokenBalance(w.balance)).catch(() => {})
  }, [profileId])

  const owing = (creditBalance ?? 0) < 0

  return (
    <div className="pb-6">
      <TopHeader title={t('client.profile.title')} showBack={false} />
      <div className="px-5">

        {/* Who you are first, then what you hold, then the doors. */}
        <Link to="/client/edit-profile" className="flex items-center gap-4 py-1 active:opacity-70">
          <FitAvatar avatarKey={avatarKey} size={72} rounded="squircle" />
          <div className="flex-1 min-w-0">
            <p className="text-h2 text-ink-900 truncate">{user?.fullName}</p>
            <p className="text-caption text-ink-500 truncate mt-0.5">{user?.email}</p>
          </div>
          <ChevronRightIcon />
        </Link>

        <Link to="/client/wallet" className="block mt-6 py-4 border-y border-ink-100 active:opacity-70">
          <MetricStrip size="m" items={[
            { label: t('tokens.unit'), value: tokenBalance ?? '–' },
            { label: t('client.profile.pointsLabel'), value: loyaltyPoints ?? '–' },
            { label: t('client.profile.creditLabel'), value: creditBalance == null ? '–' : fmt.egpWhole(creditBalance) },
          ]} />
        </Link>

        {/* My sections. My Profile is the name row above; My passes is on
            Home (shown whenever there is a pass on it); My diet is inside My
            Progress; Waitlist is a tab of Bookings; Messages sit inside My
            bundles, next to the packages they belong to. */}
        <SectionLabel className="mt-8">{t('client.profile.sectionMine')}</SectionLabel>
        <div className="divide-y divide-ink-100">
          <MenuRow to="/client/health" icon={<ChartIcon active size={20} />}
            title={t('client.profile.myProgress.title')} subtitle={t('client.profile.myProgress.subtitle')} />

          <MenuRow to="/client/packages" icon={<ClipboardList className="w-5 h-5 text-brand" />}
            title={t('client.profile.bundles.title')} subtitle={t('client.profile.bundles.subtitle')} />

          {/* Tokens, My Credit and loyalty points behind one door. A negative
              credit balance blocks booking, so the row still turns red and
              says what is owed rather than hiding it one screen deeper. */}
          <MenuRow to="/client/wallet" warn={owing}
            icon={<WalletIcon active size={20} />}
            title={t('client.profile.wallet.title')}
            subtitle={owing ? t('client.profile.myCredit.owing', { amount: fmt.egp(creditBalance ?? 0) })
              : tokenBalance == null || loyaltyPoints == null ? t('client.profile.wallet.subtitle')
              : `${t('tokens.count', { count: tokenBalance })} · ${t('client.profile.loyalty.points', { count: loyaltyPoints })}`} />

          {/* My Bookings lived here as well as in the bottom nav, which is on
              every client screen — two doors to the same page, one of them
              buried. The nav tab is the one that stays. */}

          <MenuRow to="/client/inquiries" icon={<Mail className="w-5 h-5 text-brand" />}
            title={t('client.profile.inquiries.title')} subtitle={t('client.profile.inquiries.subtitle')} />

          <MenuRow to="/client/reports" icon={<Flag className="w-5 h-5 text-brand" />}
            title={t('client.profile.reports.title')} subtitle={t('client.profile.reports.subtitle')} />
        </div>

        <SectionLabel className="mt-8">{t('client.profile.sectionSettings')}</SectionLabel>
        <div className="divide-y divide-ink-100">
          <LanguageToggle bare />
          <ThemeToggle bare />
        </div>

        <Button variant="ghost" fullWidth onClick={logout} className="mt-6">
          {t('common.signOut')}
        </Button>
      </div>
    </div>
  )
}

function MenuRow({ to, icon, title, subtitle, warn = false }: {
  to: string
  icon: React.ReactNode
  title: string
  subtitle: string
  warn?: boolean
}) {
  return (
    <Link to={to} className="flex items-center gap-3 py-3.5 active:opacity-70">
      <div className={`w-10 h-10 rounded-2xl flex items-center justify-center flex-shrink-0 ${warn ? 'bg-red-100' : 'bg-surface-tint-1'}`}>
        {icon}
      </div>
      <div className="flex-1 min-w-0">
        <p className={`text-[15px] font-semibold ${warn ? 'text-red-700' : 'text-ink-900'}`}>{title}</p>
        <p className={`text-xs mt-0.5 ${warn ? 'text-red-600' : 'text-ink-500'}`}>{subtitle}</p>
      </div>
      <ChevronRightIcon />
    </Link>
  )
}
