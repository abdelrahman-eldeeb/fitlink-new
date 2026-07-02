import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'

const COACH_NAV = [
  { to: '/coach/home', label: 'Home', icon: '🏠' },
  { to: '/coach/availability', label: 'Slots', icon: '🗓️' },
  { to: '/coach/bookings', label: 'Bookings', icon: '📅' },
  { to: '/coach/jobs', label: 'Jobs', icon: '🏋️' },
  { to: '/coach/invitations', label: 'Invites', icon: '✉️' },
  { to: '/coach/profile', label: 'Profile', icon: '👤' },
]

export function CoachLayout() {
  return (
    <div className="app-shell">
      <div className="flex-1 pb-2">
        <Outlet />
      </div>
      <BottomNav items={COACH_NAV} />
    </div>
  )
}
