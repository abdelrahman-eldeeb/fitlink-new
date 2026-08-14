import { useState } from 'react'
import { BellIcon } from './Icons'
import { useNotifications } from '../context/NotificationsContext'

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
 *  it opened, rather than everything going flat the instant it renders.
 *
 *  The inbox itself lives in NotificationsContext, which polls for it; the bell
 *  only reads that state, so the dot and the live toasts can never disagree. */
export function NotificationBell() {
  const { items, unread, refresh, markAllRead } = useNotifications()
  const [open, setOpen] = useState(false)

  async function handleOpen() {
    setOpen(true)
    try {
      await refresh()
      await markAllRead()
    } catch { /* an empty panel is better than a broken Home */ }
  }

  return (
    <>
      <button onClick={handleOpen} aria-label="Notifications"
        className="relative w-10 h-10 rounded-full bg-ink-100 flex items-center justify-center">
        <BellIcon size={20} />
        {unread > 0 && (
          <span className="absolute top-1.5 right-1.5 w-2.5 h-2.5 rounded-full bg-red-500
                           border-2 border-ink-100" />
        )}
      </button>

      {/* A full-height opaque panel rather than a partial sheet over a
          translucent scrim: reading notifications shouldn't leave the
          dashboard showing through behind them. */}
      {open && (
        <div className="fixed inset-0 bg-surface z-[60] flex flex-col">
          {/* Fixed children escape the app shell, so match the nav's own
              max-width or the panel runs edge-to-edge on desktop. */}
          <div className="bg-surface w-full max-w-[430px] mx-auto h-full flex flex-col">
            <div className="flex justify-between items-center px-5 pt-5 pb-3 border-b border-ink-100">
              <p className="font-bold text-ink-900">Notifications</p>
              <button className="text-xs font-semibold text-brand" onClick={() => setOpen(false)}>
                Close
              </button>
            </div>

            <div className="overflow-y-auto px-5 py-3 flex-1">
              {items.length === 0 ? (
                <p className="text-sm text-ink-500 py-8 text-center">
                  Nothing yet. Booking reminders, credit changes and offers land here.
                </p>
              ) : (
                <div className="space-y-2">
                  {items.map(n => (
                    <div key={n.id}
                      className={`rounded-card px-3 py-2.5 border ${
                        n.isRead ? 'border-ink-100' : 'border-border-brand-subtle bg-surface-tint-1'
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
