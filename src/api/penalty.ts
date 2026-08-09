import { api } from './client'
import type {
  PenaltyAppealResponse,
  PenaltyBalanceResponse,
  PenaltyChargeResponse,
  RespondPenaltyAppealRequest,
  SubmitPenaltyAppealRequest,
} from '../types'

export const penaltyApi = {
  listCharges: (clientProfileId: number) =>
    api.get<PenaltyChargeResponse[]>(`/api/clients/${clientProfileId}/penalty/charges`),

  /** Simulated payment — brings a negative My Credit balance back up to zero. */
  payOff: (clientProfileId: number) =>
    api.post<PenaltyBalanceResponse>(`/api/clients/${clientProfileId}/penalty/pay`),

  listChargesForGym: (gymId: number) =>
    api.get<PenaltyChargeResponse[]>(`/api/gyms/${gymId}/penalty/charges`),

  getGymBalance: (gymId: number) =>
    api.get<PenaltyBalanceResponse>(`/api/gyms/${gymId}/penalty/balance`),

  /** Late-cancellation fees this gym was compensated with (money in, not owed). */
  listCompensationForGym: (gymId: number) =>
    api.get<PenaltyChargeResponse[]>(`/api/gyms/${gymId}/penalty/compensation`),

  /** Settle what the gym owes, unblocking its scheduling actions. */
  payOffGym: (gymId: number) =>
    api.post<PenaltyBalanceResponse>(`/api/gyms/${gymId}/penalty/pay`),

  /** Simulated cash-out — pays a positive balance out and resets it to zero. */
  redeemGymCredit: (gymId: number) =>
    api.post<PenaltyBalanceResponse>(`/api/gyms/${gymId}/penalty/redeem`),

  listChargesForCoach: (coachProfileId: number) =>
    api.get<PenaltyChargeResponse[]>(`/api/coaches/${coachProfileId}/penalty/charges`),

  /** Late-cancellation fees this coach was compensated with (money in, not owed). */
  listCompensationForCoach: (coachProfileId: number) =>
    api.get<PenaltyChargeResponse[]>(`/api/coaches/${coachProfileId}/penalty/compensation`),

  /** Settle what the coach owes, unblocking their availability actions. */
  payOffCoach: (coachProfileId: number) =>
    api.post<PenaltyBalanceResponse>(`/api/coaches/${coachProfileId}/penalty/pay`),

  redeemCoachCredit: (coachProfileId: number) =>
    api.post<PenaltyBalanceResponse>(`/api/coaches/${coachProfileId}/penalty/redeem`),
}

/** US-65 — appealing a single penalty charge. */
export const penaltyAppealsApi = {
  submit: (penaltyChargeId: number, request: SubmitPenaltyAppealRequest) =>
    api.post<PenaltyAppealResponse>(`/api/penalty-charges/${penaltyChargeId}/appeals`, request),

  listForCharge: (penaltyChargeId: number) =>
    api.get<PenaltyAppealResponse[]>(`/api/penalty-charges/${penaltyChargeId}/appeals`),

  listPending: () =>
    api.get<PenaltyAppealResponse[]>('/api/admin/penalty-appeals'),

  respond: (appealId: number, request: RespondPenaltyAppealRequest) =>
    api.patch<PenaltyAppealResponse>(`/api/admin/penalty-appeals/${appealId}/respond`, request),
}
