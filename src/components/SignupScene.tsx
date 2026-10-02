import { useEffect, useState } from 'react'
import { useLocation } from 'react-router-dom'
import { JoinArt, JOIN_BLUR_PX, panelFor, type JoinRole } from './JoinArt'
import { useLightStatusBarText } from '../lib/statusBar'

/**
 * A sign-up page's frame: its role's panel of the "Looking for…" picture
 * covers the background, and the form rides a sheet over it.
 *
 * Arriving from Welcome's role picker (`state.fromRoles`), the picture is
 * already on screen zoomed to exactly this frame, so only the sheet moves — it
 * slides up. Opened any other way (a refresh, the Google sign-up hand-off) the
 * page simply appears settled.
 */
export function SignupScene({ role, children }: { role: JoinRole; children: React.ReactNode }) {
  const location = useLocation()
  const fromRoles = (location.state as { fromRoles?: boolean } | null)?.fromRoles === true
  const [settled, setSettled] = useState(!fromRoles)

  useEffect(() => {
    if (settled) return
    // Two frames: the first paints the sheet off-screen, so the second has a
    // starting point to transition from.
    let inner = 0
    const outer = requestAnimationFrame(() => {
      inner = requestAnimationFrame(() => setSettled(true))
    })
    return () => {
      cancelAnimationFrame(outer)
      cancelAnimationFrame(inner)
    }
  }, [settled])

  // The photo runs under the iOS status bar.
  useLightStatusBarText()

  return (
    <div className="app-page relative" style={{ background: 'transparent' }}>
      <div
        aria-hidden
        className="fixed inset-y-0 left-1/2 -translate-x-1/2 w-full max-w-[430px] overflow-hidden bg-black"
      >
        <JoinArt
          frame={panelFor(role).frame}
          className="absolute inset-0 w-full h-full"
          style={{ filter: `blur(${JOIN_BLUR_PX}px)`, transform: 'scale(1.06)' }}
        />
        <div className="absolute inset-0 bg-black/25" />
      </div>
      {/* Keeps the status bar's light text readable once the sheet scrolls
          under it; zero height outside the notched phones. */}
      <div
        aria-hidden
        className="fixed top-0 left-1/2 -translate-x-1/2 w-full max-w-[430px] z-20 bg-black/45"
        style={{ height: 'env(safe-area-inset-top)' }}
      />

      {/* The photo shows clearly above the sheet. */}
      <div style={{ height: '28vh' }} />

      <div
        className="relative min-h-[72vh] rounded-t-[28px] shadow-card-md
                   transition-transform duration-500 ease-out motion-reduce:transition-none"
        style={{
          background: 'color-mix(in srgb, var(--color-surface) 88%, transparent)',
          transform: settled ? 'none' : 'translateY(100%)',
        }}
      >
        {children}
      </div>
    </div>
  )
}
