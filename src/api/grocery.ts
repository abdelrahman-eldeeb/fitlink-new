import { api } from './client'
import type {
  CreateGroceryListRequestRequest,
  CreateGroceryTemplateRequest,
  GroceryDayResponse,
  GroceryListRequestResponse,
  GroceryListResponse,
  GroceryTemplateResponse,
  SaveCoachGroceryListRequest,
  SaveOwnGroceryListRequest,
} from '../types'

export const groceryApi = {
  // ── client ────────────────────────────────────────────────────────────

  /** Every day the client has a list for. Bucketed client-side off the
   *  server's `bucket` field — one call feeds all three tabs. */
  listLists: (clientProfileId: number) =>
    api.get<GroceryListResponse[]>(`/api/clients/${clientProfileId}/grocery/lists`),

  /** One day: what's on it, what's outstanding, and whether a coach list can
   *  be asked for. `listDate` is an ISO date (YYYY-MM-DD). */
  getDay: (clientProfileId: number, listDate: string) =>
    api.get<GroceryDayResponse>(`/api/clients/${clientProfileId}/grocery/days/${listDate}`),

  saveOwnList: (clientProfileId: number, listDate: string, req: SaveOwnGroceryListRequest) =>
    api.put<GroceryListResponse>(
      `/api/clients/${clientProfileId}/grocery/days/${listDate}/list`, req),

  /** Tick one item off in the shop. Works on a coach's list too — the whole
   *  list comes back, so the progress count never has to be guessed at. */
  setItemPurchased: (clientProfileId: number, listId: number, itemId: number, purchased: boolean) =>
    api.patch<GroceryListResponse>(
      `/api/clients/${clientProfileId}/grocery/lists/${listId}/items/${itemId}/purchased`,
      { purchased }),

  markCompleted: (clientProfileId: number, listId: number) =>
    api.patch<GroceryListResponse>(
      `/api/clients/${clientProfileId}/grocery/lists/${listId}/complete`, {}),

  deleteOwnList: (clientProfileId: number, listId: number) =>
    api.delete<void>(`/api/clients/${clientProfileId}/grocery/lists/${listId}`),

  /** Copy a list onto a free day — the weekly shop, without the retyping. */
  reuse: (clientProfileId: number, listId: number, targetDate: string) =>
    api.post<GroceryListResponse>(
      `/api/clients/${clientProfileId}/grocery/lists/${listId}/reuse`, { targetDate }),

  listRequests: (clientProfileId: number) =>
    api.get<GroceryListRequestResponse[]>(`/api/clients/${clientProfileId}/grocery/requests`),

  requestCoachList: (clientProfileId: number, req: CreateGroceryListRequestRequest) =>
    api.post<GroceryListRequestResponse>(`/api/clients/${clientProfileId}/grocery/requests`, req),

  cancelRequest: (clientProfileId: number, requestId: number) =>
    api.delete<void>(`/api/clients/${clientProfileId}/grocery/requests/${requestId}`),

  // ── coach ─────────────────────────────────────────────────────────────

  listCoachRequests: (coachProfileId: number, pendingOnly = false) =>
    api.get<GroceryListRequestResponse[]>(
      `/api/coaches/${coachProfileId}/grocery/requests?pendingOnly=${pendingOnly}`),

  listCoachLists: (coachProfileId: number, clientProfileId?: number) =>
    api.get<GroceryListResponse[]>(
      `/api/coaches/${coachProfileId}/grocery/lists`
      + (clientProfileId ? `?clientProfileId=${clientProfileId}` : '')),

  /** Write or rewrite one client-day. Fulfils that day's open request, if any,
   *  so answering a request and writing unprompted are the same call. */
  saveCoachList: (coachProfileId: number, req: SaveCoachGroceryListRequest) =>
    api.put<GroceryListResponse>(`/api/coaches/${coachProfileId}/grocery/lists`, req),

  declineRequest: (coachProfileId: number, requestId: number, reason: string) =>
    api.patch<GroceryListRequestResponse>(
      `/api/coaches/${coachProfileId}/grocery/requests/${requestId}/decline`, { reason }),

  // ── coach templates ───────────────────────────────────────────────────
  // Reusable lists with no client and no date. There is no "apply" call: the
  // screen loads a template's items into the list editor and saves through
  // saveCoachList, so the certificate/package/day rules are enforced in one
  // place rather than restated on a second write path.

  listTemplates: (coachProfileId: number) =>
    api.get<GroceryTemplateResponse[]>(`/api/coaches/${coachProfileId}/grocery-templates`),

  createTemplate: (coachProfileId: number, req: CreateGroceryTemplateRequest) =>
    api.post<GroceryTemplateResponse>(`/api/coaches/${coachProfileId}/grocery-templates`, req),

  updateTemplate: (coachProfileId: number, templateId: number, req: CreateGroceryTemplateRequest) =>
    api.put<GroceryTemplateResponse>(
      `/api/coaches/${coachProfileId}/grocery-templates/${templateId}`, req),

  deleteTemplate: (coachProfileId: number, templateId: number) =>
    api.delete<void>(`/api/coaches/${coachProfileId}/grocery-templates/${templateId}`),
}
