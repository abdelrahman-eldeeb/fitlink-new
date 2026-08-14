import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { ClipboardList, Wallet, Gift, Mail, Hourglass, Dumbbell } from 'lucide-react'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TopHeader } from '../../components/TopHeader'
import { ThemeToggle } from '../../components/ThemeToggle'
import { ChartIcon, CalendarIcon, WalletIcon, ProfileIcon, ChevronRightIcon } from '../../components/Icons'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { referralApi } from '../../api/referral'

function formatEGP(amount: number | null | undefined) {
  return `EGP ${(amount ?? 0).toFixed(2)}`
}

export function ClientProfile() {
  const { user, profileId, logout } = useAuth()
  const [creditBalance, setCreditBalance] = useState<number | null>(null)
  const [loyaltyPoints, setLoyaltyPoints] = useState<number | null>(null)

  useEffect(() => {
    if (!user) return
    usersApi.getClientProfile(user.id).then(p => setCreditBalance(p.creditBalance)).catch(() => {})
  }, [user])

  useEffect(() => {
    if (!profileId) return
    referralApi.getSummary(profileId).then(s => setLoyaltyPoints(s.loyaltyPoints)).catch(() => {})
  }, [profileId])

  return (
    <div className="pb-6">
      <TopHeader title="Profile" showBack={false} />
      <div className="px-5 space-y-4">

        {/* Avatar + info */}
        <Card className="flex items-center gap-4">
          <div className="w-14 h-14 rounded-full bg-surface-tint-2 flex items-center justify-center text-xl font-bold text-brand flex-shrink-0">
            {user?.fullName.charAt(0)}
          </div>
          <div className="flex-1 min-w-0">
            <p className="font-semibold text-ink-900 truncate">{user?.fullName}</p>
            <p className="text-sm text-ink-500 truncate">{user?.email}</p>
          </div>
        </Card>

        {/* My sections */}
        <div className="space-y-2">
          <Link to="/client/edit-profile">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <ProfileIcon active size={20} />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">My Profile</p>
                <p className="text-xs text-ink-500">Personal details</p>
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
                <p className="font-semibold text-ink-900">My Progress</p>
                <p className="text-xs text-ink-500">Health metrics, weight, notes</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/workouts">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <Dumbbell className="w-5 h-5 text-brand" />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">Completed Workouts</p>
                <p className="text-xs text-ink-500">Log what you actually did each session</p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

          <Link to="/client/bookings">
            <Card className="flex items-center gap-3 hover:shadow-card-md transition-shadow">
              <div className="w-10 h-10 rounded-2xl bg-surface-tint-1 flex items-center justify-center flex-shrink-0">
                <CalendarIcon active size={20} />
              </div>
              <div className="flex-1">
                <p className="font-semibold text-ink-900">My Bookings</p>
                <p className="text-xs text-ink-500">Upcoming and past sessions</p>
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
                  My Credit
                </p>
                <p className={`text-xs ${(creditBalance ?? 0) < 0 ? 'text-red-600' : 'text-ink-500'}`}>
                  {creditBalance == null ? 'Refunds redeemed to your balance'
                    : (creditBalance) < 0 ? `${formatEGP(creditBalance)} — pay to unblock bookings`
                    : formatEGP(creditBalance)}
                </p>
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
                <p className="font-semibold text-ink-900">My Packages</p>
                <p className="text-xs text-ink-500">Session bundles and time-based access</p>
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
                <p className="font-semibold text-ink-900">My Memberships</p>
                <p className="text-xs text-ink-500">Gym membership access</p>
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
                <p className="font-semibold text-ink-900">Inquiries</p>
                <p className="text-xs text-ink-500">Coaches who've reached out to you</p>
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
                <p className="font-semibold text-ink-900">Waitlist</p>
                <p className="text-xs text-ink-500">Slots and classes you're waiting on</p>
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
                <p className="font-semibold text-ink-900">Loyalty Points</p>
                <p className="text-xs text-ink-500">
                  {loyaltyPoints == null ? 'Share your link, earn points' : `${loyaltyPoints} loyalty points`}
                </p>
              </div>
              <ChevronRightIcon />
            </Card>
          </Link>

        </div>

        <ThemeToggle />

        <Button variant="ghost" fullWidth onClick={logout}>
          Sign Out
        </Button>
      </div>
    </div>
  )
}
