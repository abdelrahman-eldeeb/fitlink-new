import type { ReactNode } from 'react'

/**
 * One way to pay, as a tile in a checkout's method row — card, Tokens, a
 * package or a membership. The same tile every checkout already drew by hand,
 * pulled out when Tokens made it the fourth copy.
 */
export function PayMethodButton({ selected, onClick, icon, label, hint }: {
  selected: boolean
  onClick: () => void
  icon: ReactNode
  label: string
  hint?: string
}) {
  return (
    <button type="button" onClick={onClick} aria-pressed={selected}
      className={`flex-1 min-w-[6.5rem] flex flex-col items-center gap-1 py-3 px-2 rounded-card border-2
                  transition-colors ${selected ? 'border-border-brand bg-surface-tint-1' : 'border-ink-200'}`}>
      {icon}
      <span className={`text-sm font-semibold ${selected ? 'text-brand' : 'text-ink-900'}`}>{label}</span>
      {hint && <span className="text-xs text-ink-500 text-center">{hint}</span>}
    </button>
  )
}
