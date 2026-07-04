import { NavLink } from 'react-router-dom'

export interface NavItem {
  to: string
  label: string
  // Accepts either a render function (new format) or a plain string/node
  // (old emoji format) — both work so layouts don't need to be in sync.
  icon: ((active: boolean) => React.ReactNode) | React.ReactNode
}

function renderIcon(icon: NavItem['icon'], active: boolean): React.ReactNode {
  return typeof icon === 'function' ? icon(active) : icon
}

export function BottomNav({ items }: { items: NavItem[] }) {
  return (
    <nav className="sticky bottom-0 left-0 right-0 bg-white border-t border-ink-100 flex justify-around items-center py-2 px-1">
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
              {renderIcon(item.icon, isActive)}
              {item.label}
            </>
          )}
        </NavLink>
      ))}
    </nav>
  )
}
