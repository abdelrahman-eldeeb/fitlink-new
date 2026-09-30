import { api } from './client'
import type { NutritionEligibilityResponse } from '../types'

/** TRAINING is the certificate every coach needs to be approved at all;
 *  NUTRITION is the optional second one that unlocks diet plans. */
export type CertificationKind = 'TRAINING' | 'NUTRITION'

export interface CertificationResponse {
  id: number
  coachProfileId: number
  title: string
  kind: CertificationKind
  status: 'PENDING' | 'APPROVED' | 'REJECTED'
  rejectionReason: string | null
  uploadedAt: string
  /** Where to load the document: a signed R2 URL that expires after ~15
   *  minutes, or the data URL of a certificate uploaded before R2. */
  pdfData?: string
  /** application/pdf or an image type — the URL no longer says which. */
  contentType?: string
}

export const certificationsApi = {
  /** Coach sees all their own certs (all statuses). Includes pdfData on each row. */
  list: (coachProfileId: number) =>
    api.get<CertificationResponse[]>(`/api/coaches/${coachProfileId}/certifications`),

  /** Client sees only APPROVED certs with pdfData for viewing. */
  listApproved: (coachProfileId: number) =>
    api.get<CertificationResponse[]>(
      `/api/coaches/${coachProfileId}/certifications?approvedOnly=true`
    ),

  add: (coachProfileId: number, title: string, pdfData: string,
        kind: CertificationKind = 'TRAINING') =>
    api.post<CertificationResponse>(`/api/coaches/${coachProfileId}/certifications`, {
      title,
      pdfData,
      kind,
    }),

  delete: (coachProfileId: number, certId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/certifications/${certId}`),

  /** Whether this coach may sell and write diet plans, and why not when they
   *  can't — derived from their nutrition certificate, never stored. */
  nutritionEligibility: (coachProfileId: number) =>
    api.get<NutritionEligibilityResponse>(
      `/api/coaches/${coachProfileId}/nutrition-eligibility`
    ),
}
