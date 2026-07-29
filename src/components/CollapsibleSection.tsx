import { useState } from 'react'
import { ChevronDown } from 'lucide-react'
import { Card } from './Card'

/** A single tappable dropdown section for a profile page — keeps a page's
 *  fields out of one continuous flat block by letting the viewer expand
 *  only the section(s) they care about. */
export function CollapsibleSection({
  title, icon, defaultOpen = false, children,
}: {
  title: string
  icon?: React.ReactNode
  defaultOpen?: boolean
  children: React.ReactNode
}) {
  const [open, setOpen] = useState(defaultOpen)
  return (
    <Card padded={false} className="overflow-hidden">
      <button
        type="button"
        onClick={() => setOpen(v => !v)}
        className="w-full flex items-center justify-between px-4 py-3.5 text-left"
      >
        <span className="font-semibold text-ink-900 inline-flex items-center gap-2">
          {icon}{title}
        </span>
        <ChevronDown className={`w-4 h-4 text-ink-400 transition-transform ${open ? 'rotate-180' : ''}`} />
      </button>
      {open && (
        <div className="px-4 pb-4 pt-0 border-t border-ink-100">
          {children}
        </div>
      )}
    </Card>
  )
}
