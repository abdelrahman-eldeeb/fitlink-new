import { api } from './client'
import type {
  AdminTokenWallet, TokenCheckout, TokenClientRow, TokenPackage, TokenPurchase, TokenQuote, TokenSettings,
  TokenStore, TokenTransaction, TokenTransactionPage, TokenWallet,
} from '../types'

/**
 * FitLink Tokens (phase_bu). Every price, Token cost and balance comes from the
 * server; nothing here sends one. A purchase names a package and the server
 * reads its Tokens and price.
 */
export const tokensApi = {
  store: () => api.get<TokenStore>('/api/tokens/store'),

  wallet: (clientProfileId: number) => api.get<TokenWallet>(`/api/clients/${clientProfileId}/tokens`),

  transactions: (clientProfileId: number, page = 0, size = 25) =>
    api.get<TokenTransactionPage>(`/api/clients/${clientProfileId}/tokens/transactions?page=${page}&size=${size}`),

  /** What an EGP price costs this client in Tokens — for the checkout to show.
   *  The purchase itself works it out again from its own price. */
  quote: (clientProfileId: number, amountEgp: number) =>
    api.get<TokenQuote>(`/api/clients/${clientProfileId}/tokens/quote?amountEgp=${encodeURIComponent(amountEgp)}`),

  /** Starts a card checkout for a Token package. Nothing is credited yet. */
  startPurchase: (clientProfileId: number, tokenPackageId: number, idempotencyKey: string) =>
    api.postIdempotent<TokenCheckout>(`/api/clients/${clientProfileId}/tokens/purchases`, idempotencyKey,
      { tokenPackageId }),

  /** Back from the card form: the server checks with the provider and credits once. */
  confirmPurchase: (clientProfileId: number, purchaseId: number) =>
    api.post<TokenPurchase>(`/api/clients/${clientProfileId}/tokens/purchases/${purchaseId}/confirm`, {}),

  purchase: (clientProfileId: number, purchaseId: number) =>
    api.get<TokenPurchase>(`/api/clients/${clientProfileId}/tokens/purchases/${purchaseId}`),
}

export const adminTokensApi = {
  settings: () => api.get<TokenSettings>('/api/admin/tokens/settings'),
  updateSettings: (tokenValueEgp: number) => api.put<TokenSettings>('/api/admin/tokens/settings', { tokenValueEgp }),

  packages: () => api.get<TokenPackage[]>('/api/admin/tokens/packages'),
  createPackage: (req: { tokens: number; priceEgp: number; active?: boolean; sortOrder?: number }) =>
    api.post<TokenPackage[]>('/api/admin/tokens/packages', req),
  updatePackage: (id: number, req: { tokens?: number; priceEgp?: number; active?: boolean; sortOrder?: number }) =>
    api.put<TokenPackage[]>(`/api/admin/tokens/packages/${id}`, req),

  clients: (q: string) => api.get<TokenClientRow[]>(`/api/admin/tokens/clients?q=${encodeURIComponent(q)}`),
  clientWallet: (clientProfileId: number, page = 0) =>
    api.get<AdminTokenWallet>(`/api/admin/tokens/clients/${clientProfileId}?page=${page}`),
  /** `amount` Tokens in (positive) or out (negative); the reason is required. */
  adjust: (clientProfileId: number, amount: number, reason: string, idempotencyKey: string) =>
    api.postIdempotent<TokenTransaction>(`/api/admin/tokens/clients/${clientProfileId}/adjustments`,
      idempotencyKey, { amount, reason }),

  ledger: (params: { clientProfileId?: number; type?: string; page?: number }) => {
    const q = new URLSearchParams()
    if (params.clientProfileId) q.set('clientProfileId', String(params.clientProfileId))
    if (params.type) q.set('type', params.type)
    q.set('page', String(params.page ?? 0))
    return api.get<TokenTransactionPage>(`/api/admin/tokens/transactions?${q}`)
  },
}
