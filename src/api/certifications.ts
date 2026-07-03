import { api } from './client'

export interface CertificationResponse {
  id: number
  coachProfileId: number
  title: string
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  rejectionReason: string | null
  uploadedAt: string
}

export const certificationsApi = {
  list: (coachProfileId: number) =>
    api.get<CertificationResponse[]>(`/api/coaches/${coachProfileId}/certifications`),

  add: (coachProfileId: number, title: string, pdfData: string) =>
    api.post<CertificationResponse>(`/api/coaches/${coachProfileId}/certifications`, {
      title,
      pdfData,
    }),

  delete: (coachProfileId: number, certId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/certifications/${certId}`),
}
