import { useEffect, useRef, useState } from 'react'
import { useFormat } from '../lib/format'
import { useTranslation } from 'react-i18next'
import { Card } from './Card'
import { Dialog } from './Dialog'
import { Button } from './Button'
import { TextArea } from './Fields'
import { penaltyAppealsApi } from '../api/penalty'
import { ApiError } from '../api/client'
import type { PenaltyAppealResponse, PenaltyChargeResponse } from '../types'

const STATUS_TONE: Record<string, string> = {
  PENDING: 'text-amber-600',
  APPROVED: 'text-brand',
  REJECTED: 'text-red-600',
}

/** US-65 — itemized penalty charges with a per-charge "Appeal" action.
 *  Shared across the client Credit page, coach Profile, and gym Revenue
 *  page, since all three surface the same charge/appeal shape.
 *
 *  `mode` flips whose side of the fee is being shown: 'owed' is the payer's
 *  view (money out, appealable), 'earned' is the compensated counterparty's
 *  view (money in, nothing to appeal). */
export function PenaltyChargesList({
  charges, userId, title, mode = 'owed',
}: {
  charges: PenaltyChargeResponse[]
  userId: number
  title?: string
  mode?: 'owed' | 'earned'
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [appeals, setAppeals] = useState<Record<number, PenaltyAppealResponse | null>>({})
  const [appealingId, setAppealingId] = useState<number | null>(null)
  const [reason, setReason] = useState('')
  const evidenceRef = useRef<HTMLInputElement>(null)
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  useEffect(() => {
    // Appeals belong to the payer — in 'earned' mode there is nothing to appeal,
    // so skip the per-charge fetch entirely.
    if (charges.length === 0 || mode === 'earned') return
    Promise.all(charges.map(c => penaltyAppealsApi.listForCharge(c.id).catch(() => [])))
      .then(results => {
        const map: Record<number, PenaltyAppealResponse | null> = {}
        results.forEach((list, i) => { map[charges[i].id] = list[0] ?? null })
        setAppeals(map)
      })
  }, [charges, mode])

  function netOwed(c: PenaltyChargeResponse) {
    return Math.max(0, c.amount - (c.reversedAmount ?? 0))
  }

  function openAppeal(chargeId: number) {
    setAppealingId(chargeId)
    setReason('')
    setError(null)
    if (evidenceRef.current) evidenceRef.current.value = ''
  }

  async function handleSubmit() {
    if (appealingId === null || !reason.trim()) return
    setSubmitting(true)
    setError(null)
    try {
      let evidence: string | null = null
      const file = evidenceRef.current?.files?.[0]
      if (file) {
        evidence = await new Promise<string>((res, rej) => {
          const r = new FileReader()
          r.onload = () => res(r.result as string)
          r.onerror = rej
          r.readAsDataURL(file)
        })
      }
      const appeal = await penaltyAppealsApi.submit(appealingId, { userId, reason: reason.trim(), evidence })
      setAppeals(prev => ({ ...prev, [appealingId]: appeal }))
      setAppealingId(null)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('penalty.appealFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  if (charges.length === 0) return null

  return (
    <div>
      <p className="font-semibold text-ink-900 mb-2">{title ?? t('penalty.historyTitle')}</p>
      <div className="space-y-2">
        {charges.map(c => {
          const appeal = appeals[c.id]
          const owed = netOwed(c)
          const earned = mode === 'earned'
          /* Paying settles the charge — there is nothing left to contest, and
             an appeal approved afterwards would be reversing money already
             handed over. Disputes about a paid fee go through support. */
          const canAppeal = !earned && owed > 0 && !c.paid && appeal?.status !== 'PENDING'
          return (
            <Card key={c.id}>
              <div className="flex justify-between items-start gap-3">
                <div>
                  <p className="text-sm font-medium text-ink-900">
                    {earned ? (c.className ? t('penalty.lateCancellationOf', { name: c.className }) : t('penalty.clientLateCancellation'))
                      : c.payerType === 'COACH' ? t('penalty.sessionCancellationFee')
                      : c.payerType === 'GYM' ? t('penalty.deactivated', { name: c.className ?? t('penalty.classFallback') })
                      : c.coachName ? t('penalty.sessionWith', { name: c.coachName })
                      : c.gymName ? t('penalty.classAt', { name: c.gymName }) : t('penalty.cancellationPenalty')}
                  </p>
                  <p className="text-xs text-ink-500">
                    {fmt.date(c.createdAt, { month: 'short', day: 'numeric', year: 'numeric' })}
                    {' · '}
                    {earned
                      ? (owed > 0 ? t('penalty.compensation') : t('penalty.reversedOnAppeal'))
                      : t(c.paid ? 'penalty.paid' : 'penalty.unpaid')}
                  </p>
                  {appeal && (
                    <p className={`text-xs font-medium mt-1 ${STATUS_TONE[appeal.status]}`}>
                      {t(`penalty.appealStatus.${appeal.status}`, { defaultValue: appeal.status })}
                      {appeal.status === 'APPROVED' && appeal.reversedAmount != null
                        && t('penalty.creditedBack', { amount: fmt.egp(appeal.reversedAmount) })}
                    </p>
                  )}
                </div>
                <span className={`text-sm font-semibold whitespace-nowrap ${
                  owed <= 0 ? 'text-ink-400 line-through'
                    : earned ? 'text-brand' : 'text-red-600'
                }`}>
                  {earned ? '+' : '−'}{fmt.egp(c.amount)}
                </span>
              </div>
              {canAppeal && (
                <button
                  className="text-xs font-semibold text-brand mt-2"
                  onClick={() => openAppeal(c.id)}
                >
                  {t('penalty.appealCharge')}
                </button>
              )}
            </Card>
          )
        })}
      </div>

      {appealingId !== null && (
        <Dialog label={t('penalty.appealTitle')} onClose={() => setAppealingId(null)}
          className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5">
            <p className="font-semibold text-ink-900 mb-3">{t('penalty.appealTitle')}</p>
            {error && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {error}
              </div>
            )}
            <TextArea
              label={t('penalty.appealLabel')}
              value={reason}
              onChange={e => setReason(e.target.value)}
              placeholder={t('penalty.appealPlaceholder')}
            />
            <label className="block mt-3">
              <span className="text-sm font-medium text-ink-700 mb-1.5 block">
                {t('penalty.evidenceOptional')}
              </span>
              <input ref={evidenceRef} type="file" accept="image/*" className="text-sm" />
            </label>
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setAppealingId(null)}>
                {t('common.cancel')}
              </Button>
              <Button className="flex-1 h-11" loading={submitting} disabled={!reason.trim()} onClick={handleSubmit}>
                {submitting ? t('common.submitting') : t('penalty.submitAppeal')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}
