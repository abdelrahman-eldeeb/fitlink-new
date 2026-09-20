import { api } from './client'
import type {
  CreatePromoCodeRequest,
  PromoCodeResponse,
  ValidatePromoCodeRequest,
  PromoCodeValidationResponse,
  PromoUsageStatsResponse,
  UpdateMaxPerClientRequest,
  PromoAudienceOption,
} from '../types'

export const promoCodesApi = {
  validate: (req: ValidatePromoCodeRequest) =>
    api.post<PromoCodeValidationResponse>('/api/promo-codes/validate', req),

  create: (req: CreatePromoCodeRequest) =>
    api.post<PromoCodeResponse>('/api/admin/promo-codes', req),

  listAll: () =>
    api.get<PromoCodeResponse[]>('/api/admin/promo-codes'),

  toggleActive: (promoCodeId: number) =>
    api.patch<PromoCodeResponse>(`/api/admin/promo-codes/${promoCodeId}/toggle`, {}),

  updateMaxPerClient: (promoCodeId: number, req: UpdateMaxPerClientRequest) =>
    api.patch<PromoCodeResponse>(`/api/admin/promo-codes/${promoCodeId}/max-per-client`, req),

  /** The create form's picker: clients, coaches or gyms by name or email (up to 20). */
  searchAudience: (type: 'CLIENT' | 'COACH' | 'GYM', q: string) =>
    api.get<PromoAudienceOption[]>(
      `/api/admin/promo-codes/audience-options?type=${type}&q=${encodeURIComponent(q)}`),

  getUsageStats: (promoCodeId: number) =>
    api.get<PromoUsageStatsResponse>(`/api/admin/promo-codes/${promoCodeId}/usage`),

  getAllUsageStats: () =>
    api.get<PromoUsageStatsResponse[]>('/api/admin/promo-codes/usage'),
}
