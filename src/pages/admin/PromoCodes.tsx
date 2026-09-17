import { useEffect, useState } from 'react'
import { Tag, ChevronDown, ChevronUp } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { focusField } from '../../lib/form'
import { promoCodesApi } from '../../api/promoCodes'
import { ApiError } from '../../api/client'
import type { DiscountType, PromoScope, PromoCodeResponse, PromoUsageStatsResponse } from '../../types'

export function AdminPromoCodes() {
  const [codes, setCodes]     = useState<PromoCodeResponse[]>([])
  const { showToast } = useToast()
  const [code, setCode]       = useState('')
  const [discountType, setDiscountType] = useState<DiscountType>('PERCENTAGE')
  const [discountValue, setDiscountValue] = useState('')
  const [scope, setScope]     = useState<PromoScope>('PLATFORM')
  const [coachProfileId, setCoachProfileId] = useState('')
  const [gymId, setGymId]     = useState('')
  const [expiresAt, setExpiresAt] = useState('')
  const [error, setError]     = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId]   = useState<number | null>(null)
  const [expandedId, setExpandedId] = useState<number | null>(null)
  const [stats, setStats]     = useState<Record<number, PromoUsageStatsResponse>>({})

  function load() {
    promoCodesApi.listAll().then(setCodes).catch(() => {})
  }
  useEffect(load, [])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true); setError(null)
    try {
      await promoCodesApi.create({
        code: code.trim().toUpperCase(),
        discountType,
        discountValue: Number(discountValue),
        scope,
        coachProfileId: scope === 'COACH' ? Number(coachProfileId) : null,
        gymId: scope === 'GYM' ? Number(gymId) : null,
        // The picked date is the code's last valid day (owner decision,
        // 2026-09-14), so send the end of it, as the local date-time the
        // backend stores. toISOString() sent the start of the day, and the
        // code died a day early.
        expiresAt: expiresAt ? `${expiresAt}T23:59:59` : null,
      })
      showToast('Promo code created')
      setCode(''); setDiscountValue(''); setCoachProfileId(''); setGymId(''); setExpiresAt('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create promo code.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleToggle(id: number) {
    setBusyId(id)
    try {
      await promoCodesApi.toggleActive(id)
      showToast('Promo code updated')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update promo code.')
    } finally {
      setBusyId(null)
    }
  }

  async function toggleExpand(id: number) {
    if (expandedId === id) { setExpandedId(null); return }
    setExpandedId(id)
    if (!stats[id]) {
      const s = await promoCodesApi.getUsageStats(id).catch(() => null)
      if (s) setStats(prev => ({ ...prev, [id]: s }))
    }
  }

  return (
    <div>
      <TopHeader title="Promo Codes" subtitle="Create discount codes and track redemptions" />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">New promo code</p>
          <form onSubmit={handleCreate} className="space-y-3">
            <TextField id="promo-code" label="Code" required value={code}
              onChange={e => setCode(e.target.value.toUpperCase())} placeholder="SUMMER25" />

            <div className="flex gap-2">
              {(['PERCENTAGE', 'FIXED_AMOUNT'] as DiscountType[]).map(t => (
                <button key={t} type="button" onClick={() => setDiscountType(t)}
                  className={`flex-1 h-11 rounded-pill text-sm font-medium border ${
                    discountType === t ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'
                  }`}>
                  {t === 'PERCENTAGE' ? '% off' : 'EGP off'}
                </button>
              ))}
            </div>

            <TextField label={discountType === 'PERCENTAGE' ? 'Discount (%)' : 'Discount (EGP)'}
              type="number" min={0} max={discountType === 'PERCENTAGE' ? 100 : undefined} step="0.01" required
              value={discountValue} onChange={e => setDiscountValue(e.target.value)} />

            <SelectField label="Scope" value={scope} onChange={e => setScope(e.target.value as PromoScope)}>
              <option value="PLATFORM">Platform-wide</option>
              <option value="COACH">Specific coach</option>
              <option value="GYM">Specific gym</option>
            </SelectField>

            {scope === 'COACH' && (
              <TextField label="Coach profile ID" type="number" required
                value={coachProfileId} onChange={e => setCoachProfileId(e.target.value)} />
            )}
            {scope === 'GYM' && (
              <TextField label="Gym ID" type="number" required
                value={gymId} onChange={e => setGymId(e.target.value)} />
            )}

            <TextField label="Expires at (optional)" type="date"
              value={expiresAt} onChange={e => setExpiresAt(e.target.value)} />

            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? 'Saving…' : 'Create Promo Code'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">All promo codes</p>
          {codes.length === 0 ? (
            <EmptyState icon={<Tag className="w-6 h-6 text-brand" />} title="No promo codes yet"
              action={{ label: 'Create a promo code', onClick: () => focusField('promo-code') }} />
          ) : (
            <div className="space-y-2">
              {codes.map(c => (
                <Card key={c.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <p className="font-semibold text-ink-900">{c.code}</p>
                      <p className="text-xs text-ink-500">
                        {c.discountType === 'PERCENTAGE' ? `${c.discountValue}% off` : `EGP ${c.discountValue} off`}
                        {' · '}
                        {c.scope === 'PLATFORM' ? 'Platform-wide'
                          : c.scope === 'COACH' ? `Coach: ${c.coachName ?? c.coachProfileId}`
                          : `Gym: ${c.gymName ?? c.gymId}`}
                      </p>
                      {c.expiresAt && (
                        <p className="text-xs text-ink-400 mt-0.5">
                          Expires {new Date(c.expiresAt).toLocaleDateString()}
                        </p>
                      )}
                    </div>
                    <div className="flex flex-col items-end gap-1.5">
                      <span className={`text-xs font-semibold ${c.isActive ? 'text-brand' : 'text-ink-500'}`}>
                        {c.isActive ? 'Active' : 'Inactive'}
                      </span>
                      <button onClick={() => handleToggle(c.id)} disabled={busyId === c.id}
                        className="py-2 -my-2 text-xs text-ink-500 font-semibold underline">
                        {busyId === c.id ? 'Saving…' : c.isActive ? 'Deactivate' : 'Reactivate'}
                      </button>
                    </div>
                  </div>

                  <button onClick={() => toggleExpand(c.id)}
                    className="flex items-center gap-1 text-xs text-brand font-semibold mt-2 pt-2 border-t border-ink-100 w-full">
                    Usage stats
                    {expandedId === c.id ? <ChevronUp className="w-3.5 h-3.5" /> : <ChevronDown className="w-3.5 h-3.5" />}
                  </button>
                  {expandedId === c.id && (
                    stats[c.id] ? (
                      <div className="flex justify-between text-xs text-ink-600 mt-2">
                        <span>{stats[c.id].redemptionCount} redemptions</span>
                        <span>EGP {Number(stats[c.id].totalDiscountGiven).toFixed(2)} total discount given</span>
                      </div>
                    ) : (
                      <p className="text-xs text-ink-400 mt-2">Loading…</p>
                    )
                  )}
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
