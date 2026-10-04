import { useTranslation } from 'react-i18next'
import { Badge } from './Badge'
import type { BookingLifecycleStatus } from '../types'

const TONE: Record<BookingLifecycleStatus, 'teal' | 'success' | 'amber' | 'red' | 'gray'> = {
  UPCOMING: 'gray',
  ACTIVE: 'amber',
  ATTENDED: 'success',
  COMPLETED: 'success',
  CANCELLED: 'red',
  NO_SHOW: 'red',
}

/** A booking's lifecycle status, exactly as the server sent it. */
export function BookingStatusBadge({ status }: { status: BookingLifecycleStatus }) {
  const { t } = useTranslation()
  return <Badge tone={TONE[status] ?? 'gray'}>{t(`bookingStatus.${status}`, { defaultValue: status })}</Badge>
}
