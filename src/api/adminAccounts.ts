import { api } from './client'
import type { UserResponse } from '../types'

export interface CreateAdminRequest {
  email: string
  password: string
  fullName: string
}

export const adminAccountsApi = {
  /** Admin-only: create another admin account directly. */
  createAdmin: (req: CreateAdminRequest) =>
    api.post<UserResponse>('/api/auth/admin/admins', req),
}
