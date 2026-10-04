import { useTranslation } from 'react-i18next'

type Tone = 'teal' | 'success' | 'amber' | 'red' | 'gray'

const TONES: Record<Tone, string> = {
  teal: 'bg-surface-tint-2 text-brand',
  // Confirmed / completed / approved: green, always a worded label.
  success: 'bg-success-tint text-success',
  amber: 'bg-amber-100 text-amber-700',
  red: 'bg-red-100 text-red-700',
  // ink-700, not ink-500: #64748B on the #F1F5F9 wash was 4.34:1, short of AA.
  gray: 'bg-ink-100 text-ink-700',
}

// Maps backend status strings to a visual tone so callers don't repeat
// this switch everywhere a status gets rendered.
export function statusTone(status: string): Tone {
  if (['APPROVED', 'ACCEPTED', 'COMPLETED', 'CONFIRMED', 'PAID'].includes(status)) return 'success'
  if (['ACTIVE', 'OPEN', 'REGISTERED'].includes(status)) return 'teal'
  if (['PENDING'].includes(status)) return 'amber'
  if (['REJECTED', 'CANCELLED', 'FAILED', 'CLOSED', 'FULL', 'SUSPENDED'].includes(status)) return 'red'
  return 'gray'
}

export function Badge({ tone = 'gray', children }: { tone?: Tone; children: React.ReactNode }) {
  return (
    <span className={`inline-flex items-center px-2.5 py-1 rounded-pill text-xs font-semibold ${TONES[tone]}`}>
      {children}
    </span>
  )
}

/**
 * A backend status rendered for a human: the right tone, and the label looked
 * up in `status.*`.
 *
 * The status string itself stays exactly as the API sends it — it is only ever
 * a lookup key, never translated in place — so nothing that compares statuses
 * in code is affected. A status with no entry in the translation file falls
 * back to the raw value, which is what every one of these sites showed before.
 */
export function StatusBadge({ status }: { status: string }) {
  const { t } = useTranslation()
  return <Badge tone={statusTone(status)}>{t(`status.${status}`, { defaultValue: status })}</Badge>
}
