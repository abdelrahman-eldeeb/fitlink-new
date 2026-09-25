import { api } from './client'
import type {
  FinanceTransactionPage, FinanceTransaction, FinanceSummary, AdminPackagePurchase, AdminMembershipPurchase,
} from '../types'

export interface FinanceFilter {
  type?: string
  source?: string
  status?: string
  from?: string
  to?: string
  q?: string
  page?: number
  size?: number
}

function query(params: Record<string, string | number | undefined>) {
  const q = new URLSearchParams()
  for (const [k, v] of Object.entries(params)) {
    if (v !== undefined && v !== '' && v !== 'ALL') q.set(k, String(v))
  }
  const s = q.toString()
  return s ? `?${s}` : ''
}

/** Admin → Finance: the ledger of every movement of money (read only). */
export const financeApi = {
  transactions: (f: FinanceFilter = {}) =>
    api.get<FinanceTransactionPage>(`/api/admin/finance/transactions${query({ ...f })}`),
  forSource: (source: string, sourceId: number) =>
    api.get<FinanceTransaction[]>(`/api/admin/finance/sources/${source}/${sourceId}`),
  summary: (from?: string, to?: string) =>
    api.get<FinanceSummary>(`/api/admin/finance/summary${query({ from, to })}`),
  packages: (q?: string, page = 0) =>
    api.get<AdminPackagePurchase[]>(`/api/admin/finance/packages${query({ q, page, size: 50 })}`),
  memberships: (q?: string, page = 0) =>
    api.get<AdminMembershipPurchase[]>(`/api/admin/finance/memberships${query({ q, page, size: 50 })}`),
}
