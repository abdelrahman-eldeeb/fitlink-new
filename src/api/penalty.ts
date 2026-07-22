import { api } from './client'
import type { PenaltyBalanceResponse, PenaltyChargeResponse } from '../types'

export const penaltyApi = {
  listCharges: (clientProfileId: number) =>
    api.get<PenaltyChargeResponse[]>(`/api/clients/${clientProfileId}/penalty/charges`),

  /** Simulated payment — brings a negative My Credit balance back up to zero. */
  payOff: (clientProfileId: number) =>
    api.post<PenaltyBalanceResponse>(`/api/clients/${clientProfileId}/penalty/pay`),
}
