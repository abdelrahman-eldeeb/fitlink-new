import { api } from './client'
import type { Specialty } from '../types'

export const specialtiesApi = {
  listActive: () => api.get<Specialty[]>('/api/specialties'),
}
