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
      {/* Spacer so content doesn't hide behind the fixed nav. Matches the nav's
          own height including the home-indicator inset it pads itself with. */}
      <div className="h-16" style={{ paddingBottom: 'env(safe-area-inset-bottom)' }} />

      <nav
        className="fixed bottom-0 left-0 right-0 z-50 bg-white border-t border-ink-100
                   flex justify-around items-stretch px-1 pt-1
                   max-w-[430px] mx-auto"
        /* Lifts the row clear of the iOS home indicator and the Android gesture
           bar; falls back to the normal 8px on devices without either. */
        style={{ paddingBottom: 'max(0.5rem, env(safe-area-inset-bottom))' }}
      >
        {items.map((item) => (
          <NavLink
            key={item.to}
            to={item.to}
            /* min-h-[44px]/min-w-[44px] is the iOS HIG minimum; Android's
               Material minimum is 48dp, which the 48px row height satisfies. */
            className={({ isActive }) =>
              `flex flex-col items-center justify-center gap-0.5 px-2 py-1.5
               min-h-[44px] min-w-[44px] flex-1 rounded-2xl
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
