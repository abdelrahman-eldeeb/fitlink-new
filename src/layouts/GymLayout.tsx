import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { GymClassPrompt } from '../components/GymClassPrompt'
import { HomeIcon, UsersIcon, GridIcon, WalletIcon, BuildingIcon } from '../components/Icons'
import { useAuth } from '../context/AuthContext'
import { useGymClassPrompt } from '../hooks/useGymClassPrompt'

// Hiring and Sessions are tabs inside Coaches — all three are the same
// question (who works here) and one nav entry is enough for it.
const GYM_NAV = [
  { to: '/gym/home',        label: 'Home',    icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/gym/coaches',     label: 'Coaches', icon: (a: boolean) => <UsersIcon active={a} /> },
  { to: '/gym/classes',     label: 'Classes', icon: (a: boolean) => <GridIcon active={a} /> },
  { to: '/gym/memberships', label: 'Members', icon: (a: boolean) => <WalletIcon active={a} /> },
  { to: '/gym/profile',     label: 'Profile', icon: (a: boolean) => <BuildingIcon active={a} /> },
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
