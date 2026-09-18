import { api } from './client'
import type { PaymentResponse } from '../types'

export const paymentsApi = {
  getByBookingId: (bookingId: number) => api.get<PaymentResponse>(`/api/payments/booking/${bookingId}`),
}
