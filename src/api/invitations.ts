import { api } from './client'

export interface InvitationResponse {
  id: number; gymId: number; gymName: string;
  coachProfileId: number; coachName: string;
  positionId: number | null; positionTitle: string | null;
  message: string | null; contactEmail: string | null; contactPhone: string | null;
  status: string; sentAt: string;
}

export const invitationsApi = {
  send: (gymId: number, coachProfileId: number, positionId: number | null, message: string) =>
    api.post<InvitationResponse>(`/api/gyms/${gymId}/invitations`, { coachProfileId, positionId, message }),

  listForGym: (gymId: number) =>
    api.get<InvitationResponse[]>(`/api/gyms/${gymId}/invitations`),

  listForCoach: (coachProfileId: number) =>
    api.get<InvitationResponse[]>(`/api/coaches/${coachProfileId}/invitations`),

  respond: (invitationId: number, decision: 'ACCEPTED' | 'DECLINED') =>
    api.patch<InvitationResponse>(`/api/invitations/${invitationId}/respond`, { decision }),
}
