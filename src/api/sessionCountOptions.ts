import { api } from './client'
import type { SessionCountOption } from '../types'

export const sessionCountOptionsApi = {
  listActive: () => api.get<SessionCountOption[]>('/api/session-count-options'),

  listAll: () => api.get<SessionCountOption[]>('/api/admin/session-count-options'),

  create: (sessionCount: number) =>
    api.post<SessionCountOption>('/api/admin/session-count-options', { sessionCount }),

  update: (id: number, req: { sessionCount?: number | null; isActive?: boolean | null }) =>
    api.patch<SessionCountOption>(`/api/admin/session-count-options/${id}`, req),
}
