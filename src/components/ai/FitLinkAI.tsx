import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { GLASS_NAV_TOP } from '../BottomNav'
import { FitLinkMascot, type MascotMood } from './FitLinkMascot'
import { FitLinkAIChat } from './FitLinkAIChat'
import { showsCompanion, type AiEntity } from '../../lib/ai/entities'
import { conversation } from '../../lib/ai/conversation'
import { showcase } from '../../lib/ai/showcase/store'

/** The greeting shows once per app launch (a reload or a fresh start), never
 *  again on navigation or scrolling. In memory on purpose. */
let greetedThisLaunch = false

const GREETING_DELAY_MS = 900
const GREETING_SHOWN_MS = 6000
/** Long enough for the tap reaction to read before the panel covers it. */
const REACTION_MS = 280

/**
 * FitLink AI's floating companion, mounted by the client, coach and gym
 * layouts. It renders only on the signed-in role's own home page and picks
 * the entity from that role.
 *
 * It sits inside the layout's `.app-shell` (100dvh, overflow hidden, the page
 * scrolls in `.app-scroll` beneath it), absolutely placed: fixed to the
 * viewport while the page scrolls, kept within the 430 px phone column on a
 * desktop, taking no layout space. Its bottom edge clears the glass tab bar
 * by `GLASS_NAV_TOP` (the bar's own height and inset) plus a gap. z-40: under
 * the tab bar and every dialog.
 */
export function FitLinkAI() {
  const { user } = useAuth()
  const { pathname } = useLocation()
  const entity = showsCompanion(user?.role, pathname)
  if (!entity || !user) return null
  return <Companion entity={entity} owner={`${user.id}:${entity}`} />
}

function Companion({ entity, owner }: { entity: AiEntity; owner: string }) {
  const { t } = useTranslation()
  const [open, setOpen] = useState(false)
  const [mood, setMood] = useState<MascotMood>('idle')
  const [greeting, setGreeting] = useState(false)
  const timers = useRef<number[]>([])
  const opening = useRef(false)
  const buttonRef = useRef<HTMLButtonElement>(null)

  // A different account or role never sees the previous one's conversation.
  useEffect(() => { conversation.useOwner(owner); showcase.useOwner(owner) }, [owner])

  function later(fn: () => void, ms: number) {
    timers.current.push(window.setTimeout(fn, ms))
  }
  function clearTimers() {
    timers.current.forEach(id => window.clearTimeout(id))
    timers.current = []
  }
  useEffect(() => clearTimers, [])

  useEffect(() => {
    if (greetedThisLaunch) return
    const show = window.setTimeout(() => { greetedThisLaunch = true; setGreeting(true) }, GREETING_DELAY_MS)
    return () => window.clearTimeout(show)
  }, [])

  // The greeting leaves on its own, or as soon as the user scrolls the page.
  useEffect(() => {
    if (!greeting) return
    const hide = window.setTimeout(() => setGreeting(false), GREETING_SHOWN_MS)
    const onScroll = () => setGreeting(false)
    document.addEventListener('scroll', onScroll, { capture: true, passive: true })
    return () => {
      window.clearTimeout(hide)
      document.removeEventListener('scroll', onScroll, { capture: true })
    }
  }, [greeting])

  function openChat() {
    if (open || opening.current) return
    opening.current = true
    setGreeting(false)
    clearTimers()
    setMood('happy')
    later(() => { opening.current = false; setOpen(true) }, REACTION_MS)
    later(() => setMood('chat'), 720)
  }

  function closeChat(clearDraft: boolean) {
    if (clearDraft) conversation.setDraft('')
    clearTimers()
    setOpen(false)
    // Back to the companion for keyboard and screen-reader users (Safari never
    // focuses a tapped button, so the dialog's own restore has nothing to go to).
    buttonRef.current?.focus({ preventScroll: true })
    setMood('settle')
    later(() => setMood('idle'), 520)
  }

  return (
    <>
      <div
        className="absolute z-40 pointer-events-none"
        style={{
          right: 'calc(8px + env(safe-area-inset-right))',
          bottom: `calc(${GLASS_NAV_TOP} + 4px)`,
        }}
      >
        {greeting && (
          <button
            type="button"
            tabIndex={-1}
            onClick={openChat}
            className="fl-ai-bubble-in pointer-events-auto absolute bottom-[86px] right-[66px] w-max max-w-[190px]
                       rounded-card border bg-surface px-3.5 py-2 text-start shadow-card-md"
          >
            <span className="block text-[13px] font-semibold text-ink-900">{t('ai.greeting.title')}</span>
            <span className="block text-[13px] text-ink-500">{t('ai.greeting.body')}</span>
            {/* Tail toward the companion. */}
            <span aria-hidden="true"
              className="absolute -bottom-[6px] right-5 h-3 w-3 rotate-45 border-b border-r bg-surface" />
          </button>
        )}
        <button
          ref={buttonRef}
          type="button"
          onClick={openChat}
          aria-label={t('ai.open')}
          aria-haspopup="dialog"
          aria-expanded={open}
          className="fl-ai-btn pointer-events-auto block rounded-full focus-visible:outline-none
                     focus-visible:ring-2 focus-visible:ring-border-brand"
        >
          <FitLinkMascot mood={open && mood !== 'happy' ? 'chat' : mood} size={96} />
        </button>
      </div>

      {open && (
        <FitLinkAIChat entity={entity} onMinimize={() => closeChat(false)} onClose={() => closeChat(true)} />
      )}
    </>
  )
}
