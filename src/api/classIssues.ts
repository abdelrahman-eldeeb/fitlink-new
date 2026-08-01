import { api } from './client'

export interface ClassIssueReportResponse {
  id: number
  classScheduleId: number
  className: string
  classDate: string
  gymId: number
  gymName: string
  reason: string
  status: 'OPEN' | 'RESOLVED'
  resolutionNotes: string | null
  createdAt: string
  resolvedAt: string | null
}

export const classIssuesApi = {
  raise: (gymId: number, classScheduleId: number, reason: string) =>
    api.post<ClassIssueReportResponse>(`/api/gyms/${gymId}/classes/${classScheduleId}/issues`, { reason }),

  listForGym: (gymId: number) =>
    api.get<ClassIssueReportResponse[]>(`/api/gyms/${gymId}/class-issues`),

  listOpen: () =>
    api.get<ClassIssueReportResponse[]>('/api/admin/class-issues/open'),

  resolve: (issueId: number, resolutionNotes: string) =>
    api.patch<ClassIssueReportResponse>(`/api/admin/class-issues/${issueId}/resolve`, { resolutionNotes }),
}
