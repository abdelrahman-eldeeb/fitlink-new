import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import { X } from 'lucide-react'
import { useLocation, useNavigate } from 'react-router-dom'
import type { NotificationResponse } from '../api/notifications'
import { BellIcon } from './Icons'
import { Dialog } from './Dialog'
import { useNotifications } from '../context/NotificationsContext'
import { useFormat } from '../lib/format'
import { notificationText } from '../lib/notificationText'

/* Takes t and the date formatter rather than building the string itself: the
   unit suffix and its side of the number differ between languages, so each
   branch has to come out of the translation file whole. */
function timeAgo(iso: string, t: TFunction, fmt: ReturnType<typeof useFormat>) {
  const mins = Math.floor((Date.now() - new Date(iso).getTime()) / 60000)
  if (mins < 1) return t('notifications.time.justNow')
  if (mins < 60) return t('notifications.time.minutes', { count: mins })
  const hours = Math.floor(mins / 60)
  if (hours < 24) return t('notifications.time.hours', { count: hours })
  const days = Math.floor(hours / 24)
  if (days < 7) return t('notifications.time.days', { count: days })
  return fmt.date(iso, { month: 'short', day: 'numeric' })
}

/** The bell on Home: a dot while anything is unread, and a panel listing the
 *  messages. Opening the panel marks everything read, which is why the unread
 *  flag is kept per-item too — the list still distinguishes what was new when
 *  it opened, rather than everything going flat the instant it renders.
 *
 *  The inbox itself lives in NotificationsContext, which polls for it; the bell
 *  only reads that state, so the dot and the live toasts can never disagree. */
export function NotificationBell() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { items, unread, refresh, markAllRead, clearOne, clearAll } = useNotifications()
  const [open, setOpen] = useState(false)
  const [clearing, setClearing] = useState(false)
  const navigate = useNavigate()
  const { pathname } = useLocation()

  /** Where tapping a notification goes, when it is about one thing. A message
   *  opens its own conversation — never just the inbox — in the area the
   *  user is signed into. */
  function targetOf(n: NotificationResponse): string | null {
    if (n.refType === 'CONVERSATION' && n.refId) {
      const area = pathname.startsWith('/coach') ? '/coach' : pathname.startsWith('/client') ? '/client' : null
      return area ? `${area}/messages/${n.refId}` : null
    }
    return null
  }

  async function handleOpen() {
    setOpen(true)
    try {
      await refresh()
      await markAllRead()
    } catch { /* an empty panel is better than a broken Home */ }
  }

  async function handleClearAll() {
    setClearing(true)
    try {
      await clearAll()
    } catch { /* the panel stays as it was; the next poll re-syncs it */ }
    finally { setClearing(false) }
  }

  return (
    <>
      <button onClick={handleOpen} aria-label={t('notifications.title')}
        className="relative w-10 h-10 rounded-full bg-ink-100 flex items-center justify-center">
        <BellIcon size={20} />
        {unread > 0 && (
          <span className="absolute top-1.5 end-1.5 w-2.5 h-2.5 rounded-full bg-red-500
                           border-2 border-ink-100" />
        )}
      </button>

      {/* A full-height opaque panel rather than a partial sheet over a
          translucent scrim: reading notifications shouldn't leave the
          dashboard showing through behind them. */}
      {open && (
        <Dialog label={t('notifications.title')} onClose={() => setOpen(false)}
          className="fixed inset-0 bg-surface z-[60] flex flex-col">
          {/* Fixed children escape the app shell, so match the nav's own
              max-width or the panel runs edge-to-edge on desktop. */}
          <div className="bg-surface w-full max-w-[430px] mx-auto h-full flex flex-col">
            <div className="flex justify-between items-center px-5 pt-5 pb-3 border-b border-ink-100">
              <p className="font-bold text-ink-900">{t('notifications.title')}</p>
              <div className="flex items-center gap-4">
                {/* Only offered when there is something to clear, so the
                    control can never be a no-op the user has to guess about. */}
                {items.length > 0 && (
                  <button className="text-xs font-semibold text-ink-500 disabled:opacity-50"
                    disabled={clearing}
                    onClick={() => { void handleClearAll() }}>
                    {t('notifications.clearAll')}
                  </button>
                )}
                <button className="text-xs font-semibold text-brand" onClick={() => setOpen(false)}>
                  {t('common.close')}
                </button>
              </div>
            </div>

            <div className="overflow-y-auto px-5 py-3 flex-1">
              {items.length === 0 ? (
                <p className="text-sm text-ink-500 py-8 text-center">
                  {t('notifications.empty')}
                </p>
              ) : (
                <div className="space-y-2">
                  {items.map(n => {
                    const text = notificationText(n, t)
                    const target = targetOf(n)
                    return (
                    <div key={n.id}
                      className={`relative rounded-card px-3 py-2.5 border ${
                        n.isRead ? 'border-ink-100' : 'border-border-brand-subtle bg-surface-tint-1'
                      }`}>
                      {/* The whole card opens its target; dismiss sits above it. */}
                      {target && (
                        <button className="absolute inset-0 rounded-card" aria-label={text.title}
                          onClick={() => { setOpen(false); navigate(target) }} />
                      )}
                      <div className="flex justify-between items-baseline gap-3">
                        <p className="text-sm font-semibold text-ink-900">{text.title}</p>
                        <div className="flex items-center gap-2 flex-shrink-0">
                          <span className="text-[11px] text-ink-400 whitespace-nowrap">
                            {timeAgo(n.createdAt, t, fmt)}
                          </span>
                          <button onClick={() => { void clearOne(n.id).catch(() => {}) }}
                            aria-label={t('notifications.dismiss')}
                            className="relative z-10 p-1 -m-1 text-ink-400 hover:text-red-600">
                            <X className="w-3.5 h-3.5" />
                          </button>
                        </div>
                      </div>
                      <p className="text-xs text-ink-600 mt-0.5">{text.body}</p>
                    </div>
                    )
                  })}
                </div>
              )}
            </div>
          </div>
        </Dialog>
      )}
    </>
  )
}
