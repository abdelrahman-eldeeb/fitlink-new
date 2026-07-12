import { api } from './client'

export interface CertificationResponse {
  id: number
  coachProfileId: number
  title: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  rejectionReason: string | null
  uploadedAt: string
  pdfData?: string   // only present when backend returns it (approved certs for clients)
}

export const certificationsApi = {
  /** Coach sees all their own certs (all statuses, no pdfData in list). */
  list: (coachProfileId: number) =>
    api.get<CertificationResponse[]>(`/api/coaches/${coachProfileId}/certifications`),

  /** Client sees only APPROVED certs with pdfData for viewing. */
  listApproved: (coachProfileId: number) =>
    api.get<CertificationResponse[]>(
      `/api/coaches/${coachProfileId}/certifications?approvedOnly=true`
    ),

  add: (coachProfileId: number, title: string, pdfData: string) =>
    api.post<CertificationResponse>(`/api/coaches/${coachProfileId}/certifications`, {
      title,
      pdfData,
    }),

  delete: (coachProfileId: number, certId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/certifications/${certId}`),
}
