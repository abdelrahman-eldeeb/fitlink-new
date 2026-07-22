import { api } from './client'
import type {
  CreateMembershipTierRequest, MembershipTierResponse,
  PurchaseMembershipRequest, ClientMembershipResponse,
} from '../types'

export const membershipsApi = {
  create: (gymId: number, req: CreateMembershipTierRequest) =>
    api.post<MembershipTierResponse>(`/api/gyms/${gymId}/membership-tiers`, req),

  listForGym: (gymId: number) =>
    api.get<MembershipTierResponse[]>(`/api/gyms/${gymId}/membership-tiers`),

  deactivate: (membershipTierId: number) =>
    api.patch<MembershipTierResponse>(`/api/membership-tiers/${membershipTierId}/deactivate`),

  purchase: (req: PurchaseMembershipRequest) =>
    api.post<ClientMembershipResponse>('/api/client-memberships/purchase', req),

  listForClient: (clientProfileId: number) =>
    api.get<ClientMembershipResponse[]>(`/api/clients/${clientProfileId}/memberships`),
}
