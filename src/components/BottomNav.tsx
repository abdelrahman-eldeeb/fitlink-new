import { NavLink } from 'react-router-dom'

export interface NavItem {
  to: string
  label: string
  icon: ((active: boolean) => React.ReactNode) | React.ReactNode
}

function renderIcon(icon: NavItem['icon'], active: boolean): React.ReactNode {
  return typeof icon === 'function' ? icon(active) : icon
}

export function BottomNav({ items }: { items: NavItem[] }) {
  return (
    <>
      {/* Spacer so content doesn't hide behind the fixed nav */}
      <div className="h-16" />

      <nav className="fixed bottom-0 left-0 right-0 z-50 bg-white border-t border-ink-100
                      flex justify-around items-center py-2 px-1
                      max-w-[430px] mx-auto">
        {items.map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            className={({ isActive }) =>
              `flex flex-col items-center gap-0.5 px-3 py-1.5 rounded-2xl
               text-[11px] font-medium transition-colors ${
                isActive ? 'text-teal-600' : 'text-ink-400'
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
    </>
  )
}
