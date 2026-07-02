import { api } from './client'
import type { InitiatePaymentRequest, PaymentResponse } from '../types'

export const paymentsApi = {
  pay: (req: InitiatePaymentRequest) => api.post<PaymentResponse>('/api/payments', req),

  getByBookingId: (bookingId: number) => api.get<PaymentResponse>(`/api/payments/booking/${bookingId}`),
}
