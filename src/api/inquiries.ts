import { api } from './client'

export interface InquiryResponse {
  id: number
  coachProfileId: number; coachName: string
  clientProfileId: number; clientFullName: string
  message: string | null
  status: string
  sentAt: string
}

export const inquiriesApi = {
  send: (coachProfileId: number, clientProfileId: number, message: string) =>
    api.post<InquiryResponse>(`/api/coaches/${coachProfileId}/inquiries`, { clientProfileId, message }),

  listForCoach: (coachProfileId: number) =>
    api.get<InquiryResponse[]>(`/api/coaches/${coachProfileId}/inquiries`),

  listForClient: (clientProfileId: number) =>
    api.get<InquiryResponse[]>(`/api/clients/${clientProfileId}/inquiries`),

  respond: (inquiryId: number, decision: 'ACCEPTED' | 'DECLINED') =>
    api.patch<InquiryResponse>(`/api/inquiries/${inquiryId}/respond`, { decision }),
}
