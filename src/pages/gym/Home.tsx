import { useEffect, useState } from 'react'
import { Link } from 'react-router-dom'
import { ClipboardList, CalendarClock, Shuffle, TrendingUp, Users2, View } from 'lucide-react'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { Card } from '../../components/Card'
import { Badge, statusTone } from '../../components/Badge'
import { SkeletonList } from '../../components/Skeleton'
import {
  UsersIcon,
  GridIcon,
  BuildingIcon,
  CalendarIcon,
  WalletIcon,
} from '../../components/Icons'
import type { GymResponse } from '../../types'

function QuickAction({
  to,
  label,
  children,
}: {
  to: string
  label: string
  children: React.ReactNode
}) {
  return (
    <Link
      to={to}
      className="flex flex-col items-center gap-2 p-3 rounded-card bg-white shadow-card hover:shadow-card-md transition-shadow"
    >
      <div className="w-10 h-10 rounded-2xl bg-teal-50 flex items-center justify-center">
        {children}
      </div>
      <span className="text-[10px] font-medium text-ink-700 text-center leading-tight">{label}</span>
    </Link>
  )
}

export function GymHome() {
  const { profileId } = useAuth()
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [openPositions, setOpenPositions] = useState(0)

  useEffect(() => {
    if (!profileId) return
    gymsApi.getById(profileId).then(setGym)
    gymsApi.listPositionsForGym(profileId).then((p) =>
      setOpenPositions(p.filter((x) => x.status === 'OPEN').length)
    )
  }, [profileId])

  if (!gym) return <div className="px-5 pt-6"><SkeletonList rows={3} /></div>

  return (
    <div className="pb-4">
      <div className="px-5 pt-6 pb-2">
        <p className="text-sm text-ink-500">Gym Dashboard</p>
        <div className="flex items-center gap-2 mt-1">
          <h1 className="text-xl font-bold text-ink-900">{gym.businessName}</h1>
          <Badge tone={statusTone(gym.approvalStatus)}>{gym.approvalStatus}</Badge>
        </div>
      </div>

      {gym.approvalStatus !== 'APPROVED' && (
        <div className="px-5 mt-2">
          <Card className="border-amber-200 bg-amber-50">
            <p className="text-sm font-semibold text-amber-700">Awaiting admin approval</p>
            <p className="text-xs text-amber-700 mt-1">
              Your gym won't appear in client search until approved.
            </p>
          </Card>
        </div>
      )}

      {/* Stats */}
      <div className="px-5 grid grid-cols-2 gap-3 mt-5">
        <Card>
          <p className="text-2xl font-bold text-ink-900">{openPositions}</p>
          <p className="text-xs text-ink-500">Open Positions</p>
        </Card>
        <Card>
          <p className="text-2xl font-bold text-teal-600 truncate">{gym.city}</p>
          <p className="text-xs text-ink-500">Location</p>
        </Card>
      </div>

      {/* Quick Actions */}
      <div className="px-5 mt-6">
        <p className="font-bold text-ink-900 mb-3">Quick Actions</p>
        <div className="grid grid-cols-3 gap-3">
          <QuickAction to="/gym/positions" label="Post Position">
            <UsersIcon active size={22} />
          </QuickAction>
          <QuickAction to="/gym/classes" label="Schedule Class">
            <CalendarIcon active size={22} />
          </QuickAction>
          <QuickAction to="/gym/browse-coaches" label="Browse Coaches">
            <GridIcon active size={22} />
          </QuickAction>
          <QuickAction to="/gym/profile" label="Gym Profile">
            <BuildingIcon active size={22} />
          </QuickAction>
          <QuickAction to="/gym/memberships" label="Memberships">
            <WalletIcon active size={22} />
          </QuickAction>
          <QuickAction to="/gym/packages" label="Coach Packages">
            <ClipboardList className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/gym/sessions" label="Book a Session">
            <CalendarClock className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/gym/pending-assignments" label="Random Assignments">
            <Shuffle className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/gym/revenue" label="Revenue">
            <TrendingUp className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/gym/attendance" label="Attendance">
            <Users2 className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
          <QuickAction to="/gym/tour" label="360° Tour">
            <View className="w-[22px] h-[22px] text-teal-600" />
          </QuickAction>
        </div>
      </div>
    </div>
  )
}
