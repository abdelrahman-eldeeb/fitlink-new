import { api } from './client'
import type {
  CreateMembershipTierRequest, MembershipTierResponse,
  PurchaseMembershipRequest, ClientMembershipResponse,
  GymMembershipPurchaseResponse,
} from '../types'

export const membershipsApi = {
  create: (gymId: number, req: CreateMembershipTierRequest) =>
    api.post<MembershipTierResponse>(`/api/gyms/${gymId}/membership-tiers`, req),

  listForGym: (gymId: number) =>
    api.get<MembershipTierResponse[]>(`/api/gyms/${gymId}/membership-tiers`),

  deactivate: (membershipTierId: number) =>
    api.patch<MembershipTierResponse>(`/api/membership-tiers/${membershipTierId}/deactivate`),

  /** Permanent — refused server-side once anyone has bought the tier. */
  delete: (membershipTierId: number) =>
    api.delete<void>(`/api/membership-tiers/${membershipTierId}`),

  /** Puts a deactivated tier back on sale. */
  activate: (membershipTierId: number) =>
    api.patch<MembershipTierResponse>(`/api/membership-tiers/${membershipTierId}/activate`),

  purchase: (req: PurchaseMembershipRequest, idempotencyKey: string) =>
    api.postIdempotent<ClientMembershipResponse>('/api/client-memberships/purchase', idempotencyKey, req),

  listForClient: (clientProfileId: number) =>
    api.get<ClientMembershipResponse[]>(`/api/clients/${clientProfileId}/memberships`),

  listPurchasesForGym: (gymId: number) =>
    api.get<GymMembershipPurchaseResponse[]>(`/api/gyms/${gymId}/membership-purchases`),
}
