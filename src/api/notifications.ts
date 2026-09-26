import { api } from './client'

export interface NotificationResponse {
  id: number
  /** English, always present. The fallback when there is no key — and what
   *  rows written before notifications were translatable carry. */
  title: string
  body: string
  isRead: boolean
  createdAt: string
  /** i18n key under `notif.`, e.g. "booking.created" → notif.booking.created.
   *  Null on pre-translation rows. Render via lib/notificationText. */
  messageKey: string | null
  /** Interpolation values for messageKey. */
  params: Record<string, string>
  /** What the notification is about, when it can be opened — "CONVERSATION"
   *  with the conversation's id. Absent otherwise (nulls are omitted). */
  refType?: string | null
  refId?: number | null
}

/** Keyed by userId, not profileId — the same inbox serves every role. */
export const notificationsApi = {
  list: (userId: number) =>
    api.get<NotificationResponse[]>(`/api/users/${userId}/notifications`),

  unreadCount: (userId: number) =>
    api.get<{ unread: number }>(`/api/users/${userId}/notifications/unread-count`),

  markAllRead: (userId: number) =>
    api.patch<{ unread: number }>(`/api/users/${userId}/notifications/read`),

  /** Both return the remaining unread count, so the bell's badge updates off
   *  the same response rather than a follow-up request. */
  clearOne: (userId: number, notificationId: number) =>
    api.delete<{ unread: number }>(`/api/users/${userId}/notifications/${notificationId}`),

  clearAll: (userId: number) =>
    api.delete<{ unread: number }>(`/api/users/${userId}/notifications`),
}
