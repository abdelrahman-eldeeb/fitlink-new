import { api } from './client'
import type { SessionTypeResponse } from '../types'

export interface PricingResponse {
  sessionTypeId: number
  sessionTypeName: string
  priceEgp: number
}

export const sessionTypesApi = {
  listActive: (category?: 'COACH' | 'GYM') => {
    const qs = category ? `?category=${category}` : ''
    return api.get<SessionTypeResponse[]>(`/api/session-types${qs}`)
  },

  getCoachPricing: (coachProfileId: number) =>
    api.get<PricingResponse[]>(`/api/coaches/${coachProfileId}/pricing`),

  // Backend uses PUT and expects { entries: [...] } — not POST with { pricing: [...] }
  saveCoachPricing: (coachProfileId: number, entries: { sessionTypeId: number; priceEgp: number }[]) =>
    api.put<PricingResponse[]>(`/api/coaches/${coachProfileId}/pricing`, { entries }),

  getGymPricing: (gymId: number) =>
    api.get<PricingResponse[]>(`/api/gyms/${gymId}/pricing`),

  saveGymPricing: (gymId: number, entries: { sessionTypeId: number; priceEgp: number }[]) =>
    api.put<PricingResponse[]>(`/api/gyms/${gymId}/pricing`, { entries }),

  getCoachPricingForBooking: (coachProfileId: number) =>
    api.get<PricingResponse[]>(`/api/coaches/${coachProfileId}/pricing`),
}
