import { useRef, useState } from 'react'
import { NavLink, useLocation, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'

export interface NavItem {
  to: string
  /** Translation key, e.g. 'nav.home'. Preferred — takes precedence over `label`. */
  labelKey?: string
  /** Literal English label, for the admin nav which is not localised. */
  label?: string
  icon: ((active: boolean) => React.ReactNode) | React.ReactNode
}

function renderIcon(icon: NavItem['icon'], active: boolean): React.ReactNode {
  return typeof icon === 'function' ? icon(active) : icon
}

/** The floating bar's height and its gap above the screen edge (it clears the
 *  iOS home indicator and the Android gesture bar). Shared with anything that
 *  floats above the bar, such as the FitLink AI companion. */
export const GLASS_NAV_HEIGHT = 64
export const GLASS_NAV_BOTTOM = 'max(12px, env(safe-area-inset-bottom))'
/** Distance from the screen's bottom edge to the top of the glass bar. */
export const GLASS_NAV_TOP = `calc(${GLASS_NAV_BOTTOM} + ${GLASS_NAV_HEIGHT}px)`

/** Horizontal travel that turns a touch on the bar into a swipe, not a tap. */
const SWIPE_CLAIM_PX = 8

/**
 * A floating glass tab bar. A frosted lens sits behind the current tab and
 * glides to the next one; dragging along the bar carries the lens under the
 * finger, lighting up the tab beneath it, and letting go opens that tab — the
 * swipe-across-the-tabs gesture Instagram's bar has. A plain tap still works.
 */
export function BottomNav({ items, variant = 'glass' }: {
  items: NavItem[]
  /** 'docked' (coach, 2026-10-02): a quiet bar attached to the bottom edge, a
   *  hairline above it and a small tinted mark behind the current icon — no
   *  floating card, no lens. */
  variant?: 'glass' | 'docked'
}) {
  return variant === 'docked' ? <DockedNav items={items} /> : <GlassNav items={items} />
}

function GlassNav({ items }: { items: NavItem[] }) {
  const { t } = useTranslation()
  const { pathname } = useLocation()
  const navigate = useNavigate()
  const barRef = useRef<HTMLDivElement>(null)
  const drag = useRef<{ id: number; x: number; claimed: boolean } | null>(null)
  // While dragging: the lens's position as a fraction of the bar (0 = first
  // tab's slot), following the finger. Null when at rest on the current tab.
  const [dragPos, setDragPos] = useState<number | null>(null)
  const swallowClick = useRef(false)

  // Same rule as NavLink's own active state: the tab's path or anything under it.
  const current = items.findIndex(i => pathname === i.to || pathname.startsWith(`${i.to}/`))
  const n = items.length

  /** Which slot (fractional) a pointer x falls on, in reading order. */
  function slotAt(clientX: number): number {
    const rect = barRef.current!.getBoundingClientRect()
    const rtl = getComputedStyle(barRef.current!).direction === 'rtl'
    const along = rtl ? rect.right - clientX : clientX - rect.left
    return Math.min(n - 1, Math.max(0, along / (rect.width / n) - 0.5))
  }

  function onPointerDown(e: React.PointerEvent) {
    if (e.pointerType === 'mouse' && e.button !== 0) return
    drag.current = { id: e.pointerId, x: e.clientX, claimed: false }
  }

  function onPointerMove(e: React.PointerEvent) {
    const d = drag.current
    if (!d || d.id !== e.pointerId) return
    if (!d.claimed) {
      if (Math.abs(e.clientX - d.x) < SWIPE_CLAIM_PX) return
      d.claimed = true
      e.currentTarget.setPointerCapture(e.pointerId)
    }
    const pos = slotAt(e.clientX)
    if (dragPos != null && Math.round(pos) !== Math.round(dragPos)) {
      // A tick as the lens crosses into the next tab, where the device has one.
      navigator.vibrate?.(6)
    }
    setDragPos(pos)
  }

  function onPointerEnd(e: React.PointerEvent) {
    const d = drag.current
    if (!d || d.id !== e.pointerId) return
    drag.current = null
    if (!d.claimed) return
    // The release would otherwise land as a click on whichever tab it ends over.
    swallowClick.current = true
    const target = Math.round(slotAt(e.clientX))
    setDragPos(null)
    if (e.type === 'pointerup' && target !== current) navigate(items[target].to)
  }

  const lensSlot = dragPos ?? current
  const lit = dragPos != null ? Math.round(dragPos) : current

  return (
    <>
      {/* Spacer so content can scroll clear of the floating bar: its height,
          its gap above the screen edge, and the home-indicator inset. */}
      <div style={{ height: 'calc(64px + 12px + env(safe-area-inset-bottom))' }} />

      <nav
        className="fixed inset-x-0 z-50 max-w-[430px] mx-auto px-3"
        /* Floats clear of the iOS home indicator and the Android gesture bar. */
        style={{ bottom: GLASS_NAV_BOTTOM }}
      >
        <div
          ref={barRef}
          onPointerDown={onPointerDown}
          onPointerMove={onPointerMove}
          onPointerUp={onPointerEnd}
          onPointerCancel={onPointerEnd}
          onClickCapture={e => {
            if (swallowClick.current) {
              swallowClick.current = false
              e.preventDefault()
              e.stopPropagation()
            }
          }}
          className="relative flex items-stretch h-16 p-1.5 rounded-[28px] select-none
                     border border-white/60 dark:border-white/10
                     shadow-[0_10px_30px_-10px_rgba(15,23,42,0.35)]
                     backdrop-blur-xl backdrop-saturate-150"
          style={{
            background: 'color-mix(in srgb, var(--color-surface) 62%, transparent)',
            // Vertical page scrolling stays the browser's; the bar takes sideways drags.
            touchAction: 'pan-y',
          }}
        >
          {current >= 0 || dragPos != null ? (
            <span
              aria-hidden
              className={`absolute inset-y-1.5 rounded-[22px] bg-surface-tint-1
                          border border-white/70 dark:border-white/10
                          shadow-[inset_0_1px_0_rgba(255,255,255,0.5),0_4px_14px_-6px_rgba(0,115,120,0.45)]
                          ${dragPos != null ? '' : 'transition-[inset-inline-start] duration-300 ease-[cubic-bezier(0.34,1.4,0.64,1)] motion-reduce:transition-none'}`}
              style={{
                width: `calc((100% - 12px) / ${n})`,
                insetInlineStart: `calc(6px + (100% - 12px) / ${n} * ${lensSlot})`,
              }}
            />
          ) : null}

          {items.map((item, i) => (
            <NavLink
              key={item.to}
              to={item.to}
              draggable={false}
              /* min-h/min-w 44px is the iOS HIG minimum. */
              className={`relative z-10 flex-1 min-w-[44px] flex flex-col items-center justify-center gap-0.5
                          rounded-[22px] font-medium transition-[color,transform] duration-200
                          ${n > 5 ? 'text-[10px]' : 'text-[11px]'}
                          ${i === lit ? 'text-brand scale-105' : 'text-ink-500'}`}
            >
              {renderIcon(item.icon, i === lit)}
              <span className="truncate max-w-full px-0.5">{item.labelKey ? t(item.labelKey) : item.label}</span>
            </NavLink>
          ))}
        </div>
      </nav>
    </>
  )
}

function DockedNav({ items }: { items: NavItem[] }) {
  const { t } = useTranslation()
  const { pathname } = useLocation()
  const current = items.findIndex(i => pathname === i.to || pathname.startsWith(`${i.to}/`))
  return (
    <>
      <div style={{ height: 'calc(62px + env(safe-area-inset-bottom))' }} />
      <nav className="fixed inset-x-0 bottom-0 z-50 max-w-[430px] mx-auto border-t border-ink-100
                      backdrop-blur-xl backdrop-saturate-150"
        style={{
          background: 'color-mix(in srgb, var(--color-surface) 88%, transparent)',
          paddingBottom: 'env(safe-area-inset-bottom)',
        }}>
        <div className="flex h-[62px] px-1">
          {items.map((item, i) => {
            const on = i === current
            return (
              <NavLink key={item.to} to={item.to}
                className={`flex-1 min-w-[44px] flex flex-col items-center justify-center gap-1 font-semibold
                            ${items.length > 5 ? 'text-[10px]' : 'text-[11px]'} ${on ? 'text-brand' : 'text-ink-500'}`}>
                <span className={`h-7 w-12 rounded-full flex items-center justify-center transition-colors duration-200 ${
                  on ? 'bg-surface-tint-1' : ''}`}>
                  {renderIcon(item.icon, on)}
                </span>
                <span className="truncate max-w-full px-0.5">{item.labelKey ? t(item.labelKey) : item.label}</span>
              </NavLink>
            )
          })}
        </div>
      </nav>
    </>
  )
}
