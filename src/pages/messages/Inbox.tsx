import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { MessageSquare } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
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
          <div className="space-y-2">
            {items.map(c => {
              const other = c.myRole === 'CLIENT' ? c.coachName : c.clientName
              const when = c.lastMessageAt ?? c.createdAt
              const unread = c.unreadCount > 0
              return (
                <Link key={c.id} to={`${area}/messages/${c.id}`} className="block">
                  <Card className={`hover:shadow-card-md transition-shadow ${unread ? 'border-border-brand-subtle bg-surface-tint-1' : ''}`}>
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0">
                        <p className={`truncate ${unread ? 'font-bold' : 'font-semibold'} text-ink-900`}>{other}</p>
                        <p className="text-xs text-brand truncate">{c.packageName}</p>
                        <p className={`text-sm mt-1 truncate [unicode-bidi:plaintext] ${unread ? 'text-ink-900' : 'text-ink-500'}`}>
                          {c.lastMessagePreview
                            ? (c.lastMessageMine ? t('messages.youPrefix', { text: c.lastMessagePreview }) : c.lastMessagePreview)
                            : t('messages.noMessagesYet')}
                        </p>
                      </div>
                      <div className="flex flex-col items-end gap-1.5 flex-shrink-0">
                        <span className="text-[11px] text-ink-400 whitespace-nowrap">
                          {fmt.date(when, { month: 'short', day: 'numeric' })}
                        </span>
                        {unread && (
                          <span className="min-w-[20px] h-5 px-1.5 rounded-pill bg-brand-fill text-on-fill
                                           text-[11px] font-bold flex items-center justify-center"
                            aria-label={t('messages.unreadCount', { count: c.unreadCount })}>
                            {c.unreadCount}
                          </span>
                        )}
                      </div>
                    </div>
                    {!c.canSend && (
                      <p className="text-[11px] text-ink-500 mt-1.5">{t('messages.readOnly')}</p>
                    )}
                  </Card>
                </Link>
              )
            })}
          </div>
        )}
      </div>
    </div>
  )
}
