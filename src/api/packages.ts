import { api } from './client'
import type {
  CoachPackageResponse, CreateCoachPackageRequest,
  ClientPackageResponse, PurchasePackageRequest,
  PackageCancellationDecisionResponse,
} from '../types'

export const packagesApi = {
  create: (coachProfileId: number, req: CreateCoachPackageRequest) =>
    api.post<CoachPackageResponse>(`/api/coaches/${coachProfileId}/packages`, req),

  /** Gym places an in-person package on behalf of one of its affiliated coaches. */
  createForGymCoach: (gymId: number, coachProfileId: number, req: CreateCoachPackageRequest) =>
    api.post<CoachPackageResponse>(`/api/gyms/${gymId}/coaches/${coachProfileId}/packages`, req),

  listForCoach: (coachProfileId: number) =>
    api.get<CoachPackageResponse[]>(`/api/coaches/${coachProfileId}/packages`),

  deactivate: (packageId: number) =>
    api.patch<CoachPackageResponse>(`/api/packages/${packageId}/deactivate`),

  purchase: (req: PurchasePackageRequest) =>
    api.post<ClientPackageResponse>('/api/client-packages/purchase', req),

  listForClient: (clientProfileId: number) =>
    api.get<ClientPackageResponse[]>(`/api/clients/${clientProfileId}/packages`),

  listPendingCancellations: (coachProfileId: number) =>
    api.get<PackageCancellationDecisionResponse[]>(
      `/api/coaches/${coachProfileId}/package-cancellations/pending`),

  decideCancellation: (decisionId: number, decision: 'RETURN' | 'CONSUME') =>
    api.patch<PackageCancellationDecisionResponse>(
      `/api/package-cancellations/${decisionId}/decide`, { decision }),
}
