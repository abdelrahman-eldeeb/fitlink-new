import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'

const CLIENT_NAV = [
  { to: '/client/home', label: 'Home', icon: '🏠' },
  { to: '/client/explore', label: 'Explore', icon: '🔍' },
  { to: '/client/bookings', label: 'Bookings', icon: '📅' },
  { to: '/client/health', label: 'Progress', icon: '📊' },
  { to: '/client/profile', label: 'Profile', icon: '👤' },
]

export function ClientLayout() {
  return (
    <div className="app-shell">
      <div className="flex-1 pb-2">
        <Outlet />
      </div>
      <BottomNav items={CLIENT_NAV} />
    </div>
  )
}
