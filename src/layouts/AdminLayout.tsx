import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'

const ADMIN_NAV = [
  { to: '/admin/dashboard', label: 'Overview', icon: '🏠' },
  { to: '/admin/users', label: 'Users', icon: '👤' },
  { to: '/admin/documents', label: 'Docs', icon: '📄' },
  { to: '/admin/coaches', label: 'Coaches', icon: '🧑‍🏫' },
  { to: '/admin/gyms', label: 'Gyms', icon: '🏢' },
  { to: '/admin/disputes', label: 'Disputes', icon: '⚖️' },
]

export function AdminLayout() {
  return (
    <div className="app-shell">
      <div className="flex-1 pb-2">
        <Outlet />
      </div>
      <BottomNav items={ADMIN_NAV} />
    </div>
  )
}
