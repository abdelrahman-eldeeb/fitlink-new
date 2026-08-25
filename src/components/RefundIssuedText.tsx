import { useTranslation } from 'react-i18next'
import { useFormat } from '../lib/format'
import type { DisputeResponse } from '../types'

/**
 * "Admin: Refund issued" — with the amount, once there is one.
 *
 * A refund used to be all-or-nothing, so the label alone said everything. Now
 * an admin can grant 40%, and a client reading a bare "refund issued" would
 * reasonably expect all their money back. The amount is the whole point of the
 * message, so it goes in the message.
 *
 * Falls back to the amountless wording for disputes resolved before partial
 * refunds existed — those carry no refundAmount and meant the whole thing, so
 * naming a figure for them would be inventing one.
 */
export function RefundIssuedText({ dispute }: { dispute: DisputeResponse }) {
  const { t } = useTranslation()
  const fmt = useFormat()

  return <>{dispute.refundAmount != null
    ? t('dispute.refundIssuedAmount', { amount: fmt.egp(dispute.refundAmount) })
    : t('dispute.refundIssued')}</>
}
