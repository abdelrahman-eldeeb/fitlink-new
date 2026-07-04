import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { HomeIcon, UsersIcon, EnvelopeIcon, GridIcon, BuildingIcon } from '../components/Icons'

const GYM_NAV = [
  { to: '/gym/home',        label: 'Home',    icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/gym/positions',   label: 'Hiring',  icon: (a: boolean) => <UsersIcon active={a} /> },
  { to: '/gym/invitations', label: 'Invite',  icon: (a: boolean) => <EnvelopeIcon active={a} /> },
  { to: '/gym/classes',     label: 'Classes', icon: (a: boolean) => <GridIcon active={a} /> },
  { to: '/gym/profile',     label: 'Profile', icon: (a: boolean) => <BuildingIcon active={a} /> },
]

export function GymLayout() {
  return (
    <div className="app-shell">
      <div className="flex-1 pb-2 overflow-y-auto">
        <Outlet />
      </div>
      <BottomNav items={GYM_NAV} />
    </div>
  )
}
