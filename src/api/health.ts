import { api } from './client'
import type {
  AddHealthMetricAnnotationRequest,
  AddHealthNoteRequest,
  HealthMetricAnnotationResponse,
  HealthMetricResponse,
  HealthNoteResponse,
  LogHealthMetricRequest,
} from '../types'

export const healthApi = {
  logMetric: (clientProfileId: number, req: LogHealthMetricRequest) =>
    api.post<HealthMetricResponse>(`/api/clients/${clientProfileId}/health/metrics`, req),

  getProgressSeries: (clientProfileId: number) =>
    api.get<HealthMetricResponse[]>(`/api/clients/${clientProfileId}/health/metrics`),

  addNote: (clientProfileId: number, req: AddHealthNoteRequest) =>
    api.post<HealthNoteResponse>(`/api/clients/${clientProfileId}/health/notes`, req),

  listNotes: (clientProfileId: number) =>
    api.get<HealthNoteResponse[]>(`/api/clients/${clientProfileId}/health/notes`),

  /** The same notes, for the coach of one upcoming or completed booking. Only a
      completed session opens the client's whole record to a coach (FL-17), so
      the plan editor reads the injury warning through the booking instead. */
  listNotesForBooking: (bookingId: number) =>
    api.get<HealthNoteResponse[]>(`/api/bookings/${bookingId}/health-notes`),

  addMetricAnnotation: (healthMetricId: number, req: AddHealthMetricAnnotationRequest) =>
    api.post<HealthMetricAnnotationResponse>(`/api/health-metrics/${healthMetricId}/annotations`, req),

  listMetricAnnotations: (healthMetricId: number) =>
    api.get<HealthMetricAnnotationResponse[]>(`/api/health-metrics/${healthMetricId}/annotations`),
}
