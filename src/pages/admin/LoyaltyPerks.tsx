import { useEffect, useState } from 'react'
import { Gift } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { focusField } from '../../lib/form'
import { loyaltyApi } from '../../api/loyalty'
import { ApiError } from '../../api/client'
import type { LoyaltyPerkScope, LoyaltyPerkResponse } from '../../types'

export function AdminLoyaltyPerks() {
  const [perks, setPerks] = useState<LoyaltyPerkResponse[]>([])
  const { showToast } = useToast()
  const [name, setName] = useState('')
  const [description, setDescription] = useState('')
  const [pointCost, setPointCost] = useState('')
  const [redemptionLimit, setRedemptionLimit] = useState('')
  const [scope, setScope] = useState<LoyaltyPerkScope>('PLATFORM')
  const [coachProfileId, setCoachProfileId] = useState('')
  const [gymId, setGymId] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [busyId, setBusyId] = useState<number | null>(null)

  function load() {
    loyaltyApi.listAll().then(setPerks).catch(() => {})
  }
  useEffect(load, [])

  async function handleCreate(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true); setError(null)
    try {
      await loyaltyApi.create({
        name: name.trim(),
        description: description.trim() || null,
        pointCost: Number(pointCost),
        redemptionLimit: redemptionLimit ? Number(redemptionLimit) : null,
        scope,
        coachProfileId: scope === 'COACH' ? Number(coachProfileId) : null,
        gymId: scope === 'GYM' ? Number(gymId) : null,
      })
      showToast('Perk created')
      setName(''); setDescription(''); setPointCost(''); setRedemptionLimit('')
      setCoachProfileId(''); setGymId('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create perk.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleToggle(id: number) {
    setBusyId(id)
    try {
      await loyaltyApi.toggleActive(id)
      showToast('Perk updated')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update perk.')
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      <TopHeader title="Loyalty Perks" subtitle="Configure what clients can redeem points for" />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">New perk</p>
          <form onSubmit={handleCreate} className="space-y-3">
            <TextField id="perk-name" label="Name" required value={name}
              onChange={e => setName(e.target.value)} placeholder="Free protein shake" />
            <TextField label="Description (optional)" value={description}
              onChange={e => setDescription(e.target.value)} placeholder="Redeemable at the front desk" />
            <TextField label="Point cost" type="number" min={1} required
              value={pointCost} onChange={e => setPointCost(e.target.value)} />
            <TextField label="Redemption limit (optional, total across all clients)" type="number" min={1}
              value={redemptionLimit} onChange={e => setRedemptionLimit(e.target.value)} placeholder="Unlimited" />

            <SelectField label="Scope" value={scope} onChange={e => setScope(e.target.value as LoyaltyPerkScope)}>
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

            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? 'Saving…' : 'Create Perk'}
            </Button>
          </form>
        </Card>

        <div>
          <p className="font-semibold text-ink-900 mb-2">All perks</p>
          {perks.length === 0 ? (
            <EmptyState icon={<Gift className="w-6 h-6 text-brand" />} title="No perks yet"
              action={{ label: 'Create a perk', onClick: () => focusField('perk-name') }} />
          ) : (
            <div className="space-y-2">
              {perks.map(p => (
                <Card key={p.id}>
                  <div className="flex justify-between items-start">
                    <div>
                      <p className="font-semibold text-ink-900">{p.name}</p>
                      {p.description && <p className="text-xs text-ink-500 mt-0.5">{p.description}</p>}
                      <p className="text-xs text-ink-500 mt-0.5">
                        {p.pointCost} points
                        {' · '}
                        {p.scope === 'PLATFORM' ? 'Platform-wide'
                          : p.scope === 'COACH' ? `Coach: ${p.coachName ?? p.coachProfileId}`
                          : `Gym: ${p.gymName ?? p.gymId}`}
                      </p>
                      <p className="text-xs text-ink-400 mt-0.5">
                        {p.redemptionCount}{p.redemptionLimit ? ` / ${p.redemptionLimit}` : ''} redeemed
                      </p>
                    </div>
                    <div className="flex flex-col items-end gap-1.5 flex-shrink-0">
                      <span className={`text-xs font-semibold ${p.isActive ? 'text-brand' : 'text-ink-500'}`}>
                        {p.isActive ? 'Active' : 'Inactive'}
                      </span>
                      <button onClick={() => handleToggle(p.id)} disabled={busyId === p.id}
                        className="py-2 -my-2 text-xs text-ink-500 font-semibold underline">
                        {busyId === p.id ? 'Saving…' : p.isActive ? 'Deactivate' : 'Reactivate'}
                      </button>
                    </div>
                  </div>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>
    </div>
  )
}
