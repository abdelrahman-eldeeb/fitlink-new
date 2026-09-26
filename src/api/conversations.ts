import { api } from './client'

/** Why a conversation can't take new messages; the history stays readable. */
export type ConversationClosedReason =
  | 'PAYMENT_NOT_CONFIRMED' | 'COACH_BEING_ASSIGNED' | 'COACH_CHANGED'
  | 'ENDED' | 'USED_UP' | 'COACH_UNAVAILABLE' | 'CLIENT_UNAVAILABLE'

/** A coach ↔ client conversation about one package purchase (phase_bv). */
export interface ConversationResponse {
  id: number
  clientPackageId: number
  packageName: string
  coachProfileId: number
  coachName: string
  clientProfileId: number
  clientName: string
  /** Which side the signed-in user is on. */
  myRole: 'CLIENT' | 'COACH'
  canSend: boolean
  /** Absent while canSend is true (null fields are omitted from the JSON). */
  closedReason?: ConversationClosedReason | null
  createdAt: string
  lastMessageAt?: string | null
  lastMessagePreview?: string | null
  lastMessageMine?: boolean | null
  unreadCount: number
}

export interface MessageResponse {
  id: number
  conversationId: number
  senderRole: 'CLIENT' | 'COACH'
  /** Whether the signed-in user wrote it. */
  mine: boolean
  messageType: 'TEXT'
  /** Plain text — render as text, never as HTML. */
  content: string
  createdAt: string
}

export const MESSAGE_MAX_LENGTH = 2000
export const MESSAGE_PAGE_SIZE = 30

/** No ids of the caller anywhere: the server reads who they are from the session. */
export const conversationsApi = {
  /** Open (creating on first use) the conversation about this package. */
  openForPackage: (clientPackageId: number) =>
    api.post<ConversationResponse>(`/api/client-packages/${clientPackageId}/conversation`),

  inbox: () => api.get<ConversationResponse[]>('/api/conversations'),

  get: (conversationId: number) =>
    api.get<ConversationResponse>(`/api/conversations/${conversationId}`),

  /** Newest first; `before` is the oldest message id already held. */
  messages: (conversationId: number, before?: number) =>
    api.get<MessageResponse[]>(`/api/conversations/${conversationId}/messages?size=${MESSAGE_PAGE_SIZE}`
      + (before ? `&before=${before}` : '')),

  send: (conversationId: number, content: string) =>
    api.post<MessageResponse>(`/api/conversations/${conversationId}/messages`, { content }),

  /** Marks the conversation and its notifications read. */
  markRead: (conversationId: number) =>
    api.patch<void>(`/api/conversations/${conversationId}/read`),
}
