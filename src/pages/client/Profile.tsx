import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { ClipboardList, Wallet, Gift, Mail, Hourglass, Apple, Flag, QrCode, Coins, MessageSquare } from 'lucide-react'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TopHeader } from '../../components/TopHeader'
import { ThemeToggle } from '../../components/ThemeToggle'
import { LanguageToggle } from '../../components/LanguageToggle'
import { ActiveSessions } from '../../components/ActiveSessions'
import { ChartIcon, WalletIcon, ProfileIcon, ChevronRightIcon } from '../../components/Icons'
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

  return (
    <div className="pb-6">
      <TopHeader title={t('client.profile.title')} showBack={false} />
      <div className="px-5 space-y-4">

        {/* Avatar + info */}
        <Link to="/client/edit-profile" className="flex items-center gap-4 py-1">
          <FitAvatar avatarKey={avatarKey} size={64} rounded="squircle" />
          <div className="flex-1 min-w-0">
            <p className="text-lg font-bold text-ink-900 truncate">{user?.fullName}</p>
            <p className="text-sm text-ink-500 truncate">{user?.email}</p>
          </div>
          <ChevronRightIcon />
        </Link>

        {/* My sections */}
        <div className="space-y-2">
          <Link to="/client/edit-profile">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <ProfileIcon active size={20} />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.myProfile.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.myProfile.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          {/* The only way to the client's QR codes — the scan that makes a
              held payment sendable by admin, opens the gym door and earns points.
              The screen existed from 2026-08-25 with no link to it. */}
          <Link to="/client/passes">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <QrCode className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.passes.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.passes.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/health">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <ChartIcon active size={20} />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.myProgress.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.myProgress.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/diet">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <Apple className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.diet.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.diet.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          {/* My Bookings lived here as well as in the bottom nav, which is on
              every client screen — two doors to the same page, one of them
              buried. The nav tab is the one that stays. */}

          <Link to="/client/reports">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <Flag className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.reports.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.reports.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/tokens">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <Coins className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('tokens.title')}</p>
                <p className="text-xs text-ink-500">
                  {tokenBalance == null ? t('tokens.profileSubtitle') : t('tokens.count', { count: tokenBalance })}
                </p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/credit">
            <Card className={`flex items-center gap-3 hover:shadow-card-md transition-shadow ${
              (creditBalance ?? 0) < 0 ? 'border border-red-100 bg-red-50' : ''
            }`}>
              <div className={`w-10 h-10 rounded-2xl flex items-center justify-center flex-shrink-0 ${
                (creditBalance ?? 0) < 0 ? 'bg-red-100' : 'bg-surface-tint-1'
              }`}>
                <WalletIcon active size={20} />
              </div>
              <div className="flex-1">
                <p className={`font-semibold ${(creditBalance ?? 0) < 0 ? 'text-red-700' : 'text-ink-900'}`}>
                  {t('client.profile.myCredit.title')}
                </p>
                <p className={`text-xs ${(creditBalance ?? 0) < 0 ? 'text-red-600' : 'text-ink-500'}`}>
                  {creditBalance == null ? t('client.profile.myCredit.subtitle')
                    : (creditBalance) < 0 ? t('client.profile.myCredit.owing', { amount: fmt.egp(creditBalance) })
                    : fmt.egp(creditBalance)}
                </p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/messages">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <MessageSquare className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('messages.title')}</p>
                <p className="text-xs text-ink-500">{t('messages.menuSubtitleClient')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/packages">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <ClipboardList className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.myPackages.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.myPackages.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/memberships">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <Wallet className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.myMemberships.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.myMemberships.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/inquiries">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <Mail className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.inquiries.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.inquiries.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/waitlist">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <Hourglass className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.waitlist.title')}</p>
                <p className="text-xs text-ink-500">{t('client.profile.waitlist.subtitle')}</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/referrals">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <Gift className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">{t('client.profile.loyalty.title')}</p>
                <p className="text-xs text-ink-500">
                  {loyaltyPoints == null
                    ? t('client.profile.loyalty.subtitle')
                    : t('client.profile.loyalty.points', { count: loyaltyPoints })}
                </p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

        </div>

        <LanguageToggle />
        <ThemeToggle />
        <ActiveSessions />

        <Button variant="ghost" fullWidth onClick={logout}>
          {t('common.signOut')}
        </Button>
      </div>
    </div>
  )
}
