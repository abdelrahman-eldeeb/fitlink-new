import { api } from './client'
import type {
  CreatePromoCodeRequest,
  PromoCodeResponse,
  ValidatePromoCodeRequest,
  PromoCodeValidationResponse,
  PromoUsageStatsResponse,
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

  getUsageStats: (promoCodeId: number) =>
    api.get<PromoUsageStatsResponse>(`/api/admin/promo-codes/${promoCodeId}/usage`),

  getAllUsageStats: () =>
    api.get<PromoUsageStatsResponse[]>('/api/admin/promo-codes/usage'),
}
