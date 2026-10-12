import { Outlet, useLocation } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { FitLinkAI } from '../components/ai/FitLinkAI'
import { PostSessionPrompt } from '../components/PostSessionPrompt'
import {
  HomeIcon, ClockIcon, CalendarIcon,
  BriefcaseIcon, UsersIcon, ProfileIcon,
} from '../components/Icons'
import { useAuth } from '../context/AuthContext'
import { usePostSessionPrompt } from '../hooks/usePostSessionPrompt'
import { bookingsApi } from '../api/bookings'

const COACH_NAV = [
  { to: '/coach/home',         labelKey: 'nav.home',    icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/coach/availability', labelKey: 'nav.slots',   icon: (a: boolean) => <ClockIcon active={a} /> },
  { to: '/coach/bookings',     labelKey: 'nav.bookings',icon: (a: boolean) => <CalendarIcon active={a} /> },
  { to: '/coach/clients',      labelKey: 'nav.clients', icon: (a: boolean) => <UsersIcon active={a} /> },
  { to: '/coach/hiring',       labelKey: 'nav.hiring',  icon: (a: boolean) => <BriefcaseIcon active={a} /> },
  { to: '/coach/profile',      labelKey: 'nav.profile', icon: (a: boolean) => <ProfileIcon active={a} /> },
]

const NAV_ROOTS = COACH_NAV.map(i => i.to)

export function CoachLayout() {
  const { profileId } = useAuth()
  const location = useLocation()
  // Same rule as the client: the bar is for the tab screens only. Nested pages
  // use TopHeader's Back instead. A sub-view kept in history state on a tab's
  // own path (Profile → Specialties, Slots → Working hours) counts as nested,
  // since on the client those are separate pages.
  const isNavRoot = NAV_ROOTS.includes(location.pathname)
    && !(location.state as { view?: string } | null)?.view
  const prompt = usePostSessionPrompt(profileId, 'fitlink_coach_session_done', bookingsApi.listForCoach, 'COACH')

  return (
    <div className="app-shell">
      <div className="app-scroll flex-1 pb-2 overflow-y-auto">
        <Outlet />
      </div>
      {isNavRoot && <BottomNav items={COACH_NAV} />}
      <FitLinkAI />
      <PostSessionPrompt {...prompt} />
    </div>
  )
}
