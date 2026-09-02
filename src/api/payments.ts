import { api } from './client'
import type { InitiatePaymentRequest, PaymentResponse } from '../types'

export const paymentsApi = {
  pay: (req: InitiatePaymentRequest, idempotencyKey: string) =>
    api.postIdempotent<PaymentResponse>('/api/payments', idempotencyKey, req),

  getByBookingId: (bookingId: number) => api.get<PaymentResponse>(`/api/payments/booking/${bookingId}`),
}
