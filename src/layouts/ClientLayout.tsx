import { Outlet, useLocation } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { FitLinkAI } from '../components/ai/FitLinkAI'
import { PostSessionPrompt } from '../components/PostSessionPrompt'
import { HomeIcon, ExploreIcon, CalendarIcon, ProfileIcon } from '../components/Icons'
import { useAuth } from '../context/AuthContext'
import { usePostSessionPrompt } from '../hooks/usePostSessionPrompt'
import { bookingsApi } from '../api/bookings'

const CLIENT_NAV = [
  { to: '/client/home',     labelKey: 'nav.home',     icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/client/explore',  labelKey: 'nav.explore',  icon: (a: boolean) => <ExploreIcon active={a} /> },
  { to: '/client/bookings', labelKey: 'nav.bookings', icon: (a: boolean) => <CalendarIcon active={a} /> },
  { to: '/client/profile',  labelKey: 'nav.profile',  icon: (a: boolean) => <ProfileIcon active={a} /> },
]

const NAV_ROOTS = CLIENT_NAV.map(i => i.to)

export function ClientLayout() {
  const { profileId } = useAuth()
  const { pathname } = useLocation()

  // The nav is fixed and z-50, so on a nested page (a coach's profile opened
  // from Explore, say) it both covers content and offers no way back to where
  // you came from. Those pages drop it and use TopHeader's back button instead.
  const isNavRoot = NAV_ROOTS.includes(pathname)
  const prompt = usePostSessionPrompt(profileId, 'fitlink_session_done', bookingsApi.listForClient, 'CLIENT')

  return (
    /* Same fixed-height phone shell as the coach/gym/admin layouts — this one
       was still on min-h-screen, so client pages ran full-bleed on desktop and
       used 100vh, which is wrong on mobile Safari once the address bar hides. */
    <div className="app-shell">
      <div className="app-scroll flex-1 pb-2 overflow-y-auto">
        <Outlet />
      </div>
      {isNavRoot && <BottomNav items={CLIENT_NAV} />}
      <FitLinkAI />
      <PostSessionPrompt {...prompt} />
    </div>
  )
}
