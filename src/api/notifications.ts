import { api } from './client'

export interface NotificationResponse {
  id: number
  title: string
  body: string
  isRead: boolean
  createdAt: string
}

/** Keyed by userId, not profileId — the same inbox serves every role. */
export const notificationsApi = {
  list: (userId: number) =>
    api.get<NotificationResponse[]>(`/api/users/${userId}/notifications`),

  unreadCount: (userId: number) =>
    api.get<{ unread: number }>(`/api/users/${userId}/notifications/unread-count`),

  markAllRead: (userId: number) =>
    api.patch<{ unread: number }>(`/api/users/${userId}/notifications/read`),
}
