import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState } from 'react'
import { notificationsApi } from '../api/notifications'
import type { NotificationResponse } from '../api/notifications'
import { useTranslation } from 'react-i18next'
import { useAuth } from './AuthContext'
import { useToast } from '../components/Toast'
import { notificationText } from '../lib/notificationText'
import { onLiveEvent } from '../lib/liveEvents'

/**
 * The one place that talks to the notification inbox, for two reasons.
 *
 * First, notifications now arrive on their own: a booking gets confirmed, a
 * penalty is charged, credit moves — and until now the only surface for any of
 * that was a bell that lives on the client's Home screen alone. Coaches, gyms
 * and admins had no surface at all. Polling here and toasting new arrivals
 * means every role finds out while it still matters.
 *
 * Second, the bell used to do its own fetching. With both the bell and the
 * poller hitting the same endpoints, the dot went stale the moment a toast
 * fired. One provider, one copy of the state, both surfaces agree.
 *
 * New notifications are pushed over the live event stream (lib/liveEvents),
 * which only says "something arrived"; this then fetches the list itself. The
 * poll stays as the fallback for a dropped stream. It leans on /unread-count,
 * which the backend documents as the cheap endpoint meant for exactly this,
 * and only pulls the full list once that number moves.
 */

const POLL_MS = 20000

/** Highest notification id the user has already been told about, kept per user
 *  so the watermark survives the app being closed. Without it every reopen
 *  either re-announces the whole inbox or announces nothing. */
const SEEN_KEY = 'fitlink_notifications_seen'

function loadSeenId(userId: number): number | null {
  try {
    const raw = localStorage.getItem(`${SEEN_KEY}_${userId}`)
    return raw ? Number(raw) || null : null
  } catch { return null }
}

function saveSeenId(userId: number, id: number) {
  try { localStorage.setItem(`${SEEN_KEY}_${userId}`, String(id)) } catch { /* private mode */ }
}

interface NotificationsApi {
  items: NotificationResponse[]
  unread: number
  /** Pull the list now — the bell calls this as its panel opens. */
  refresh: () => Promise<void>
  markAllRead: () => Promise<void>
  clearOne: (notificationId: number) => Promise<void>
  clearAll: () => Promise<void>
}

const NotificationsContext = createContext<NotificationsApi | null>(null)

export function NotificationsProvider({ children }: { children: React.ReactNode }) {
  const { user, suspended } = useAuth()
  const { showToast } = useToast()
  const { t } = useTranslation()
  const [items, setItems] = useState<NotificationResponse[]>([])
  const [unread, setUnread] = useState(0)

  const userId = suspended ? null : user?.id ?? null

  // Highest id already accounted for. null until the first load, which is what
  // stops the whole existing backlog from toasting the moment the app opens.
  const lastSeenId = useRef<number | null>(null)
  // Last unread count seen, used only to decide whether the list is worth
  // fetching. Ids remain the source of truth for what is actually new.
  const lastCount = useRef<number | null>(null)

  const load = useCallback(async (uid: number, announce: boolean) => {
    const list = await notificationsApi.list(uid)
    setItems(list)

    const unreadNow = list.filter(n => !n.isRead).length
    setUnread(unreadNow)
    lastCount.current = unreadNow

    const highest = list.reduce((max, n) => Math.max(max, n.id), 0)

    // Two conditions, and both matter. `announce` is false when the user opened
    // the bell — toasting at someone already reading the list is noise. The null
    // watermark is a device that has never seen this account, where every
    // notification is technically "new" and announcing the backlog is wrong.
    if (announce && lastSeenId.current !== null) {
      const fresh = list.filter(n => n.id > lastSeenId.current! && !n.isRead)
      // Through the same renderer the bell uses, so a toast and the panel entry
      // it corresponds to can never be in different languages.
      if (fresh.length === 1) showToast(notificationText(fresh[0], t).title, 'info')
      else if (fresh.length > 1) showToast(t('notifications.newCount', { count: fresh.length }), 'info')
    }

    // Advances regardless, so opening the bell also counts as having seen them.
    if (highest > (lastSeenId.current ?? 0)) {
      lastSeenId.current = highest
      saveSeenId(uid, highest)
    }
  }, [showToast, t])

  // Per-user watermark, restored from storage so a reopen can tell what arrived
  // while the app was closed. Null for an account this device has never seen,
  // which is the one case where nothing should be announced.
  useEffect(() => {
    lastSeenId.current = userId ? loadSeenId(userId) : null
    lastCount.current = null
    setItems([])
    setUnread(0)
  }, [userId])

  useEffect(() => {
    if (!userId) return
    let cancelled = false

    // On a device that already knows this user, this first load is what catches
    // anything that arrived while the app was closed.
    load(userId, true).catch(() => {})

    async function poll() {
      // A hidden tab doesn't need to know yet, and letting it accumulate means
      // one summarised toast on return instead of a queue of stale ones.
      if (document.hidden || cancelled) return
      try {
        const { unread: count } = await notificationsApi.unreadCount(userId!)
        // Any movement in either direction is worth a look — reading a
        // notification in another tab lowers the count, and a purely upward
        // check would then miss the next arrival that restores it.
        if (count !== lastCount.current) await load(userId!, true)
        else lastCount.current = count
      } catch {
        // A failed background poll is not the user's problem and has no fix
        // they could act on. It stays silent deliberately; the next tick
        // retries. (User-initiated fetches must still surface their errors.)
      }
    }

    const timer = setInterval(poll, POLL_MS)
    // Coming back to the tab shouldn't mean waiting out the rest of a tick.
    document.addEventListener('visibilitychange', poll)
    // Pushed the moment a notification is saved (and on every stream
    // reconnect, to catch up) — the poll above is only the fallback now.
    const pushed = () => { if (!cancelled) load(userId!, true).catch(() => {}) }
    const offNotification = onLiveEvent('notification', pushed)
    const offReady = onLiveEvent('ready', pushed)

    return () => {
      cancelled = true
      clearInterval(timer)
      document.removeEventListener('visibilitychange', poll)
      offNotification()
      offReady()
    }
  }, [userId, load])

  const refresh = useCallback(async () => {
    if (!userId) return
    await load(userId, false)
  }, [userId, load])

  const markAllRead = useCallback(async () => {
    if (!userId) return
    await notificationsApi.markAllRead(userId)
    // Clears the dot but deliberately leaves each item's own isRead alone: the
    // open panel should keep highlighting what was new when it opened, rather
    // than going flat under the user's eyes. The next poll brings them back
    // read, by which point the panel has served its purpose.
    setUnread(0)
    lastCount.current = 0
  }, [userId])

  /**
   * Dismissing removes the row locally as well as on the server, so the panel
   * reacts immediately rather than waiting out a poll tick.
   *
   * The watermark is deliberately left alone. It tracks the highest id the user
   * has been *told about*, and clearing an inbox does not un-tell them —
   * rewinding it would make the next poll re-toast everything that followed the
   * deleted row.
   */
  const clearOne = useCallback(async (notificationId: number) => {
    if (!userId) return
    const { unread: remaining } = await notificationsApi.clearOne(userId, notificationId)
    setItems(prev => prev.filter(n => n.id !== notificationId))
    setUnread(remaining)
    lastCount.current = remaining
  }, [userId])

  const clearAll = useCallback(async () => {
    if (!userId) return
    await notificationsApi.clearAll(userId)
    setItems([])
    setUnread(0)
    lastCount.current = 0
  }, [userId])

  const api = useMemo(
    () => ({ items, unread, refresh, markAllRead, clearOne, clearAll }),
    [items, unread, refresh, markAllRead, clearOne, clearAll],
  )

  return <NotificationsContext.Provider value={api}>{children}</NotificationsContext.Provider>
}

export function useNotifications(): NotificationsApi {
  const context = useContext(NotificationsContext)
  if (!context) throw new Error('useNotifications must be used inside <NotificationsProvider>')
  return context
}
