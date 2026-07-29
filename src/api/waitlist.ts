import { api } from './client'
import type { WaitlistEntryResponse, BookingResponse } from '../types'

export const waitlistApi = {
  joinSlotWaitlist: (slotId: number, clientProfileId: number) =>
    api.post<WaitlistEntryResponse>(`/api/waitlist/slots/${slotId}?clientProfileId=${clientProfileId}`),

  joinClassWaitlist: (classScheduleId: number, clientProfileId: number) =>
    api.post<WaitlistEntryResponse>(`/api/waitlist/classes/${classScheduleId}?clientProfileId=${clientProfileId}`),

  leave: (entryId: number, clientProfileId: number) =>
    api.delete<void>(`/api/waitlist/${entryId}?clientProfileId=${clientProfileId}`),

  listForClient: (clientProfileId: number) =>
    api.get<WaitlistEntryResponse[]>(`/api/waitlist/clients/${clientProfileId}`),

  confirmSlotOffer: (entryId: number, clientProfileId: number, req: {
    sessionType: string
    price: number
    clientPackageId?: number | null
    clientMembershipId?: number | null
    promoCode?: string | null
    useCredit?: boolean | null
  }) =>
    api.post<BookingResponse>(`/api/waitlist/${entryId}/confirm-slot?clientProfileId=${clientProfileId}`, req),

  confirmClassOffer: (entryId: number, clientProfileId: number, promoCode: string | null) =>
    api.post<void>(`/api/waitlist/${entryId}/confirm-class?clientProfileId=${clientProfileId}`, { promoCode }),
}
