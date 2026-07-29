import { api } from './client'
import type { ClientDetailResponse } from '../types'

export const clientsApi = {
  getById: (clientProfileId: number) =>
    api.get<ClientDetailResponse>(`/api/clients/${clientProfileId}`),

  search: (search = '', gender?: string | null) => {
    const q = new URLSearchParams()
    if (search) q.set('search', search)
    if (gender) q.set('gender', gender)
    return api.get<ClientDetailResponse[]>(`/api/clients/search?${q}`)
  },
}
