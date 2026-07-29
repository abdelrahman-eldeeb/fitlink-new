import { api } from './client'
import type { PortfolioPhotoResponse } from '../types'

export const portfolioApi = {
  list: (coachProfileId: number) =>
    api.get<PortfolioPhotoResponse[]>(`/api/coaches/${coachProfileId}/portfolio`),

  add: (coachProfileId: number, req: { imageData: string; caption: string | null; consentConfirmed: boolean }) =>
    api.post<PortfolioPhotoResponse>(`/api/coaches/${coachProfileId}/portfolio`, req),

  delete: (coachProfileId: number, photoId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/portfolio/${photoId}`),
}
