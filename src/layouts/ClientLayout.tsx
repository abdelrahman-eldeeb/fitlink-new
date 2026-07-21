import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { PostSessionPrompt } from '../components/PostSessionPrompt'
import { HomeIcon, ExploreIcon, CalendarIcon, ProfileIcon } from '../components/Icons'
import { useAuth } from '../context/AuthContext'
import { usePostSessionPrompt } from '../hooks/usePostSessionPrompt'
import { bookingsApi } from '../api/bookings'

const CLIENT_NAV = [
  { to: '/client/home',     label: 'Home',     icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/client/explore',  label: 'Explore',  icon: (a: boolean) => <ExploreIcon active={a} /> },
  { to: '/client/bookings', label: 'Bookings', icon: (a: boolean) => <CalendarIcon active={a} /> },
  { to: '/client/profile',  label: 'Profile',  icon: (a: boolean) => <ProfileIcon active={a} /> },
]

export function ClientLayout() {
  const { profileId } = useAuth()
  const prompt = usePostSessionPrompt(profileId, 'fitlink_session_done', bookingsApi.listForClient, 'CLIENT')

  return (
    <div className="min-h-screen">
      <Outlet />
      <BottomNav items={CLIENT_NAV} />
      <PostSessionPrompt {...prompt} />
    </div>
  )
}
