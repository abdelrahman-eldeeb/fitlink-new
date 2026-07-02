import { NavLink } from 'react-router-dom'

export interface NavItem {
  to: string
  label: string
  icon: string // single emoji/glyph - keeps this dependency-free, no icon library needed
}

export function BottomNav({ items }: { items: NavItem[] }) {
  return (
    <nav className="sticky bottom-0 left-0 right-0 bg-white border-t border-ink-100 flex justify-around py-2 px-1">
      {items.map((item) => (
        <NavLink
          key={item.to}
          to={item.to}
          className={({ isActive }) =>
            `flex flex-col items-center gap-1 px-3 py-1.5 rounded-xl text-xs font-medium ${
              isActive ? 'text-teal-700' : 'text-ink-500'
            }`
          }
        >
          <span className="text-lg leading-none">{item.icon}</span>
          {item.label}
        </NavLink>
      ))}
    </nav>
  )
}
