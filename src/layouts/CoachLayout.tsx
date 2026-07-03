import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import {
  HomeIcon, ClockIcon, CalendarIcon,
  BriefcaseIcon, EnvelopeIcon, ProfileIcon,
} from '../components/Icons'

const COACH_NAV = [
  { to: '/coach/home',         label: 'Home',    icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/coach/availability', label: 'Slots',   icon: (a: boolean) => <ClockIcon active={a} /> },
  { to: '/coach/bookings',     label: 'Bookings',icon: (a: boolean) => <CalendarIcon active={a} /> },
  { to: '/coach/jobs',         label: 'Jobs',    icon: (a: boolean) => <BriefcaseIcon active={a} /> },
  { to: '/coach/invitations',  label: 'Invites', icon: (a: boolean) => <EnvelopeIcon active={a} /> },
  { to: '/coach/profile',      label: 'Profile', icon: (a: boolean) => <ProfileIcon active={a} /> },
]

export function CoachLayout() {
  return (
    <div className="app-shell">
      <div className="flex-1 pb-2 overflow-y-auto">
        <Outlet />
      </div>
      <BottomNav items={COACH_NAV} />
    </div>
  )
}
