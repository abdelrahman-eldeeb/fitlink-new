import { api } from './client'
import type { DisputeResponse } from '../types'

export const disputesApi = {
  getByBookingId: (bookingId: number) =>
    api.get<DisputeResponse>(`/api/bookings/${bookingId}/dispute`),

  getByClassRegId: (classRegId: number) =>
    api.get<DisputeResponse>(`/api/class-registrations/${classRegId}/dispute`),

  raise: (req: {
    bookingId?: number | null
    classRegistrationId?: number | null
    raisedByUserId: number
    reason: string
  }) => {
    // Route to the correct endpoint based on which id is provided
    if (req.classRegistrationId) {
      return api.post<DisputeResponse>(
        `/api/class-registrations/${req.classRegistrationId}/dispute`,
        { raisedByUserId: req.raisedByUserId, reason: req.reason }
      )
    }
    return api.post<DisputeResponse>(
      `/api/bookings/${req.bookingId}/dispute`,
      { raisedByUserId: req.raisedByUserId, reason: req.reason }
    )
  },

  resolve: (disputeId: number, resolutionNotes: string, refundIssued: boolean) =>
    api.patch<DisputeResponse>(`/api/admin/disputes/${disputeId}/resolve`, {
      resolutionNotes, refundIssued,
    }),
}
