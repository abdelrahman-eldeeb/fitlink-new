import { Outlet } from 'react-router-dom'
import { BottomNav } from '../components/BottomNav'
import { HomeIcon, UsersIcon, DocumentIcon, ShieldCheckIcon, BuildingIcon, ScaleIcon } from '../components/Icons'
import { QrCode } from 'lucide-react'

const ADMIN_NAV = [
  { to: '/admin/dashboard', label: 'Overview',  icon: (a: boolean) => <HomeIcon active={a} /> },
  { to: '/admin/users',     label: 'Users',     icon: (a: boolean) => <UsersIcon active={a} /> },
  { to: '/admin/documents', label: 'Docs',      icon: (a: boolean) => <DocumentIcon active={a} /> },
  { to: '/admin/coaches',   label: 'Coaches',   icon: (a: boolean) => <ShieldCheckIcon active={a} /> },
  { to: '/admin/gyms',      label: 'Gyms',      icon: (a: boolean) => <BuildingIcon active={a} /> },
  { to: '/admin/disputes',  label: 'Disputes',  icon: (a: boolean) => <ScaleIcon active={a} /> },
  // The QR tab is also where escrow lives — money the platform holds until the
  // booked coach or gym scans the client's code and admin sends it (Send money)
  // — so it earns a place in the bar rather than a sub-page.
  { to: '/admin/qr-codes',  label: 'QR',        icon: (a: boolean) => <QrCode className={`w-6 h-6 ${a ? 'text-brand' : 'text-ink-500'}`} /> },
]

export function AdminLayout() {
  return (
    <div className="app-shell">
      <div className="app-scroll flex-1 pb-2 overflow-y-auto">
        <Outlet />
      </div>
      <BottomNav items={ADMIN_NAV} />
    </div>
  )
}
