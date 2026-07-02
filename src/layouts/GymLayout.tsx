import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'

const GYM_NAV = [
  { to: '/gym/home', label: 'Home', icon: '🏠' },
  { to: '/gym/positions', label: 'Hiring', icon: '🧑‍🏫' },
  { to: '/gym/invitations', label: 'Invite', icon: '✉️' },
  { to: '/gym/classes', label: 'Classes', icon: '🗂️' },
  { to: '/gym/profile', label: 'Profile', icon: '🏢' },
]

export function GymLayout() {
  return (
    <div className="app-shell">
      <div className="flex-1 pb-2">
        <Outlet />
      </div>
      <BottomNav items={GYM_NAV} />
    </div>
  )
}
