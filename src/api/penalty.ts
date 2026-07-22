import { api } from './client'
import type { PenaltyBalanceResponse, PenaltyChargeResponse } from '../types'

export const penaltyApi = {
  getBalance: (clientProfileId: number) =>
    api.get<PenaltyBalanceResponse>(`/api/clients/${clientProfileId}/penalty`),

  listCharges: (clientProfileId: number) =>
    api.get<PenaltyChargeResponse[]>(`/api/clients/${clientProfileId}/penalty/charges`),

  payOff: (clientProfileId: number) =>
    api.post<PenaltyBalanceResponse>(`/api/clients/${clientProfileId}/penalty/pay`),
}
