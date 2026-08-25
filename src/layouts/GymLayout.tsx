import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { GymClassPrompt } from '../components/GymClassPrompt'
import { HomeIcon, UsersIcon, GridIcon, WalletIcon, BuildingIcon } from '../components/Icons'
import { useAuth } from '../context/AuthContext'
import { useGymClassPrompt } from '../hooks/useGymClassPrompt'

// Hiring and Sessions are tabs inside Coaches — all three are the same
// question (who works here) and one nav entry is enough for it.
const GYM_NAV = [
  { to: '/gym/home',        labelKey: 'nav.home',    icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/gym/coaches',     labelKey: 'nav.coaches', icon: (a: boolean) => <UsersIcon active={a} /> },
  { to: '/gym/classes',     labelKey: 'nav.classes', icon: (a: boolean) => <GridIcon active={a} /> },
  { to: '/gym/memberships', labelKey: 'nav.members', icon: (a: boolean) => <WalletIcon active={a} /> },
  { to: '/gym/profile',     labelKey: 'nav.profile', icon: (a: boolean) => <BuildingIcon active={a} /> },
]

export function GymLayout() {
  const { profileId } = useAuth()
  const prompt = useGymClassPrompt(profileId)

  return (
    <div className="app-shell">
      <div className="app-scroll flex-1 pb-2 overflow-y-auto">
        <Outlet />
      </div>
      <BottomNav items={GYM_NAV} />
      <GymClassPrompt {...prompt} />
    </div>
  )
}
