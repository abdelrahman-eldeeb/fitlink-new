import { api } from './client'
import type {
  CreateLoyaltyPerkRequest,
  LoyaltyPerkResponse,
  LoyaltyPerkRedemptionResponse,
  PerkAnalyticsResponse,
} from '../types'

export const loyaltyApi = {
  listActivePerks: () =>
    api.get<LoyaltyPerkResponse[]>('/api/loyalty-perks'),

  redeem: (perkId: number, clientProfileId: number) =>
    api.post<LoyaltyPerkRedemptionResponse>(`/api/loyalty-perks/${perkId}/redeem?clientProfileId=${clientProfileId}`, {}),

  listRedemptionsForClient: (clientProfileId: number) =>
    api.get<LoyaltyPerkRedemptionResponse[]>(`/api/clients/${clientProfileId}/loyalty-redemptions`),

  // admin
  create: (req: CreateLoyaltyPerkRequest) =>
    api.post<LoyaltyPerkResponse>('/api/admin/loyalty-perks', req),

  listAll: () =>
    api.get<LoyaltyPerkResponse[]>('/api/admin/loyalty-perks'),

  toggleActive: (perkId: number) =>
    api.patch<LoyaltyPerkResponse>(`/api/admin/loyalty-perks/${perkId}/toggle`, {}),

  // coach / gym analytics
  analyticsForCoach: (coachProfileId: number) =>
    api.get<PerkAnalyticsResponse[]>(`/api/coaches/${coachProfileId}/loyalty-perks/analytics`),

  analyticsForGym: (gymId: number) =>
    api.get<PerkAnalyticsResponse[]>(`/api/gyms/${gymId}/loyalty-perks/analytics`),
}
