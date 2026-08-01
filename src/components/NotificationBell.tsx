import { useEffect, useState } from 'react'
import { BellIcon } from './Icons'
import { notificationsApi } from '../api/notifications'
import type { NotificationResponse } from '../api/notifications'

function timeAgo(iso: string) {
  const mins = Math.floor((Date.now() - new Date(iso).getTime()) / 60000)
  if (mins < 1) return 'just now'
  if (mins < 60) return `${mins}m ago`
  const hours = Math.floor(mins / 60)
  if (hours < 24) return `${hours}h ago`
  const days = Math.floor(hours / 24)
  if (days < 7) return `${days}d ago`
  return new Date(iso).toLocaleDateString(undefined, { month: 'short', day: 'numeric' })
}

/** The bell on Home: a dot while anything is unread, and a panel listing the
 *  messages. Opening the panel marks everything read, which is why the unread
 *  flag is kept per-item too — the list still distinguishes what was new when
 *  it opened, rather than everything going flat the instant it renders. */
export function NotificationBell({ userId }: { userId: number | null }) {
  const [items, setItems] = useState<NotificationResponse[]>([])
  const [unread, setUnread] = useState(0)
  const [open, setOpen] = useState(false)

  useEffect(() => {
    if (!userId) return
    notificationsApi.unreadCount(userId)
      .then(r => setUnread(r.unread))
      .catch(() => {})
  }, [userId])

  async function handleOpen() {
    if (!userId) return
    setOpen(true)
    try {
      const list = await notificationsApi.list(userId)
      setItems(list)
      if (list.some(n => !n.isRead)) {
        await notificationsApi.markAllRead(userId)
        setUnread(0)
      }
    } catch { /* an empty panel is better than a broken Home */ }
  }

  return (
    <>
      <button onClick={handleOpen} aria-label="Notifications"
        className="relative w-10 h-10 rounded-full bg-ink-100 flex items-center justify-center">
        <BellIcon size={20} />
        {unread > 0 && (
          <span className="absolute top-1.5 right-1.5 w-2.5 h-2.5 rounded-full bg-red-500
                           border-2 border-white" />
        )}
      </button>

      {open && (
        <div className="fixed inset-0 bg-black/40 z-[60] flex items-end" onClick={() => setOpen(false)}>
          {/* Fixed children escape the app shell, so match the nav's own
              max-width or the sheet runs edge-to-edge on desktop. */}
          <div className="bg-white rounded-t-card w-full max-w-[430px] mx-auto max-h-[75vh] flex flex-col"
            onClick={e => e.stopPropagation()}>
            <div className="flex justify-between items-center px-5 pt-5 pb-3 border-b border-ink-100">
              <p className="font-bold text-ink-900">Notifications</p>
              <button className="text-xs font-semibold text-teal-600" onClick={() => setOpen(false)}>
                Close
              </button>
            </div>

            <div className="overflow-y-auto px-5 py-3">
              {items.length === 0 ? (
                <p className="text-sm text-ink-500 py-8 text-center">
                  Nothing yet. Booking reminders, credit changes and offers land here.
                </p>
              ) : (
                <div className="space-y-2">
                  {items.map(n => (
                    <div key={n.id}
                      className={`rounded-card px-3 py-2.5 border ${
                        n.isRead ? 'border-ink-100' : 'border-teal-100 bg-teal-50'
                      }`}>
                      <div className="flex justify-between items-baseline gap-3">
                        <p className="text-sm font-semibold text-ink-900">{n.title}</p>
                        <span className="text-[11px] text-ink-400 whitespace-nowrap">
                          {timeAgo(n.createdAt)}
                        </span>
                      </div>
                      <p className="text-xs text-ink-600 mt-0.5">{n.body}</p>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        </div>
      )}
    </>
  )
}
