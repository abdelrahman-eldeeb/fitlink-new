import { api } from './client'
import type { Specialty } from '../types'

export const specialtiesApi = {
  listActive: () => api.get<Specialty[]>('/api/specialties'),

  listAll: () => api.get<Specialty[]>('/api/admin/specialties'),

  create: (name: string) =>
    api.post<Specialty>('/api/admin/specialties', { name }),

  update: (specialtyId: number, req: { name?: string | null; isActive?: boolean | null }) =>
    api.patch<Specialty>(`/api/admin/specialties/${specialtyId}`, req),
}
