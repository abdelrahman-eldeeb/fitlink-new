import { api } from './client'

export interface SessionTypeResponse { id: number; name: string; category: string }
export interface PricingResponse { sessionTypeId: number; sessionTypeName: string; priceEgp: number }
export interface PricingEntry { sessionTypeId: number; priceEgp: number }

export const sessionTypesApi = {
  listAll: (category?: 'COACH' | 'GYM') =>
    api.get<SessionTypeResponse[]>(`/api/session-types${category ? `?category=${category}` : ''}`),

  create: (name: string, category: 'COACH' | 'GYM') =>
    api.post<SessionTypeResponse>('/api/admin/session-types', { name, category }),

  getCoachPricing: (coachProfileId: number) =>
    api.get<PricingResponse[]>(`/api/coaches/${coachProfileId}/pricing`),

  setCoachPricing: (coachProfileId: number, entries: PricingEntry[]) =>
    api.put<PricingResponse[]>(`/api/coaches/${coachProfileId}/pricing`, { entries }),

  getGymPricing: (gymId: number) =>
    api.get<PricingResponse[]>(`/api/gyms/${gymId}/pricing`),

  setGymPricing: (gymId: number, entries: PricingEntry[]) =>
    api.put<PricingResponse[]>(`/api/gyms/${gymId}/pricing`, { entries }),
}
