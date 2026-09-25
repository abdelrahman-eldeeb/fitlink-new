import { api } from './client'

/**
 * One place with money on it in a class cancelled for having no coach.
 * HELD — still in admin credit, refundable here for `refundable`;
 * REFUNDED — refunded from this queue; PAID_OUT — the money left admin credit
 * before the class was cancelled (sent, or cash to the gym): a dispute's.
 */
export interface NoCoachParticipant {
  registrationId: number
  paymentId: number
  clientProfileId: number
  clientName: string
  /** 'CASH' only on places taken before cash was removed. */
  paymentMethod: 'VISA' | 'TOKENS' | 'CASH' | 'MEMBERSHIP'
  amountPaid: number
  refundable: number
  status: 'HELD' | 'REFUNDED' | 'PAID_OUT'
  refundedAt: string | null
}

export interface NoCoachCancelledClass {
  classScheduleId: number
  className: string
  classDate: string
  startTime: string
  endTime: string
  gymId: number
  gymName: string
  cancelledAt: string
  refundableCount: number
  refundableTotal: number
  participants: NoCoachParticipant[]
}

export interface NoCoachRefundAllResponse {
  refunded: number
  total: number
}

/** Admin's "Classes cancelled for no coach" (backend phase_bl). */
export const noCoachCancellationsApi = {
  list: () =>
    api.get<NoCoachCancelledClass[]>('/api/admin/classes/no-coach-cancellations'),

  refundOne: (registrationId: number) =>
    api.post<NoCoachParticipant>(`/api/admin/classes/no-coach-cancellations/registrations/${registrationId}/refund`, {}),

  refundAll: (classScheduleId: number) =>
    api.post<NoCoachRefundAllResponse>(`/api/admin/classes/no-coach-cancellations/${classScheduleId}/refund-all`, {}),
}
