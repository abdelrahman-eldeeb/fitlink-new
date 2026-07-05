import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { HomeIcon, ExploreIcon, CalendarIcon, ProfileIcon } from '../components/Icons'

const CLIENT_NAV = [
  { to: '/client/home',     label: 'Home',     icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/client/explore',  label: 'Explore',  icon: (a: boolean) => <ExploreIcon active={a} /> },
  { to: '/client/bookings', label: 'Bookings', icon: (a: boolean) => <CalendarIcon active={a} /> },
  { to: '/client/profile',  label: 'Profile',  icon: (a: boolean) => <ProfileIcon active={a} /> },
]

export function ClientLayout() {
  return (
    <div className="min-h-screen">
      <Outlet />
      <BottomNav items={CLIENT_NAV} />
    </div>
  )
}
