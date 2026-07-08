import { api } from './client'

export interface CertificationResponse {
  id: number
  coachProfileId: number
  title: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  rejectionReason: string | null
  uploadedAt: string
  pdfData: string   // full data URL (data:application/pdf or data:image/*)
}

export const certificationsApi = {
  /** All certs for a coach (used by the coach themselves). */
  list: (coachProfileId: number) =>
    api.get<CertificationResponse[]>(`/api/coaches/${coachProfileId}/certifications`),

  /** Only APPROVED certs — used by the client-facing profile view. */
  listApproved: (coachProfileId: number) =>
    api.get<CertificationResponse[]>(
      `/api/coaches/${coachProfileId}/certifications?approvedOnly=true`
    ),

  add: (coachProfileId: number, title: string, pdfData: string) =>
    api.post<CertificationResponse>(`/api/coaches/${coachProfileId}/certifications`, {
      title, pdfData,
    }),

  delete: (coachProfileId: number, certId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/certifications/${certId}`),
}
