import { useEffect, useRef, useState } from 'react'
import { Card } from './Card'
import { Button } from './Button'
import { TextArea } from './Fields'
import { penaltyAppealsApi } from '../api/penalty'
import { ApiError } from '../api/client'
import type { PenaltyAppealResponse, PenaltyChargeResponse } from '../types'

function formatEGP(n: number) {
  return `EGP ${n.toFixed(2)}`
}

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
  charges, userId, title = 'Penalty History', mode = 'owed',
}: {
  charges: PenaltyChargeResponse[]
  userId: number
  title?: string
  mode?: 'owed' | 'earned'
}) {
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
      setError(err instanceof ApiError ? err.message : 'Could not submit appeal.')
    } finally {
      setSubmitting(false)
    }
  }

  if (charges.length === 0) return null

  return (
    <div>
      <p className="font-semibold text-ink-900 mb-2">{title}</p>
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
                    {earned ? (c.className ? `Late cancellation: ${c.className}` : 'Client late cancellation')
                      : c.payerType === 'COACH' ? 'Session cancellation fee'
                      : c.payerType === 'GYM' ? `Deactivated: ${c.className ?? 'Class'}`
                      : c.coachName ? `Session with ${c.coachName}`
                      : c.gymName ? `Class at ${c.gymName}` : 'Cancellation penalty'}
                  </p>
                  <p className="text-xs text-ink-500">
                    {new Date(c.createdAt).toLocaleDateString(undefined, {
                      month: 'short', day: 'numeric', year: 'numeric',
                    })}
                    {earned
                      ? (owed > 0 ? ' · Compensation' : ' · Reversed on appeal')
                      : ` · ${c.paid ? 'Paid' : 'Unpaid'}`}
                  </p>
                  {appeal && (
                    <p className={`text-xs font-medium mt-1 ${STATUS_TONE[appeal.status]}`}>
                      Appeal {appeal.status.toLowerCase()}
                      {appeal.status === 'APPROVED' && appeal.reversedAmount != null
                        && ` — ${formatEGP(appeal.reversedAmount)} credited back`}
                    </p>
                  )}
                </div>
                <span className={`text-sm font-semibold whitespace-nowrap ${
                  owed <= 0 ? 'text-ink-400 line-through'
                    : earned ? 'text-brand' : 'text-red-600'
                }`}>
                  {earned ? '+' : '-'}{formatEGP(c.amount)}
                </span>
              </div>
              {canAppeal && (
                <button
                  className="text-xs font-semibold text-brand mt-2"
                  onClick={() => openAppeal(c.id)}
                >
                  Appeal this charge
                </button>
              )}
            </Card>
          )
        })}
      </div>

      {appealingId !== null && (
        <div className="fixed inset-0 bg-black/40 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-5">
            <p className="font-semibold text-ink-900 mb-3">Appeal this penalty</p>
            {error && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {error}
              </div>
            )}
            <TextArea
              label="Why should this be reviewed?"
              value={reason}
              onChange={e => setReason(e.target.value)}
              placeholder="Explain the circumstances — an admin will review your case."
            />
            <label className="block mt-3">
              <span className="text-sm font-medium text-ink-700 mb-1.5 block">
                Evidence (optional)
              </span>
              <input ref={evidenceRef} type="file" accept="image/*" className="text-sm" />
            </label>
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setAppealingId(null)}>
                Cancel
              </Button>
              <Button className="flex-1 h-11" loading={submitting} disabled={!reason.trim()} onClick={handleSubmit}>
                {submitting ? 'Submitting…' : 'Submit Appeal'}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
