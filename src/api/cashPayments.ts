import { api } from './client'

/** One outstanding cash payment — a session or a class, same shape either way. */
export interface PendingCashPayment {
  type: 'SESSION' | 'CLASS'
  /** Booking id for SESSION, class-registration id for CLASS. */
  id: number
  clientName: string
  title: string
  date: string
  startTime: string
  /** Window for marking unpaid opens here, closes an hour later. */
  endTime: string
  amountEgp: number
  paymentConfirmationStatus: 'PENDING' | 'CONFIRMED' | 'REJECTED'
}

export const cashPaymentsApi = {
  /** Sessions a coach took cash for and hasn't confirmed. */
  pendingSessionsForCoach: (coachProfileId: number) =>
    api.get<PendingCashPayment[]>(`/api/coaches/${coachProfileId}/session-payments/pending`),

  /** Same, for a gym settling on behalf of its affiliated coaches. */
  pendingSessionsForGym: (gymId: number) =>
    api.get<PendingCashPayment[]>(`/api/gyms/${gymId}/session-payments/pending`),

  pendingClassesForGym: (gymId: number) =>
    api.get<PendingCashPayment[]>(`/api/gyms/${gymId}/class-payments/pending`),

  confirm: (p: PendingCashPayment) =>
    api.patch<PendingCashPayment>(
      p.type === 'SESSION'
        ? `/api/bookings/${p.id}/payment/confirm`
        : `/api/class-registrations/${p.id}/payment/confirm`, {}),

  reject: (p: PendingCashPayment) =>
    api.patch<PendingCashPayment>(
      p.type === 'SESSION'
        ? `/api/bookings/${p.id}/payment/reject`
        : `/api/class-registrations/${p.id}/payment/reject`, {}),
}
