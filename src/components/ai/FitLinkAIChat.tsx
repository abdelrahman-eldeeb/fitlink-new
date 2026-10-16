import { useEffect, useId, useLayoutEffect, useMemo, useRef, useState, useSyncExternalStore } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate } from 'react-router-dom'
import { AlertCircle, ArrowUp, ChevronRight, Info, LayoutGrid, Maximize2, MessageCircle, Minimize2, Minus, X } from 'lucide-react'
import { Dialog } from '../Dialog'
import { FitLinkMascot } from './FitLinkMascot'
import { AI_ENTITIES, type AiEntity } from '../../lib/ai/entities'
import { buildAiContext } from '../../lib/ai/context'
import { conversation, type AssistantPart, type ChatMessage } from '../../lib/ai/conversation'
import { showcase } from '../../lib/ai/showcase/store'
import { Showcase } from './showcase/Showcase'
import { useShowcase } from './showcase/kit'

export function useConversation() {
  return useSyncExternalStore(conversation.subscribe, conversation.get)
}

/** How much of the layout viewport the on-screen keyboard covers (mobile
 *  Safari; in the iOS app the web view itself shrinks and this stays 0). */
function useKeyboardInset(): number {
  const [inset, setInset] = useState(0)
  useEffect(() => {
    const vv = window.visualViewport
    if (!vv) return
    const update = () => setInset(Math.max(0, Math.round(window.innerHeight - vv.height - vv.offsetTop)))
    update()
    vv.addEventListener('resize', update)
    vv.addEventListener('scroll', update)
    return () => {
      vv.removeEventListener('resize', update)
      vv.removeEventListener('scroll', update)
    }
  }, [])
  return inset
}

/**
 * The FitLink AI chat, shared by client, coach and gym (the entity picks the
 * welcome line and the suggestions). Compact: a panel sliding out from the
 * companion's corner over a dimmed page. Full screen: the whole app viewport.
 * The page behind is never navigated or re-rendered, so its scroll position
 * stays where it was.
 *
 * Minimize keeps everything, including an unsent message. Close keeps the
 * conversation but clears the unsent message. "Start over" clears both.
 */
export function FitLinkAIChat({ entity, onMinimize, onClose }: {
  entity: AiEntity
  onMinimize: () => void
  onClose: () => void
}) {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const state = useConversation()
  const show = useShowcase()
  const exploring = show.view.screen !== 'chat'
  const full = state.mode === 'full'
  const keyboard = useKeyboardInset()
  const config = AI_ENTITIES[entity]
  const context = useMemo(() => buildAiContext(entity, pathname), [entity, pathname])
  const inputId = useId()
  const listRef = useRef<HTMLDivElement>(null)
  const inputRef = useRef<HTMLTextAreaElement>(null)
  const nearBottom = useRef(true)
  // A phone keyboard has its own Send/Return; Enter there makes a new line.
  const coarse = useMemo(() => window.matchMedia?.('(pointer: coarse)').matches ?? false, [])

  function send(text: string) {
    void conversation.send(text, context)
  }

  // Follow the conversation: always after the user's own message, and for a
  // reply only if they were not scrolled up reading older messages.
  const last = state.messages[state.messages.length - 1]
  useEffect(() => {
    const el = listRef.current
    if (!el) return
    if (last?.role === 'user' || nearBottom.current) el.scrollTo({ top: el.scrollHeight, behavior: 'smooth' })
  }, [state.messages.length, state.busy, last?.role])

  useLayoutEffect(() => {
    const el = inputRef.current
    if (!el) return
    el.style.height = 'auto'
    el.style.height = `${Math.min(el.scrollHeight, 120)}px`
    el.style.overflowY = el.scrollHeight > 120 ? 'auto' : 'hidden'
  }, [state.draft, full])

  function openLink(to: string) {
    onMinimize()
    navigate(to)
  }

  const panelStyle: React.CSSProperties = full
    ? { paddingTop: 'env(safe-area-inset-top)', paddingBottom: keyboard ? keyboard : 'env(safe-area-inset-bottom)' }
    : {
        left: 'calc(12px + env(safe-area-inset-left))',
        right: 'calc(10px + env(safe-area-inset-right))',
        top: 'calc(env(safe-area-inset-top) + 56px)',
        bottom: keyboard ? keyboard + 10 : 'calc(10px + env(safe-area-inset-bottom))',
      }

  return (
    <Dialog label={t('ai.name')} onClose={onMinimize} className="absolute inset-0">
      {!full && <div className="absolute inset-0 bg-black/40 fl-fade-in" onClick={onMinimize} aria-hidden="true" />}
      <section
        className={full
          ? 'absolute inset-0 flex flex-col bg-surface fl-fade-in'
          : 'absolute flex flex-col bg-surface rounded-sheet border shadow-card-md overflow-hidden fl-ai-panel-in'}
        style={panelStyle}
      >
        <header className="flex items-center gap-2.5 ps-3 pe-1 py-2 border-b">
          <span className="shrink-0"><FitLinkMascot mood={state.busy ? 'thinking' : 'chat'} size={38} /></span>
          <div className="min-w-0 flex-1">
            <h2 className="text-h3 text-ink-900 truncate">{t('ai.name')}</h2>
            <p className="text-caption text-ink-500 line-clamp-2">{t('ai.tagline')}</p>
          </div>
          <div className="flex shrink-0">
            {!show.presenting && (
              <HeaderButton label={exploring ? t('ai.explore.backToChat') : t('ai.explore.open')}
                onClick={() => showcase.go(exploring ? { screen: 'chat' } : { screen: 'overview' })}>
                {exploring ? <MessageCircle size={18} /> : <LayoutGrid size={18} />}
              </HeaderButton>
            )}
            <HeaderButton label={full ? t('ai.restore') : t('ai.expand')}
              onClick={() => conversation.setMode(full ? 'compact' : 'full')}>
              {full ? <Minimize2 size={18} /> : <Maximize2 size={18} />}
            </HeaderButton>
            <HeaderButton label={t('ai.minimize')} onClick={onMinimize}><Minus size={20} /></HeaderButton>
            <HeaderButton label={t('ai.close')} onClick={onClose}><X size={20} /></HeaderButton>
          </div>
        </header>

        {exploring ? <Showcase entity={entity} /> : (<>
        <div
          ref={listRef}
          role="log"
          aria-live="polite"
          aria-label={t('ai.conversation')}
          onScroll={e => {
            const el = e.currentTarget
            nearBottom.current = el.scrollHeight - el.scrollTop - el.clientHeight < 80
          }}
          className="flex-1 overflow-y-auto overscroll-contain px-4 py-4 space-y-3"
        >
          {/* Never a fake "online": a plain status line until a real handler is plugged in. */}
          <p className="flex items-center justify-center gap-1.5 text-caption text-ink-500">
            <span aria-hidden="true" className={`h-1.5 w-1.5 rounded-full ${state.connected ? 'bg-success' : 'bg-ink-300'}`} />
            {state.connected ? t('ai.status.connected') : t('ai.previewHint')}
          </p>
          <AssistantBubble><p>{t(config.welcomeKey)}</p></AssistantBubble>

          {state.messages.length === 0 && (
            <button type="button" onClick={() => showcase.go({ screen: 'overview' })}
              className="w-full flex items-center gap-3 rounded-card border border-border-brand-subtle bg-surface px-3.5 py-3 text-start
                         hover:bg-surface-tint-1 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand">
              <LayoutGrid size={20} className="shrink-0 text-brand" aria-hidden="true" />
              <span className="flex-1 min-w-0">
                <span className="block text-[15px] font-semibold text-ink-900">{t('ai.explore.open')}</span>
                <span className="block text-caption text-ink-500">{t('ai.explore.hint')}</span>
              </span>
              <ChevronRight size={18} className="shrink-0 text-ink-500 rtl:rotate-180" aria-hidden="true" />
            </button>
          )}

          {state.messages.length === 0 && (
            <div className="pt-1">
              <p className="text-overline text-ink-500 uppercase mb-2">{t('ai.suggestions')}</p>
              <div className="flex flex-wrap gap-2">
                {config.suggestionKeys.map(key => (
                  <button key={key} type="button" onClick={() => send(t(key))}
                    className="min-h-[36px] rounded-pill border border-border-brand-subtle px-3.5 py-1.5 text-[13px] font-medium
                               text-brand hover:bg-surface-tint-1 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand">
                    {t(key)}
                  </button>
                ))}
              </div>
            </div>
          )}

          {state.messages.map(m => <Message key={m.id} message={m} onLink={openLink} onConfirm={send} />)}

          {state.busy && (
            <div className="flex justify-start" role="status" aria-label={t('ai.thinking')}>
              <div className="flex gap-1 rounded-card bg-[var(--color-page)] px-4 py-3.5">
                {[0, 1, 2].map(i => (
                  <span key={i} className="h-1.5 w-1.5 rounded-full bg-ink-500"
                    style={{ animation: `fl-ai-dot 1.2s ease-in-out ${i * 0.2}s infinite` }} />
                ))}
              </div>
            </div>
          )}

          {state.messages.length > 0 && !state.busy && (
            <div className="flex justify-center pt-1">
              <button type="button" onClick={() => conversation.reset()}
                className="text-caption text-ink-500 px-2 py-1 rounded-input hover:text-ink-900 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand">
                {t('ai.startOver')}
              </button>
            </div>
          )}
        </div>

        <form
          onSubmit={e => { e.preventDefault(); send(state.draft) }}
          className="flex items-end gap-2 border-t px-3 pt-2.5 pb-3"
        >
          <label htmlFor={inputId} className="sr-only">{t('ai.placeholder')}</label>
          <textarea
            id={inputId}
            ref={inputRef}
            rows={1}
            dir="auto"
            maxLength={2000}
            enterKeyHint="send"
            {...(!coarse ? { 'data-autofocus': true } : {})}
            value={state.draft}
            placeholder={t('ai.placeholder')}
            onChange={e => conversation.setDraft(e.target.value)}
            onKeyDown={e => {
              if (e.key === 'Enter' && !e.shiftKey && !coarse && !e.nativeEvent.isComposing) {
                e.preventDefault()
                send(state.draft)
              }
            }}
            className="flex-1 resize-none rounded-input border bg-surface px-3.5 py-2.5 text-base leading-6 text-ink-900
                       placeholder:text-ink-500 outline-none focus:border-border-brand max-h-[120px]"
          />
          <button
            type="submit"
            disabled={!state.draft.trim() || state.busy}
            aria-label={t('ai.send')}
            className="h-11 w-11 shrink-0 rounded-full bg-brand-fill text-on-fill flex items-center justify-center
                       transition-opacity disabled:opacity-40 focus-visible:outline-none focus-visible:ring-2
                       focus-visible:ring-border-brand focus-visible:ring-offset-2"
          >
            <ArrowUp size={20} />
          </button>
        </form>
        </>)}
      </section>
    </Dialog>
  )
}

function HeaderButton({ label, onClick, children }: { label: string; onClick: () => void; children: React.ReactNode }) {
  return (
    <button type="button" onClick={onClick} aria-label={label} title={label}
      className="h-10 w-10 shrink-0 rounded-full flex items-center justify-center text-ink-700 hover:bg-[var(--color-page)]
                 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand">
      {children}
    </button>
  )
}

function AssistantBubble({ children }: { children: React.ReactNode }) {
  return (
    <div className="flex justify-start">
      <div className="max-w-[88%] rounded-card rounded-ss-[6px] bg-[var(--color-page)] px-3.5 py-2.5 text-body text-ink-900
                      space-y-2 [overflow-wrap:anywhere]">
        {children}
      </div>
    </div>
  )
}

function Message({ message, onLink, onConfirm }: {
  message: ChatMessage
  onLink: (to: string) => void
  onConfirm: (text: string) => void
}) {
  if (message.role === 'user') {
    return (
      <div className="flex justify-end">
        <p dir="auto" className="max-w-[85%] rounded-card rounded-ee-[6px] bg-brand-fill text-on-fill px-3.5 py-2.5 text-body
                                 whitespace-pre-wrap [overflow-wrap:anywhere]">
          {message.text}
        </p>
      </div>
    )
  }
  return (
    <AssistantBubble>
      {(message.parts ?? []).map((part, i) => <Part key={i} part={part} onLink={onLink} onConfirm={onConfirm} />)}
    </AssistantBubble>
  )
}

/** One structured piece of a reply. Kinds beyond text/notice are ready for
 *  future capabilities; nothing produces them yet. */
function Part({ part, onLink, onConfirm }: {
  part: AssistantPart
  onLink: (to: string) => void
  onConfirm: (text: string) => void
}) {
  const { t } = useTranslation()
  switch (part.kind) {
    case 'text':
      return <p dir="auto" className="whitespace-pre-wrap">{part.text}</p>
    case 'notice':
      return (
        <p className={`flex gap-2 ${part.tone === 'error' ? 'text-red-700' : 'text-ink-700'}`}>
          {part.tone === 'error'
            ? <AlertCircle size={17} className="shrink-0 mt-[3px]" aria-hidden="true" />
            : <Info size={17} className="shrink-0 mt-[3px] text-brand" aria-hidden="true" />}
          <span>{t(part.key)}</span>
        </p>
      )
    case 'actions':
      return (
        <div className="flex flex-col gap-1.5">
          {part.actions.map(a => (
            <button key={a.to + a.label} type="button" onClick={() => onLink(a.to)}
              className="flex items-center justify-between gap-2 rounded-input border bg-surface px-3 py-2 text-start text-[14px] font-medium text-brand">
              {a.label}<ChevronRight size={16} className="shrink-0 rtl:rotate-180" aria-hidden="true" />
            </button>
          ))}
        </div>
      )
    case 'recommendations':
      return (
        <ul className="divide-y rounded-input border bg-surface">
          {part.items.map((item, i) => (
            <li key={i}>
              <button type="button" disabled={!item.to} onClick={() => item.to && onLink(item.to)}
                className="w-full px-3 py-2 text-start disabled:cursor-default">
                <span className="block text-[14px] font-semibold text-ink-900">{item.title}</span>
                {item.detail && <span className="block text-caption text-ink-500">{item.detail}</span>}
              </button>
            </li>
          ))}
        </ul>
      )
    case 'workout-plan':
      return (
        <div className="rounded-input border bg-surface px-3 py-2">
          <p className="text-[14px] font-semibold text-ink-900 mb-1">{part.title}</p>
          <ul className="space-y-0.5">
            {part.exercises.map((ex, i) => (
              <li key={i} className="flex justify-between gap-3 text-[14px]">
                <span>{ex.name}</span>
                <span className="text-ink-500 tabular-nums">{[ex.sets && `${ex.sets} ×`, ex.reps].filter(Boolean).join(' ')}</span>
              </li>
            ))}
          </ul>
        </div>
      )
    case 'confirm':
      return (
        <div className="space-y-2">
          <p dir="auto">{part.text}</p>
          <button type="button" onClick={() => onConfirm(part.confirmLabel)}
            className="rounded-pill bg-brand-fill text-on-fill px-4 py-2 text-[14px] font-semibold">
            {part.confirmLabel}
          </button>
        </div>
      )
  }
}
