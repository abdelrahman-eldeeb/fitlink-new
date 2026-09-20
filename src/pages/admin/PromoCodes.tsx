import { useEffect, useState } from 'react'
import { Tag, ChevronDown, ChevronUp, X } from 'lucide-react'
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
import type {
  DiscountType, PromoScope, PromoCodeResponse, PromoUsageStatsResponse, PromoAudienceOption,
} from '../../types'

/** Who a code is for, as the list shows it. */
function audienceLabel(c: PromoCodeResponse): string {
  switch (c.scope) {
    case 'PLATFORM':    return 'Platform-wide'
    case 'COACH':       return `Coach: ${c.coachName ?? c.coachProfileId}`
    case 'GYM':         return `Gym: ${c.gymName ?? c.gymId}`
    case 'CLIENT':      return `Referral code of ${c.ownerClientName ?? 'a client'}`
    case 'CLIENT_LIST': {
      const names = c.clientNames ?? []
      return names.length <= 3
        ? `Only: ${names.join(', ')}`
        : `Only: ${names.slice(0, 3).join(', ')} +${names.length - 3} more`
    }
  }
}

/**
 * Search clients, coaches or gyms by name or email and pick from the matches.
 * `multiple` keeps a list (clients); otherwise one pick replaces the last.
 */
function AudiencePicker({ type, label, picked, onChange, multiple }: {
  type: 'CLIENT' | 'COACH' | 'GYM'
  label: string
  picked: PromoAudienceOption[]
  onChange: (next: PromoAudienceOption[]) => void
  multiple?: boolean
}) {
  const [q, setQ] = useState('')
  const [results, setResults] = useState<PromoAudienceOption[]>([])
  const [searching, setSearching] = useState(false)

  useEffect(() => {
    const term = q.trim()
    if (term.length < 2) { setResults([]); return }
    let stale = false
    setSearching(true)
    const timer = setTimeout(() => {
      promoCodesApi.searchAudience(type, term)
        .then(r => { if (!stale) setResults(r) })
        .catch(() => { if (!stale) setResults([]) })
        .finally(() => { if (!stale) setSearching(false) })
    }, 250)
    return () => { stale = true; clearTimeout(timer) }
  }, [q, type])

  function pick(o: PromoAudienceOption) {
    onChange(multiple ? [...picked.filter(p => p.id !== o.id), o] : [o])
    setQ(''); setResults([])
  }

  const pickedIds = new Set(picked.map(p => p.id))
  return (
    <div>
      {picked.length > 0 && (
        <div className="flex flex-wrap gap-1.5 mb-2">
          {picked.map(p => (
            <span key={p.id} className="inline-flex items-center gap-1 rounded-pill bg-surface-tint-1 border border-border-brand-subtle px-2.5 py-1 text-xs text-ink-900">
              {p.name}
              <button type="button" aria-label={`Remove ${p.name}`}
                onClick={() => onChange(picked.filter(x => x.id !== p.id))}
                className="text-ink-400 hover:text-ink-600">
                <X className="w-3 h-3" />
              </button>
            </span>
          ))}
        </div>
      )}
      <TextField label={label} value={q} onChange={e => setQ(e.target.value)}
        placeholder="Search by name or email"
        hint={q.trim().length >= 2 && !searching && results.length === 0 ? 'No matches.' : undefined} />
      {results.length > 0 && (
        <ul className="mt-1 rounded-xl border border-ink-200 divide-y divide-ink-100 max-h-56 overflow-y-auto">
          {results.map(o => (
            <li key={o.id}>
              <button type="button" onClick={() => pick(o)} disabled={pickedIds.has(o.id)}
                className="w-full text-start px-3 py-2 text-sm hover:bg-surface-tint-1 disabled:opacity-50">
                <span className="text-ink-900">{o.name}</span>
                {o.detail && <span className="block text-xs text-ink-500">{o.detail}</span>}
              </button>
            </li>
          ))}
        </ul>
      )}
    </div>
  )
}

export function AdminPromoCodes() {
  const [codes, setCodes]     = useState<PromoCodeResponse[]>([])
  const { showToast } = useToast()
  const [code, setCode]       = useState('')
  const [discountType, setDiscountType] = useState<DiscountType>('PERCENTAGE')
  const [discountValue, setDiscountValue] = useState('')
  const [scope, setScope]     = useState<PromoScope>('PLATFORM')
  // Who the code is for (owner decision 2026-09-18), picked by search.
  const [coach, setCoach]     = useState<PromoAudienceOption[]>([])
  const [gym, setGym]         = useState<PromoAudienceOption[]>([])
  const [clients, setClients] = useState<PromoAudienceOption[]>([])
  const [expiresAt, setExpiresAt] = useState('')
  // How many times each client may use the code (owner decision 2026-09-18).
  const [maxPerClient, setMaxPerClient] = useState('1')
  const [unlimited, setUnlimited] = useState(false)
  const [editingLimitId, setEditingLimitId] = useState<number | null>(null)
  const [limitDraft, setLimitDraft] = useState('')
  const [limitDraftUnlimited, setLimitDraftUnlimited] = useState(false)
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
    const missing = scope === 'COACH' && coach.length === 0 ? 'Choose the coach this code is for.'
      : scope === 'GYM' && gym.length === 0 ? 'Choose the gym this code is for.'
      : scope === 'CLIENT_LIST' && clients.length === 0 ? 'Choose at least one client for this code.'
      : null
    if (missing) { setError(missing); return }
    setSubmitting(true); setError(null)
    try {
      await promoCodesApi.create({
        code: code.trim().toUpperCase(),
        discountType,
        discountValue: Number(discountValue),
        scope,
        coachProfileId: scope === 'COACH' ? coach[0].id : null,
        gymId: scope === 'GYM' ? gym[0].id : null,
        clientProfileIds: scope === 'CLIENT_LIST' ? clients.map(c => c.id) : undefined,
        // The picked date is the code's last valid day (owner decision,
        // 2026-09-14), so send the end of it, as the local date-time the
        // backend stores. toISOString() sent the start of the day, and the
        // code died a day early.
        expiresAt: expiresAt ? `${expiresAt}T23:59:59` : null,
        ...(unlimited ? { unlimitedPerClient: true } : { maxPerClient: Number(maxPerClient) }),
      })
      showToast('Promo code created')
      setCode(''); setDiscountValue(''); setCoach([]); setGym([]); setClients([]); setExpiresAt('')
      setMaxPerClient('1'); setUnlimited(false)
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

  function startEditLimit(c: PromoCodeResponse) {
    setEditingLimitId(c.id)
    setLimitDraft(String(c.maxPerClient ?? 1))
    setLimitDraftUnlimited(c.maxPerClient == null)
  }

  async function saveLimit(id: number) {
    setBusyId(id); setError(null)
    try {
      await promoCodesApi.updateMaxPerClient(id, limitDraftUnlimited
        ? { unlimitedPerClient: true }
        : { maxPerClient: Number(limitDraft) })
      showToast('Uses per client updated')
      setEditingLimitId(null)
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update uses per client.')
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

            <SelectField label="Who can use it" value={scope} onChange={e => setScope(e.target.value as PromoScope)}
              hint={scope === 'PLATFORM' ? 'Any client, on any purchase.'
                : scope === 'CLIENT_LIST' ? 'Only the clients you pick, on any purchase.'
                : scope === 'COACH' ? "Any client, paying this coach: their sessions and packages. Not classes they teach, and not memberships."
                : "Any client, paying this gym: its memberships and classes, and the sessions and packages of coaches on its books."}>
              <option value="PLATFORM">Platform-wide</option>
              <option value="CLIENT_LIST">Specific clients</option>
              <option value="COACH">A certain coach</option>
              <option value="GYM">A certain gym</option>
            </SelectField>

            {scope === 'CLIENT_LIST' && (
              <AudiencePicker type="CLIENT" label="Clients" multiple picked={clients} onChange={setClients} />
            )}
            {scope === 'COACH' && (
              <AudiencePicker type="COACH" label="Coach" picked={coach} onChange={setCoach} />
            )}
            {scope === 'GYM' && (
              <AudiencePicker type="GYM" label="Gym" picked={gym} onChange={setGym} />
            )}

            <TextField label="Expires at (optional)" type="date"
              value={expiresAt} onChange={e => setExpiresAt(e.target.value)} />

            {!unlimited && (
              <TextField label="Uses per client" type="number" min={1} step={1} required
                value={maxPerClient} onChange={e => setMaxPerClient(e.target.value)}
                hint="How many times one client may use this code. A use comes back if the client cancels more than 2 hours ahead, or if the coach or gym cancels." />
            )}
            <label className="flex items-center gap-2 text-sm text-ink-700">
              <input type="checkbox" checked={unlimited} onChange={e => setUnlimited(e.target.checked)} />
              No limit per client
            </label>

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
                        {audienceLabel(c)}
                      </p>
                      {c.expiresAt && (
                        <p className="text-xs text-ink-400 mt-0.5">
                          Expires {new Date(c.expiresAt).toLocaleDateString()}
                        </p>
                      )}
                      {editingLimitId === c.id ? (
                        <div className="flex items-center gap-2 mt-1">
                          {!limitDraftUnlimited && (
                            <input type="number" min={1} step={1} value={limitDraft}
                              aria-label={`Uses per client for ${c.code}`}
                              onChange={e => setLimitDraft(e.target.value)}
                              className="w-16 rounded-lg border border-ink-200 px-2 py-1 text-xs" />
                          )}
                          <label className="flex items-center gap-1 text-xs text-ink-700">
                            <input type="checkbox" checked={limitDraftUnlimited}
                              onChange={e => setLimitDraftUnlimited(e.target.checked)} />
                            No limit
                          </label>
                          <button onClick={() => saveLimit(c.id)}
                            disabled={busyId === c.id || (!limitDraftUnlimited
                              && !(Number(limitDraft) >= 1 && Number.isInteger(Number(limitDraft))))}
                            className="py-2 -my-2 text-xs text-brand font-semibold underline">
                            {busyId === c.id ? 'Saving…' : 'Save'}
                          </button>
                          <button onClick={() => setEditingLimitId(null)}
                            className="py-2 -my-2 text-xs text-ink-500 font-semibold underline">
                            Cancel
                          </button>
                        </div>
                      ) : (
                        <p className="text-xs text-ink-500 mt-0.5">
                          {c.maxPerClient == null ? 'Unlimited uses per client'
                            : `${c.maxPerClient} ${c.maxPerClient === 1 ? 'use' : 'uses'} per client`}
                          {' · '}
                          <button onClick={() => startEditLimit(c)}
                            className="py-2 -my-2 text-xs text-brand font-semibold underline">
                            Change
                          </button>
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
                        <span>
                          {stats[c.id].redemptionCount} redemptions
                          {stats[c.id].usesReturned > 0 && ` (+${stats[c.id].usesReturned} given back on cancellation)`}
                        </span>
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
