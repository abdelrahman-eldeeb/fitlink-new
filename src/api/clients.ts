import { api } from './client'
import type { ClientDetailResponse } from '../types'

export const clientsApi = {
  getById: (clientProfileId: number) =>
    api.get<ClientDetailResponse>(`/api/clients/${clientProfileId}`),
}
