import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { HomeIcon, ExploreIcon, CalendarIcon, ChartIcon, ProfileIcon } from '../components/Icons'

const CLIENT_NAV = [
  { to: '/client/home',     label: 'Home',     icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/client/explore',  label: 'Explore',  icon: (a: boolean) => <ExploreIcon active={a} /> },
  { to: '/client/bookings', label: 'Bookings', icon: (a: boolean) => <CalendarIcon active={a} /> },
  { to: '/client/health',   label: 'Progress', icon: (a: boolean) => <ChartIcon active={a} /> },
  { to: '/client/profile',  label: 'Profile',  icon: (a: boolean) => <ProfileIcon active={a} /> },
]

export function ClientLayout() {
  return (
    <div className="app-shell">
      <div className="flex-1 pb-2 overflow-y-auto">
        <Outlet />
      </div>
      <BottomNav items={CLIENT_NAV} />
    </div>
  )
}
