import { api } from './client'
import type {
  CreateTourAreaRequest,
  GymTourResponse,
  SaveTourLinkRequest,
  UpdateTourAreaRequest,
} from '../types'

/** Admin → 360° Tours (phase_cb). Every write answers with the whole tour.
 *  Paths are spelled out in full: tools/extract-call-surface.mjs reads them. */

export const gymToursApi = {
  get: (gymId: number) =>
    api.get<GymTourResponse>(`/api/admin/gyms/${gymId}/tour`),

  deleteTour: (gymId: number) =>
    api.delete<void>(`/api/admin/gyms/${gymId}/tour`),

  publish: (gymId: number) =>
    api.post<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/publish`),

  unpublish: (gymId: number) =>
    api.post<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/unpublish`),

  setStart: (gymId: number, areaId: number) =>
    api.put<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/start`, { areaId }),

  addArea: (gymId: number, req: CreateTourAreaRequest) =>
    api.post<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/areas`, req),

  updateArea: (gymId: number, areaId: number, req: UpdateTourAreaRequest) =>
    api.patch<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/areas/${areaId}`, req),

  deleteArea: (gymId: number, areaId: number) =>
    api.delete<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/areas/${areaId}`),

  addLink: (gymId: number, areaId: number, req: SaveTourLinkRequest) =>
    api.post<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/areas/${areaId}/links`, req),

  updateLink: (gymId: number, areaId: number, linkId: number, req: SaveTourLinkRequest) =>
    api.put<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/areas/${areaId}/links/${linkId}`, req),

  deleteLink: (gymId: number, areaId: number, linkId: number) =>
    api.delete<GymTourResponse>(`/api/admin/gyms/${gymId}/tour/areas/${areaId}/links/${linkId}`),
}
