import { NavLink } from 'react-router-dom'

export interface NavItem {
  to: string
  label: string
  /** Render function receives active state so icon can switch color */
  icon: (active: boolean) => React.ReactNode
}

export function BottomNav({ items }: { items: NavItem[] }) {
  return (
    <nav className="sticky bottom-0 left-0 right-0 bg-white border-t border-ink-100 flex justify-around items-center py-2 px-1 safe-area-inset-bottom">
      {items.map((item) => (
        <NavLink
          key={item.to}
          to={item.to}
          className={({ isActive }) =>
            `flex flex-col items-center gap-1 px-3 py-1.5 rounded-2xl text-[11px] font-medium transition-colors ${
              isActive ? 'text-teal-600' : 'text-ink-500'
            }`
          }
        >
          {({ isActive }) => (
            <>
              {item.icon(isActive)}
              {item.label}
            </>
          )}
        </NavLink>
      ))}
    </nav>
  )
}
