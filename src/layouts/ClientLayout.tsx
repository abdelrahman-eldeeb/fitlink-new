import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { HomeIcon, ExploreIcon, CalendarIcon, ProfileIcon } from '../components/Icons'

// Progress is now accessible from inside the Profile page —
// removing it as a top-level nav item gives more space.
const CLIENT_NAV = [
  { to: '/client/home',     label: 'Home',     icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/client/explore',  label: 'Explore',  icon: (a: boolean) => <ExploreIcon active={a} /> },
  { to: '/client/bookings', label: 'Bookings', icon: (a: boolean) => <CalendarIcon active={a} /> },
  { to: '/client/profile',  label: 'Profile',  icon: (a: boolean) => <ProfileIcon active={a} /> },
]

export function ClientLayout() {
  return (
    <div className="app-shell">
      <div className="flex-1 overflow-y-auto">
        <Outlet />
      </div>
      <BottomNav items={CLIENT_NAV} />
    </div>
  )
}
