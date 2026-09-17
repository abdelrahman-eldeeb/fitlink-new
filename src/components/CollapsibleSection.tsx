import { useEffect, useId, useRef, useState } from 'react'
import { ChevronDown } from 'lucide-react'
import { Card } from './Card'

/** A single tappable dropdown section for a profile page — keeps a page's
 *  fields out of one continuous flat block by letting the viewer expand
 *  only the section(s) they care about.
 *
 *  Pass `open` + `onOpenChange` to drive it from outside. That is what lets an
 *  empty state ("No packages yet") own a button that opens the create form
 *  sitting collapsed further up the same page — without it, the empty state
 *  can only describe the next step and leave the user to hunt for it. */
export function CollapsibleSection({
  title, icon, defaultOpen = false, open: controlledOpen, onOpenChange, children,
}: {
  title: string
  icon?: React.ReactNode
  defaultOpen?: boolean
  open?: boolean
  onOpenChange?: (open: boolean) => void
  children: React.ReactNode
}) {
  const [uncontrolledOpen, setUncontrolledOpen] = useState(defaultOpen)
  const sectionRef = useRef<HTMLDivElement>(null)
  const wasOpen = useRef(false)
  const panelId = useId()
  const isControlled = controlledOpen !== undefined
  const open = isControlled ? controlledOpen : uncontrolledOpen

  function toggle() {
    const next = !open
    if (!isControlled) setUncontrolledOpen(next)
    onOpenChange?.(next)
  }

  useEffect(() => {
    // Opened from elsewhere on the page, the section can be well off-screen —
    // an expanding form nobody can see reads as a button that did nothing.
    if (isControlled && open && !wasOpen.current) {
      sectionRef.current?.scrollIntoView({ behavior: 'smooth', block: 'start' })
    }
    wasOpen.current = open
  }, [open, isControlled])

  return (
    <div ref={sectionRef}>
      <Card padded={false} className="overflow-hidden">
        {/* Without aria-expanded a screen reader heard the same button whether
            the section was open or shut (coach click-through, 2026-09-15). The
            panel only exists while open, so aria-controls only points at it
            then. */}
        <button
          type="button"
          onClick={toggle}
          aria-expanded={open}
          aria-controls={open ? panelId : undefined}
          className="w-full flex items-center justify-between px-4 py-3.5 text-start"
        >
          <span className="font-semibold text-ink-900 inline-flex items-center gap-2">
            {icon}{title}
          </span>
          <ChevronDown aria-hidden="true"
            className={`w-4 h-4 text-ink-400 transition-transform ${open ? 'rotate-180' : ''}`} />
        </button>
        {open && (
          <div id={panelId} className="px-4 pb-4 pt-0 border-t border-ink-100">
            {children}
          </div>
        )}
      </Card>
    </div>
  )
}
