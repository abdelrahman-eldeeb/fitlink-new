import { useCallback, useEffect, useRef, useState } from 'react'
import { useParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Lock, MessageSquare, SendHorizontal } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { ApiError } from '../../api/client'
import { conversationsApi, MESSAGE_MAX_LENGTH, MESSAGE_PAGE_SIZE } from '../../api/conversations'
import type { ConversationResponse, MessageResponse } from '../../api/conversations'
import { useNotifications } from '../../context/NotificationsContext'
import { useFormat } from '../../lib/format'
import { useMessagesArea } from './useMessagesArea'
import { onLiveEvent } from '../../lib/liveEvents'

/** New messages are pushed the instant they are sent (lib/liveEvents). This
 *  slow poll is only the fallback for a dropped stream, and picks up the
 *  package closing. Only while the tab is visible. */
const POLL_MS = 30000

/** Oldest first, no duplicates — pages and polls overlap by design. */
function merge(current: MessageResponse[], incoming: MessageResponse[]) {
  const byId = new Map(current.map(m => [m.id, m]))
  for (const m of incoming) byId.set(m.id, m)
  return [...byId.values()].sort((a, b) => a.id - b.id)
}

/**
 * One package conversation, for either side. The package it is about stays
 * in the header the whole time; message text is rendered as text (React
 * escapes it), never as HTML.
 */
export function MessagesConversation() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const area = useMessagesArea()
  const { conversationId } = useParams()
  const id = Number(conversationId)
  const { refresh: refreshNotifications } = useNotifications()

  const [conv, setConv] = useState<ConversationResponse | null>(null)
  const [messages, setMessages] = useState<MessageResponse[]>([])
  const [hasEarlier, setHasEarlier] = useState(false)
  const [loading, setLoading] = useState(true)
  const [notFound, setNotFound] = useState(false)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [loadingEarlier, setLoadingEarlier] = useState(false)
  const [draft, setDraft] = useState('')
  const [sending, setSending] = useState(false)
  const [sendError, setSendError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)
  const endRef = useRef<HTMLDivElement>(null)
  const stickToEnd = useRef(true)

  /** Read up to now, and let the bell know — its dot is those notifications. */
  const markRead = useCallback(async () => {
    try {
      await conversationsApi.markRead(id)
      await refreshNotifications()
    } catch { /* the unread state catches up on the next load */ }
  }, [id, refreshNotifications])

  useEffect(() => {
    if (!Number.isFinite(id)) { setNotFound(true); setLoading(false); return }
    let cancelled = false
    setLoading(true)
    Promise.all([conversationsApi.get(id), conversationsApi.messages(id)])
      .then(([c, page]) => {
        if (cancelled) return
        setConv(c)
        setMessages(merge([], page))
        setHasEarlier(page.length === MESSAGE_PAGE_SIZE)
        stickToEnd.current = true
        if (c.unreadCount > 0) void markRead()
      })
      .catch(err => {
        if (cancelled) return
        if (err instanceof ApiError && err.status === 404) setNotFound(true)
        else setLoadError(err instanceof ApiError ? err.message : t('messages.loadFailed'))
      })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [id, reloadKey, markRead, t])

  // Poll for the other side's replies (and for the package closing).
  useEffect(() => {
    if (!conv) return
    let cancelled = false
    async function poll() {
      if (document.hidden || cancelled) return
      try {
        const [c, page] = await Promise.all([conversationsApi.get(id), conversationsApi.messages(id)])
        if (cancelled) return
        setConv(c)
        setMessages(prev => {
          const known = prev.length ? prev[prev.length - 1].id : 0
          if (page.some(m => m.id > known)) stickToEnd.current = true
          return merge(prev, page)
        })
        if (c.unreadCount > 0) void markRead()
      } catch { /* a missed poll is retried on the next tick */ }
    }
    const timer = setInterval(poll, POLL_MS)
    document.addEventListener('visibilitychange', poll)
    // Live: a message in this conversation lands at once — the other person's,
    // or this user's own sent from another device.
    const offMessage = onLiveEvent('message', data => {
      const m = data as MessageResponse
      if (cancelled || m?.conversationId !== id) return
      stickToEnd.current = true
      setMessages(prev => merge(prev, [m]))
      if (!m.mine && !document.hidden) void markRead()
    })
    // The stream (re)connected: fetch whatever it may have missed.
    const offReady = onLiveEvent('ready', () => { void poll() })
    return () => {
      cancelled = true
      clearInterval(timer)
      document.removeEventListener('visibilitychange', poll)
      offMessage()
      offReady()
    }
  }, [conv?.id, id, markRead]) // eslint-disable-line react-hooks/exhaustive-deps

  useEffect(() => {
    if (stickToEnd.current) {
      endRef.current?.scrollIntoView({ block: 'end' })
      stickToEnd.current = false
    }
  }, [messages])

  async function loadEarlier() {
    if (messages.length === 0) return
    setLoadingEarlier(true)
    try {
      const page = await conversationsApi.messages(id, messages[0].id)
      setMessages(prev => merge(prev, page))
      setHasEarlier(page.length === MESSAGE_PAGE_SIZE)
    } catch (err) {
      setLoadError(err instanceof ApiError ? err.message : t('messages.loadFailed'))
    } finally {
      setLoadingEarlier(false)
    }
  }

  async function send() {
    const text = draft.trim()
    if (!text || sending) return
    setSending(true)
    setSendError(null)
    try {
      const sent = await conversationsApi.send(id, text)
      stickToEnd.current = true
      setMessages(prev => merge(prev, [sent]))
      setDraft('')
    } catch (err) {
      setSendError(err instanceof ApiError ? err.message : t('messages.sendFailed'))
      // The package may have ended or the other side become unavailable since
      // the screen loaded — reload it so the composer reflects that.
      if (err instanceof ApiError && (err.status === 409 || err.status === 404)) {
        conversationsApi.get(id).then(setConv).catch(() => {})
      }
    } finally {
      setSending(false)
    }
  }

  if (loading) return (
    <div>
      <TopHeader title={t('messages.conversation')} backFallback={`${area}/messages`} />
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  if (notFound || !conv) return (
    <div>
      <TopHeader title={t('messages.conversation')} backFallback={`${area}/messages`} />
      {loadError
        ? <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />
        : <div className="px-5">
            <EmptyState icon={<MessageSquare className="w-6 h-6 text-brand" />}
              title={t('messages.notFound')}
              action={{ label: t('messages.title'), to: `${area}/messages` }} />
          </div>}
    </div>
  )

  const other = conv.myRole === 'CLIENT' ? conv.coachName : conv.clientName
  const remaining = MESSAGE_MAX_LENGTH - draft.length

  return (
    <div className="flex flex-col min-h-full">
      <TopHeader title={other} subtitle={t('messages.aboutPackage', { name: conv.packageName })}
        backFallback={`${area}/messages`} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => setLoadError(null)} />}

      <div className="px-5 flex-1" role="log" aria-live="polite" aria-label={t('messages.conversation')}>
        {hasEarlier && (
          <div className="flex justify-center mb-3">
            <button onClick={() => { void loadEarlier() }} disabled={loadingEarlier}
              className="text-xs font-semibold text-brand py-2 disabled:opacity-50">
              {loadingEarlier ? t('common.loading') : t('messages.loadEarlier')}
            </button>
          </div>
        )}

        {messages.length === 0 ? (
          <p className="text-sm text-ink-500 text-center py-10">
            {conv.canSend ? t('messages.startHint', { name: other }) : t('messages.noMessagesYet')}
          </p>
        ) : (
          <ul className="space-y-2 pb-3">
            {messages.map((m, i) => {
              const day = fmt.date(m.createdAt, { weekday: 'short', month: 'short', day: 'numeric' })
              const prevDay = i > 0
                ? fmt.date(messages[i - 1].createdAt, { weekday: 'short', month: 'short', day: 'numeric' })
                : null
              return (
                <li key={m.id}>
                  {day !== prevDay && (
                    <p className="text-[11px] text-ink-400 text-center my-3">{day}</p>
                  )}
                  <div className={`flex ${m.mine ? 'justify-end' : 'justify-start'}`}>
                    <div className={`max-w-[80%] rounded-2xl px-3.5 py-2 ${
                      m.mine ? 'bg-brand-fill text-on-fill rounded-ee-md' : 'bg-ink-100 text-ink-900 rounded-es-md'
                    }`}>
                      {/* dir="auto": each message reads in its own direction — English in
                          an Arabic UI (or the reverse) keeps its word and bracket order. */}
                      <p dir="auto" className="text-sm whitespace-pre-wrap break-words">{m.content}</p>
                      <p className={`text-[10px] mt-0.5 text-end ${m.mine ? 'text-on-fill opacity-80' : 'text-ink-500'}`}>
                        <span className="sr-only">{m.mine ? t('messages.you') : other} · </span>
                        {fmt.time(m.createdAt, { hour: '2-digit', minute: '2-digit' })}
                      </p>
                    </div>
                  </div>
                </li>
              )
            })}
          </ul>
        )}
        <div ref={endRef} />
      </div>

      <div className="sticky bottom-0 bg-surface border-t border-ink-100 px-4 pt-3"
        style={{ paddingBottom: 'max(0.75rem, env(safe-area-inset-bottom))' }}>
        {conv.canSend ? (
          <>
            {sendError && <p role="alert" className="text-xs text-red-600 mb-2">{sendError}</p>}
            <div className="flex items-end gap-2">
              <label htmlFor="message-draft" className="sr-only">{t('messages.placeholder')}</label>
              <textarea id="message-draft" dir="auto" value={draft} rows={1} maxLength={MESSAGE_MAX_LENGTH}
                onChange={e => setDraft(e.target.value)}
                onKeyDown={e => {
                  if (e.key === 'Enter' && !e.shiftKey && !e.nativeEvent.isComposing) {
                    e.preventDefault()
                    void send()
                  }
                }}
                placeholder={t('messages.placeholder')}
                className="flex-1 resize-none max-h-32 rounded-2xl border border-ink-200 bg-surface px-3.5 py-2.5
                           text-sm text-ink-900 focus:outline-none focus:border-brand" />
              <button onClick={() => { void send() }} disabled={sending || !draft.trim()}
                aria-label={t('messages.send')}
                className="w-11 h-11 rounded-full bg-brand-fill text-on-fill flex items-center justify-center
                           flex-shrink-0 disabled:opacity-40">
                <SendHorizontal className="w-5 h-5 rtl-mirror" />
              </button>
            </div>
            {remaining < 200 && (
              <p className="text-[11px] text-ink-500 mt-1 text-end">
                {t('messages.charactersLeft', { count: remaining })}
              </p>
            )}
          </>
        ) : (
          <p className="flex items-center gap-2 text-xs text-ink-600 pb-1">
            <Lock className="w-3.5 h-3.5 flex-shrink-0" />
            {t(`messages.closed.${conv.closedReason ?? 'ENDED'}`)}
          </p>
        )}
      </div>
    </div>
  )
}
