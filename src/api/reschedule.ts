import { api } from './client'
import type { ProposeRescheduleRequest, RescheduleRequestResponse } from '../types'

export const rescheduleApi = {
  propose: (bookingId: number, req: ProposeRescheduleRequest) =>
    api.post<RescheduleRequestResponse>(`/api/bookings/${bookingId}/reschedule-requests`, req),

  listForBooking: (bookingId: number) =>
    api.get<RescheduleRequestResponse[]>(`/api/bookings/${bookingId}/reschedule-requests`),

  /** paymentMethod is required only when the move costs more (priceDifference > 0). */
  approve: (requestId: number, approverProfileId: number, approverRole: 'CLIENT' | 'COACH',
            paymentMethod?: 'VISA') =>
    api.patch<RescheduleRequestResponse>(
      `/api/reschedule-requests/${requestId}/approve?approverProfileId=${approverProfileId}&approverRole=${approverRole}`,
      { paymentMethod: paymentMethod ?? null }),

  reject: (requestId: number, approverProfileId: number, approverRole: 'CLIENT' | 'COACH') =>
    api.patch<RescheduleRequestResponse>(
      `/api/reschedule-requests/${requestId}/reject?approverProfileId=${approverProfileId}&approverRole=${approverRole}`),
}
