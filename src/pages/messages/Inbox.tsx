import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { MessageSquare } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Initials } from '../../components/CoachUI'
import { EmptyState } from '../../components/EmptyState'
import { ErrorBanner } from '../../components/Spinner'
import { SkeletonList } from '../../components/Skeleton'
import { ApiError } from '../../api/client'
import { conversationsApi } from '../../api/conversations'
import type { ConversationResponse } from '../../api/conversations'
import { useFormat } from '../../lib/format'
import { useMessagesArea } from './useMessagesArea'
import { onLiveEvent } from '../../lib/liveEvents'

/**
 * The signed-in client's or coach's package conversations, most recent first.
 * Every row names the package it is about — there is no conversation that
 * isn't about one.
 */
export function MessagesInbox() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const area = useMessagesArea()
  const [items, setItems] = useState<ConversationResponse[]>([])
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    let cancelled = false
    conversationsApi.inbox()
      .then(list => { if (!cancelled) setItems(list) })
      .catch(err => { if (!cancelled) setLoadError(err instanceof ApiError ? err.message : t('messages.loadFailed')) })
      .finally(() => { if (!cancelled) setLoading(false) })
    return () => { cancelled = true }
  }, [reloadKey, t])

  // A message anywhere reorders the list and moves its unread count; so does
  // a stream reconnect that may have missed some.
  useEffect(() => {
    const refresh = () => setReloadKey(k => k + 1)
    const offMessage = onLiveEvent('message', refresh)
    const offReady = onLiveEvent('ready', refresh)
    return () => { offMessage(); offReady() }
  }, [])

  const header = <TopHeader title={t('messages.title')} subtitle={t('messages.subtitle')} />

  if (loading) return (
    <div>
      {header}
      <div className="px-5 pt-1"><SkeletonList rows={4} /></div>
    </div>
  )

  return (
    <div>
      {header}
      {loadError && <ErrorBanner message={loadError}
        onRetry={() => { setLoadError(null); setLoading(true); setReloadKey(k => k + 1) }} />}
      <div className="px-5 pb-8">
        {items.length === 0 && !loadError ? (
          <EmptyState icon={<MessageSquare className="w-6 h-6 text-brand" />}
            title={t('messages.empty')}
            description={t(area === '/coach' ? 'messages.emptyHintCoach' : 'messages.emptyHintClient')}
            action={area === '/client'
              ? { label: t('client.profile.myPackages.title'), to: '/client/packages' }
              : { label: t('messages.toPackages'), to: '/coach/packages' }} />
        ) : (
          <ul>
            {items.map(c => {
              const other = c.myRole === 'CLIENT' ? c.coachName : c.clientName
              const when = c.lastMessageAt ?? c.createdAt
              const unread = c.unreadCount > 0
              return (
                <li key={c.id} className="border-b border-ink-100 last:border-0">
                  <Link to={`${area}/messages/${c.id}`}
                    className="flex items-start gap-3 py-3.5 active:opacity-70 transition-opacity">
                    <Initials name={other} size={44} />
                    <div className="min-w-0 flex-1">
                      <div className="flex items-baseline justify-between gap-3">
                        <p className={`truncate text-[15px] text-ink-900 ${unread ? 'font-bold' : 'font-semibold'}`}>{other}</p>
                        <span className={`text-[11px] whitespace-nowrap shrink-0 ${unread ? 'text-brand font-semibold' : 'text-ink-500'}`}>
                          {fmt.date(when, { month: 'short', day: 'numeric' })}
                        </span>
                      </div>
                      <p className="text-xs text-brand font-medium truncate">{c.packageName}</p>
                      <div className="flex items-center justify-between gap-3 mt-0.5">
                        <p className={`text-sm truncate [unicode-bidi:plaintext] ${unread ? 'text-ink-900 font-medium' : 'text-ink-500'}`}>
                          {c.lastMessagePreview
                            ? (c.lastMessageMine ? t('messages.youPrefix', { text: c.lastMessagePreview }) : c.lastMessagePreview)
                            : t('messages.noMessagesYet')}
                        </p>
                        {unread && (
                          <span className="min-w-[20px] h-5 px-1.5 rounded-pill bg-brand-fill text-on-fill
                                           text-[11px] font-bold flex items-center justify-center shrink-0"
                            aria-label={t('messages.unreadCount', { count: c.unreadCount })}>
                            {c.unreadCount}
                          </span>
                        )}
                      </div>
                      {!c.canSend && (
                        <p className="text-[11px] text-ink-500 mt-1">{t('messages.readOnly')}</p>
                      )}
                    </div>
                  </Link>
                </li>
              )
            })}
          </ul>
        )}
      </div>
    </div>
  )
}
