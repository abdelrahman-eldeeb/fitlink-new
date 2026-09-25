import { api } from './client'
import type {
  CoachPackageResponse, CreateCoachPackageRequest,
  ClientPackageResponse, PurchasePackageRequest,
  PackageCancellationDecisionResponse, AssignPackageCoachRequest,
  CoachPackageClientResponse, PackageVisit, PackageUsage,
} from '../types'

export const packagesApi = {
  /** Cash purchases awaiting confirmation that the money actually arrived. */
  listPendingPaymentsForCoach: (coachProfileId: number) =>
    api.get<ClientPackageResponse[]>(`/api/coaches/${coachProfileId}/package-payments/pending`),

  listPendingPaymentsForGym: (gymId: number) =>
    api.get<ClientPackageResponse[]>(`/api/gyms/${gymId}/package-payments/pending`),

  confirmPayment: (clientPackageId: number) =>
    api.patch<ClientPackageResponse>(`/api/client-packages/${clientPackageId}/payment/confirm`),

  rejectPayment: (clientPackageId: number) =>
    api.patch<ClientPackageResponse>(`/api/client-packages/${clientPackageId}/payment/reject`),

  create: (coachProfileId: number, req: CreateCoachPackageRequest) =>
    api.post<CoachPackageResponse>(`/api/coaches/${coachProfileId}/packages`, req),

  /** Gym places an in-person package on behalf of one of its affiliated coaches. */
  createForGymCoach: (gymId: number, coachProfileId: number, req: CreateCoachPackageRequest) =>
    api.post<CoachPackageResponse>(`/api/gyms/${gymId}/coaches/${coachProfileId}/packages`, req),

  listForCoach: (coachProfileId: number) =>
    api.get<CoachPackageResponse[]>(`/api/coaches/${coachProfileId}/packages`),

  deactivate: (packageId: number) =>
    api.patch<CoachPackageResponse>(`/api/packages/${packageId}/deactivate`),

  /** Permanent — refused server-side once anyone has bought the package. */
  delete: (packageId: number) => api.delete<void>(`/api/packages/${packageId}`),

  /** Deactivating is a pause, not a delete — this puts it back on sale. */
  reactivate: (packageId: number) =>
    api.patch<CoachPackageResponse>(`/api/packages/${packageId}/reactivate`),

  purchase: (req: PurchasePackageRequest, idempotencyKey: string) =>
    api.postIdempotent<ClientPackageResponse>('/api/client-packages/purchase', idempotencyKey, req),

  listForClient: (clientProfileId: number) =>
    api.get<ClientPackageResponse[]>(`/api/clients/${clientProfileId}/packages`),

  listClientsForCoach: (coachProfileId: number) =>
    api.get<CoachPackageClientResponse[]>(`/api/coaches/${coachProfileId}/package-clients`),

  listPendingCancellations: (coachProfileId: number) =>
    api.get<PackageCancellationDecisionResponse[]>(
      `/api/coaches/${coachProfileId}/package-cancellations/pending`),

  decideCancellation: (decisionId: number, decision: 'RETURN' | 'CONSUME') =>
    api.patch<PackageCancellationDecisionResponse>(
      `/api/package-cancellations/${decisionId}/decide`, { decision }),

  /** Client-facing "Memberships" panel — every gym-use (in-person) package
   *  from any of the gym's affiliated coaches, combined. */
  listGymUsePackages: (gymId: number) =>
    api.get<CoachPackageResponse[]>(`/api/gyms/${gymId}/coach-packages`),

  listPendingAssignmentsForGym: (gymId: number) =>
    api.get<ClientPackageResponse[]>(`/api/gyms/${gymId}/package-assignments/pending`),

  assignCoach: (clientPackageId: number, req: AssignPackageCoachRequest) =>
    api.patch<ClientPackageResponse>(`/api/client-packages/${clientPackageId}/assign-coach`, req),

  /** Walk-ins on this coach's package passes waiting to be completed (phase_bs). */
  pendingVisits: (coachProfileId: number) =>
    api.get<PackageVisit[]>(`/api/coaches/${coachProfileId}/package-visits/pending`),

  /** Completing a walk-in is what takes a session-count package's session. */
  completeVisit: (coachProfileId: number, visitId: number) =>
    api.patch<PackageVisit>(`/api/coaches/${coachProfileId}/package-visits/${visitId}/complete`),

  /** "Didn't happen" — nothing is taken. */
  cancelVisit: (coachProfileId: number, visitId: number) =>
    api.patch<PackageVisit>(`/api/coaches/${coachProfileId}/package-visits/${visitId}/cancel`),

  usage: (clientProfileId: number, clientPackageId: number) =>
    api.get<PackageUsage>(`/api/clients/${clientProfileId}/packages/${clientPackageId}/usage`),
}
