import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { PostSessionPrompt } from '../components/PostSessionPrompt'
import {
  HomeIcon, ClockIcon, CalendarIcon,
  BriefcaseIcon, UsersIcon, ProfileIcon,
} from '../components/Icons'
import { useAuth } from '../context/AuthContext'
import { usePostSessionPrompt } from '../hooks/usePostSessionPrompt'
import { bookingsApi } from '../api/bookings'

const COACH_NAV = [
  { to: '/coach/home',         label: 'Home',    icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/coach/availability', label: 'Slots',   icon: (a: boolean) => <ClockIcon active={a} /> },
  { to: '/coach/bookings',     label: 'Bookings',icon: (a: boolean) => <CalendarIcon active={a} /> },
  { to: '/coach/clients',      label: 'Clients', icon: (a: boolean) => <UsersIcon active={a} /> },
  { to: '/coach/hiring',       label: 'Hiring',  icon: (a: boolean) => <BriefcaseIcon active={a} /> },
  { to: '/coach/profile',      label: 'Profile', icon: (a: boolean) => <ProfileIcon active={a} /> },
]

export function CoachLayout() {
  const { profileId } = useAuth()
  const prompt = usePostSessionPrompt(profileId, 'fitlink_coach_session_done', bookingsApi.listForCoach, 'COACH')

  return (
    <div className="app-shell">
      <div className="app-scroll flex-1 pb-2 overflow-y-auto">
        <Outlet />
      </div>
      <BottomNav items={COACH_NAV} />
      <PostSessionPrompt {...prompt} />
    </div>
  )
}
