import { api } from './client'
import type { ClientProfileResponse, UpdateBasicProfileRequest, UpdateClientProfileRequest, UserResponse } from '../types'

export const usersApi = {
  getById: (userId: number) => api.get<UserResponse>(`/api/users/${userId}`),

  getClientProfile: (userId: number) =>
    api.get<ClientProfileResponse>(`/api/users/${userId}/client-profile`),

  updateBasicProfile: (userId: number, req: UpdateBasicProfileRequest) =>
    api.patch<void>(`/api/users/${userId}/profile`, req),

  updateClientProfile: (userId: number, req: UpdateClientProfileRequest) =>
    api.patch<void>(`/api/users/${userId}/client-profile`, req),
}
