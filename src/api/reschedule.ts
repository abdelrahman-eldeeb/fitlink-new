import { api } from './client'
import type { ProposeRescheduleRequest, RescheduleRequestResponse } from '../types'

export const rescheduleApi = {
  propose: (bookingId: number, req: ProposeRescheduleRequest) =>
    api.post<RescheduleRequestResponse>(`/api/bookings/${bookingId}/reschedule-requests`, req),

  listForBooking: (bookingId: number) =>
    api.get<RescheduleRequestResponse[]>(`/api/bookings/${bookingId}/reschedule-requests`),

  approve: (requestId: number, approverProfileId: number, approverRole: 'CLIENT' | 'COACH') =>
    api.patch<RescheduleRequestResponse>(
      `/api/reschedule-requests/${requestId}/approve?approverProfileId=${approverProfileId}&approverRole=${approverRole}`),

  reject: (requestId: number, approverProfileId: number, approverRole: 'CLIENT' | 'COACH') =>
    api.patch<RescheduleRequestResponse>(
      `/api/reschedule-requests/${requestId}/reject?approverProfileId=${approverProfileId}&approverRole=${approverRole}`),
}
