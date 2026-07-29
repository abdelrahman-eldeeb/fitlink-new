import { api } from './client'
import type { ReferralSummaryResponse } from '../types'

export const referralApi = {
  getSummary: (clientProfileId: number) =>
    api.get<ReferralSummaryResponse>(`/api/clients/${clientProfileId}/referral-summary`),
}
