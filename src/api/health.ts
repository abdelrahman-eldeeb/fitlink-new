import { api } from './client'
import type { AddHealthNoteRequest, HealthMetricResponse, HealthNoteResponse, LogHealthMetricRequest } from '../types'

export const healthApi = {
  logMetric: (clientProfileId: number, req: LogHealthMetricRequest) =>
    api.post<HealthMetricResponse>(`/api/clients/${clientProfileId}/health/metrics`, req),

  getProgressSeries: (clientProfileId: number) =>
    api.get<HealthMetricResponse[]>(`/api/clients/${clientProfileId}/health/metrics`),

  addNote: (clientProfileId: number, req: AddHealthNoteRequest) =>
    api.post<HealthNoteResponse>(`/api/clients/${clientProfileId}/health/notes`, req),

  listNotes: (clientProfileId: number) =>
    api.get<HealthNoteResponse[]>(`/api/clients/${clientProfileId}/health/notes`),
}
