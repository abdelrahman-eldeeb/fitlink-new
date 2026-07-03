// Append these exports to your existing api/admin.ts, or keep as a separate import.
// These sit alongside the existing adminApi / disputesApi exports.

import { api } from './client'
import type { UserResponse } from '../types'

export interface CreateAdminRequest {
  email: string
  password: string
  fullName: string
  phoneNumber: string | null
}

export const adminAccountsApi = {
  /** Admin-only: create another admin account directly. */
  createAdmin: (req: CreateAdminRequest) =>
    api.post<UserResponse>('/api/admin/admins', req),
}
