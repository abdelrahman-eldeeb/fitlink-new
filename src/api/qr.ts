import { api } from './client'
import type {
  MyQrResponse, QrVerifyResponse, AdminQrResponse, QrDetailResponse,
  QrScanEventResponse, QrStatsResponse, PlatformCreditResponse, PayoutResponse, WaitingPayoutResponse, PayoutShare, PayoutEventPage,
} from '../types'

/**
 * QR settlement credentials.
 *
 * Note what is absent: there is no endpoint here that fetches a token. The
 * server mints one, hashes it, encrypts it and draws it into a PNG — the image
 * URL is the only thing the client ever holds, so no live credential sits in
 * page memory for injected script to read. `imageUrl` is a path, not a blob.
 */
export const qrApi = {
  /** Everything currently live for this user. */
  mine: (userId: number) => api.get<MyQrResponse[]>(`/api/users/${userId}/qr`),

  /**
   * A fresh gym-entry pass, revoking the previous one.
   *
   * Called every time the membership card is opened and again as each pass
   * nears expiry — the rotation is the point. A screenshot someone forwards is
   * already dead by the time it arrives.
   */
  entryPass: (userId: number, membershipId: number) =>
    api.post<MyQrResponse>(`/api/users/${userId}/memberships/${membershipId}/entry-pass`, {}),

  /**
   * A fresh package pass, revoking the previous one — the package counterpart
   * of entryPass. Bound to this device's session: its image is served to no
   * other session, and the code is refused once this one signs out.
   */
  packagePass: (userId: number, clientPackageId: number) =>
    api.post<MyQrResponse>(`/api/users/${userId}/packages/${clientPackageId}/pass`, {}),

  /**
   * Present what the in-app scanner read — the whole `FITLINK:REDEEM:v1:…`
   * payload, which the server unwraps itself.
   *
   * The scanner's identity is NOT sent. It comes from the session behind the
   * request, which is the whole point of the change that added authentication:
   * a caller who could name themselves could name anyone.
   *
   * A refusal comes back as a 200 with a refusing body rather than a 4xx, so the
   * caller reads `status` rather than catching. The one exception is rate
   * limiting (429) and an account that holds no scanner (403, a client or an
   * admin) — `api` throws on both, and ScanClientQr tells them apart.
   */
  verify: (scanned: string) =>
    api.post<QrVerifyResponse>('/api/qr/verify', { token: scanned }),
}

/**
 * The payee's side of Send money: card/credit money admin credit holds for this
 * coach or gym, and whether it waits on a scan or only on admin. Owner-only.
 */
export const payoutsApi = {
  waitingForCoach: (coachProfileId: number) =>
    api.get<WaitingPayoutResponse[]>(`/api/coaches/${coachProfileId}/payouts/waiting`),
  waitingForGym: (gymId: number) =>
    api.get<WaitingPayoutResponse[]>(`/api/gyms/${gymId}/payouts/waiting`),
}

export const qrAdminApi = {
  stats: () => api.get<QrStatsResponse>('/api/admin/qr/stats'),
  list: (params: { status?: string; liveOnly?: boolean; limit?: number } = {}) => {
    const q = new URLSearchParams()
    if (params.status) q.set('status', params.status)
    if (params.liveOnly) q.set('liveOnly', 'true')
    if (params.limit) q.set('limit', String(params.limit))
    const qs = q.toString()
    return api.get<AdminQrResponse[]>(`/api/admin/qr${qs ? `?${qs}` : ''}`)
  },
  detail: (publicId: string) => api.get<QrDetailResponse>(`/api/admin/qr/${publicId}`),
  alerts: (limit = 50) => api.get<QrScanEventResponse[]>(`/api/admin/qr/alerts?limit=${limit}`),
  revoke: (publicId: string, reason: string) =>
    api.post<AdminQrResponse>(`/api/admin/qr/${publicId}/revoke`, { reason }),
  regenerate: (publicId: string) =>
    api.post<AdminQrResponse>(`/api/admin/qr/${publicId}/regenerate`, {}),
  /**
   * Send money: card/credit money held in admin credit, and sending it to the
   * coach/gym. The server refuses a send unless the code was scanned in the app
   * by the booked coach or gym — `readyToSend` is a hint for the button only.
   */
  payouts: () => api.get<PayoutResponse[]>('/api/admin/payouts'),
  /** `share`: COACH ("Send to coach"), GYM ("Send to gym") or ALL. A
   *  membership has only the gym's share. Each share goes once — the server decides. */
  sendPayout: (p: Pick<PayoutResponse, 'source' | 'id'>, share: PayoutShare = 'ALL', reason?: string) =>
    api.post<PayoutResponse>(p.source === 'MEMBERSHIP'
      ? `/api/admin/payouts/memberships/${p.id}/send`
      : `/api/admin/payouts/payments/${p.id}/send?share=${share}`, reason ? { reason } : {}),
  /** Park a share (or every share, ALL): it stays eligible and listed, and
   *  Send refuses it until the hold is released. A membership has one share. */
  holdPayout: (p: Pick<PayoutResponse, 'source' | 'id'>, share: PayoutShare = 'ALL', reason?: string) =>
    api.post<PayoutResponse>(p.source === 'MEMBERSHIP'
      ? `/api/admin/payouts/memberships/${p.id}/hold`
      : `/api/admin/payouts/payments/${p.id}/hold?share=${share}`, reason ? { reason } : {}),
  releasePayoutHold: (p: Pick<PayoutResponse, 'source' | 'id'>, share: PayoutShare = 'ALL', reason?: string) =>
    api.post<PayoutResponse>(p.source === 'MEMBERSHIP'
      ? `/api/admin/payouts/memberships/${p.id}/release-hold`
      : `/api/admin/payouts/payments/${p.id}/release-hold?share=${share}`, reason ? { reason } : {}),
  /** Up to `clientRefundable` back to the client's My Credit — the server caps
   *  it at what FitLink still holds. A reason is required. */
  sendToClient: (p: Pick<PayoutResponse, 'source' | 'id'>, amount: number, reason: string) =>
    api.post<PayoutResponse>(p.source === 'MEMBERSHIP'
      ? `/api/admin/payouts/memberships/${p.id}/send-to-client`
      : `/api/admin/payouts/payments/${p.id}/send-to-client`, { amount, reason }),
  /** Every admin payout action, newest first. */
  payoutEvents: (params: { action?: string; source?: string; override?: boolean;
                          paymentId?: number; membershipId?: number; state?: string; page?: number; size?: number } = {}) => {
    const q = new URLSearchParams()
    Object.entries(params).forEach(([k, v]) => { if (v !== undefined && v !== '') q.set(k, String(v)) })
    const qs = q.toString()
    return api.get<PayoutEventPage>(`/api/admin/payouts/events${qs ? `?${qs}` : ''}`)
  },
  /** The platform's holding account — admin's My Credit. */
  credit: () => api.get<PlatformCreditResponse>('/api/admin/credit'),
}
