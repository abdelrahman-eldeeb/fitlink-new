import { useEffect, useState } from 'react'
import { Coins, Search } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useFormat } from '../../lib/format'
import { useIdempotencyKey } from '../../hooks/useIdempotencyKey'
import { adminTokensApi } from '../../api/tokens'
import { ApiError } from '../../api/client'
import type { AdminTokenWallet, TokenClientRow, TokenPackage, TokenSettings, TokenTransaction } from '../../types'

/**
 * Admin's FitLink Token controls (phase_bu). English only, like the rest of
 * admin.
 *
 * The Token value set here is what Tokens bought from now on are locked at —
 * Tokens already sold keep the value they were bought at. Packages are what the
 * client's Token store sells. An adjustment adds or removes Tokens with a
 * reason, and is a ledger row with this admin's name on it; there is no way to
 * set a balance.
 */
export function AdminTokens() {
  const fmt = useFormat()
  const { showToast } = useToast()
  const [error, setError] = useState<string | null>(null)

  const [settings, setSettings] = useState<TokenSettings | null>(null)
  const [value, setValue] = useState('')
  const [savingValue, setSavingValue] = useState(false)

  const [packages, setPackages] = useState<TokenPackage[]>([])
  const [newTokens, setNewTokens] = useState('')
  const [newPrice, setNewPrice] = useState('')
  const [busyPackage, setBusyPackage] = useState<number | 'new' | null>(null)

  function loadSettings() {
    adminTokensApi.settings().then(s => { setSettings(s); setValue(String(s.tokenValueEgp)) })
      .catch(() => setError('Could not load Token settings.'))
  }
  function loadPackages() {
    adminTokensApi.packages().then(setPackages).catch(() => setError('Could not load Token packages.'))
  }
  useEffect(() => { loadSettings(); loadPackages() }, [])

  async function saveValue(e: React.FormEvent) {
    e.preventDefault()
    const v = Number(value)
    if (!(v > 0)) { setError('Enter a Token value above 0.'); return }
    if (settings && v !== Number(settings.tokenValueEgp) && !window.confirm(
      `Tokens bought from now on will be worth ${fmt.egp(v)} each. ` +
      `The ${settings.tokensOutstanding} Tokens clients already hold keep the value they were bought at. Continue?`)) return
    setSavingValue(true); setError(null)
    try {
      const s = await adminTokensApi.updateSettings(v)
      setSettings(s); setValue(String(s.tokenValueEgp))
      showToast('Token value updated')
      loadPackages()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update the Token value.')
    } finally {
      setSavingValue(false)
    }
  }

  async function addPackage(e: React.FormEvent) {
    e.preventDefault()
    setBusyPackage('new'); setError(null)
    try {
      setPackages(await adminTokensApi.createPackage({ tokens: Number(newTokens), priceEgp: Number(newPrice) }))
      setNewTokens(''); setNewPrice('')
      showToast('Package added')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not add the package.')
    } finally {
      setBusyPackage(null)
    }
  }

  async function updatePackage(p: TokenPackage, change: { tokens?: number; priceEgp?: number; active?: boolean }) {
    setBusyPackage(p.id); setError(null)
    try {
      setPackages(await adminTokensApi.updatePackage(p.id, change))
      showToast('Package updated')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not update the package.')
    } finally {
      setBusyPackage(null)
    }
  }

  return (
    <div>
      <TopHeader title="FitLink Tokens" subtitle="Token value, the Token store, client wallets and adjustments" />
      <div className="px-5 space-y-4 pb-8">
        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-1">Token value</p>
          <p className="text-xs text-ink-500 mb-3">
            What one Token bought from now on is worth. A price is converted at the value its Tokens were bought
            at and rounded up to whole Tokens.
          </p>
          <form onSubmit={saveValue} className="flex items-end gap-2">
            <div className="flex-1">
              <TextField id="token-value" label="EGP per Token" type="number" min="0.01" step="0.01" required
                value={value} onChange={e => setValue(e.target.value)} />
            </div>
            <Button type="submit" loading={savingValue} className="h-11 px-4">Save</Button>
          </form>
          {settings && (
            <p className="text-xs text-ink-500 mt-3">
              Clients hold {settings.tokensOutstanding} Tokens, worth {fmt.egp(settings.valueOutstandingEgp)} at the
              values they were bought at.
            </p>
          )}
        </Card>

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Token store packages</p>
          {packages.length === 0 ? (
            <p className="text-sm text-ink-500">No packages yet — clients cannot buy Tokens until one is added.</p>
          ) : (
            <ul className="divide-y divide-ink-100">
              {packages.map(p => (
                <PackageRow key={p.id} pkg={p} busy={busyPackage === p.id} onSave={change => updatePackage(p, change)} />
              ))}
            </ul>
          )}
          <form onSubmit={addPackage} className="flex items-end gap-2 mt-4 pt-4 border-t border-ink-100">
            <div className="flex-1">
              <TextField id="new-tokens" label="Tokens" type="number" min="1" step="1" required
                value={newTokens} onChange={e => setNewTokens(e.target.value)} />
            </div>
            <div className="flex-1">
              <TextField id="new-price" label="Price (EGP)" type="number" min="0.01" step="0.01" required
                value={newPrice} onChange={e => setNewPrice(e.target.value)} />
            </div>
            <Button type="submit" loading={busyPackage === 'new'} className="h-11 px-4">Add</Button>
          </form>
        </Card>

        <ClientWallets onError={setError} />
      </div>
    </div>
  )
}

function PackageRow({ pkg, busy, onSave }: {
  pkg: TokenPackage
  busy: boolean
  onSave: (change: { tokens?: number; priceEgp?: number; active?: boolean }) => void
}) {
  const fmt = useFormat()
  const [tokens, setTokens] = useState(String(pkg.tokens))
  const [price, setPrice] = useState(String(pkg.priceEgp))
  useEffect(() => { setTokens(String(pkg.tokens)); setPrice(String(pkg.priceEgp)) }, [pkg.tokens, pkg.priceEgp])
  const dirty = Number(tokens) !== pkg.tokens || Number(price) !== Number(pkg.priceEgp)
  return (
    <li className="py-3 flex flex-wrap items-end gap-2">
      <div className="w-24">
        <TextField id={`pkg-${pkg.id}-tokens`} label="Tokens" type="number" min="1" step="1"
          value={tokens} onChange={e => setTokens(e.target.value)} />
      </div>
      <div className="w-32">
        <TextField id={`pkg-${pkg.id}-price`} label="Price (EGP)" type="number" min="0.01" step="0.01"
          value={price} onChange={e => setPrice(e.target.value)} />
      </div>
      <div className="flex-1 min-w-[8rem] text-xs text-ink-500 pb-3">
        Worth {fmt.egp(pkg.valueEgp)} today · {pkg.active ? 'on sale' : 'hidden'}
      </div>
      {dirty && (
        <Button className="h-11 px-3 text-sm" loading={busy}
          onClick={() => onSave({ tokens: Number(tokens), priceEgp: Number(price) })}>Save</Button>
      )}
      <Button variant="outline" className="h-11 px-3 text-sm" loading={busy && !dirty}
        onClick={() => onSave({ active: !pkg.active })}>
        {pkg.active ? 'Hide' : 'Put on sale'}
      </Button>
    </li>
  )
}

/** Find a client, see their wallet and ledger, and adjust it with a reason. */
function ClientWallets({ onError }: { onError: (message: string | null) => void }) {
  const fmt = useFormat()
  const { showToast } = useToast()
  const idempotency = useIdempotencyKey()
  const [q, setQ] = useState('')
  const [rows, setRows] = useState<TokenClientRow[]>([])
  const [searching, setSearching] = useState(false)
  const [selected, setSelected] = useState<AdminTokenWallet | null>(null)
  const [amount, setAmount] = useState('')
  const [direction, setDirection] = useState<'ADD' | 'REMOVE'>('ADD')
  const [reason, setReason] = useState('')
  const [adjusting, setAdjusting] = useState(false)
  // Shown at the form itself: the page banner sits far above, out of sight.
  const [adjustError, setAdjustError] = useState<string | null>(null)

  async function search(e?: React.FormEvent) {
    e?.preventDefault()
    setSearching(true)
    try { setRows(await adminTokensApi.clients(q)) }
    catch { onError('Could not search clients.') }
    finally { setSearching(false) }
  }
  useEffect(() => { search() }, [])

  async function open(clientProfileId: number) {
    setAdjustError(null)
    try { setSelected(await adminTokensApi.clientWallet(clientProfileId)) }
    catch { onError('Could not load that wallet.') }
  }

  async function adjust(e: React.FormEvent) {
    e.preventDefault()
    if (!selected) return
    const n = Math.trunc(Number(amount))
    if (!(n > 0)) { setAdjustError('Enter a whole number of Tokens above 0.'); return }
    if (!reason.trim()) { setAdjustError('A reason is required.'); return }
    if (direction === 'REMOVE' && n > selected.client.balance) {
      setAdjustError(`This client has only ${selected.client.balance} Tokens; ${n} cannot be removed.`); return
    }
    const signed = direction === 'ADD' ? n : -n
    if (!window.confirm(`${direction === 'ADD' ? 'Add' : 'Remove'} ${n} Tokens ${direction === 'ADD' ? 'to' : 'from'} `
      + `${selected.client.name}? Balance ${selected.client.balance} → ${selected.client.balance + signed}.`)) return
    setAdjusting(true); setAdjustError(null)
    try {
      await adminTokensApi.adjust(selected.client.clientProfileId, signed, reason.trim(), idempotency.next())
      idempotency.reset()
      showToast('Adjustment recorded')
      setAmount(''); setReason('')
      await open(selected.client.clientProfileId)
      search()
    } catch (err) {
      idempotency.reset()
      setAdjustError(err instanceof ApiError ? err.message : 'Could not record the adjustment.')
    } finally {
      setAdjusting(false)
    }
  }

  return (
    <Card>
      <p className="font-semibold text-ink-900 mb-3">Client wallets</p>
      <form onSubmit={search} className="flex items-end gap-2">
        <div className="flex-1">
          <TextField id="token-client-search" label="Name or email" value={q} onChange={e => setQ(e.target.value)} />
        </div>
        <Button type="submit" variant="outline" loading={searching} className="h-11 px-3" aria-label="Search">
          <Search className="w-4 h-4" />
        </Button>
      </form>
      {rows.length === 0 ? (
        <p className="text-sm text-ink-500 mt-3">No clients found.</p>
      ) : (
        <ul className="divide-y divide-ink-100 mt-3">
          {rows.map(r => (
            <li key={r.clientProfileId}>
              <button type="button" onClick={() => open(r.clientProfileId)}
                className={`w-full flex justify-between items-center py-2.5 text-start ${
                  selected?.client.clientProfileId === r.clientProfileId ? 'text-brand' : 'text-ink-900'}`}>
                <span className="min-w-0">
                  <span className="block text-sm font-medium truncate">{r.name}</span>
                  <span className="block text-xs text-ink-500 truncate">{r.email}</span>
                </span>
                <span className="text-sm font-semibold flex-shrink-0">{r.balance} Tokens</span>
              </button>
            </li>
          ))}
        </ul>
      )}

      {selected && (
        <div className="mt-4 pt-4 border-t border-ink-100 space-y-3">
          <div>
            <p className="font-semibold text-ink-900">{selected.client.name}</p>
            <p className="text-sm text-ink-700">
              {selected.client.balance} Tokens · worth {fmt.egp(selected.valueHeldEgp)} at purchase value
            </p>
          </div>
          <form onSubmit={adjust} className="space-y-2">
            <div className="flex gap-2">
              {(['ADD', 'REMOVE'] as const).map(d => (
                <button key={d} type="button" onClick={() => setDirection(d)} aria-pressed={direction === d}
                  className={`flex-1 h-10 rounded-pill text-sm font-medium border ${
                    direction === d ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-700'}`}>
                  {d === 'ADD' ? 'Add Tokens' : 'Remove Tokens'}
                </button>
              ))}
            </div>
            <TextField id="adjust-amount" label="Tokens" type="number" min="1" step="1" required
              value={amount} onChange={e => setAmount(e.target.value)} />
            <TextField id="adjust-reason" label="Reason" required maxLength={500}
              hint="Recorded in the ledger with your name, and shown to the client."
              value={reason} onChange={e => setReason(e.target.value)} />
            {adjustError && <ErrorBanner message={adjustError} />}
            <Button type="submit" loading={adjusting} fullWidth>Record adjustment</Button>
          </form>
          <Ledger items={selected.transactions.items} />
        </div>
      )}
    </Card>
  )
}

function Ledger({ items }: { items: TokenTransaction[] }) {
  const fmt = useFormat()
  if (items.length === 0) {
    return <EmptyState icon={<Coins className="w-6 h-6 text-brand" />} title="No Token movements yet" />
  }
  return (
    <div className="overflow-x-auto">
      <table className="w-full text-xs">
        <thead>
          <tr className="text-ink-500 text-start">
            <th className="text-start font-medium py-1.5 pe-2">When</th>
            <th className="text-start font-medium py-1.5 pe-2">Type</th>
            <th className="text-end font-medium py-1.5 pe-2">Tokens</th>
            <th className="text-end font-medium py-1.5 pe-2">Balance</th>
            <th className="text-start font-medium py-1.5">Details</th>
          </tr>
        </thead>
        <tbody className="divide-y divide-ink-100">
          {items.map(tx => (
            <tr key={tx.id}>
              <td className="py-1.5 pe-2 whitespace-nowrap">{fmt.date(tx.createdAt, {
                day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</td>
              <td className="py-1.5 pe-2">{tx.type}</td>
              <td className={`py-1.5 pe-2 text-end font-semibold ${tx.amount > 0 ? 'text-emerald-700' : 'text-ink-900'}`}>
                {tx.amount > 0 ? '+' : ''}{tx.amount}
              </td>
              <td className="py-1.5 pe-2 text-end">{tx.balanceBefore} → {tx.balanceAfter}</td>
              <td className="py-1.5">
                {tx.description}
                {tx.referenceType && <span className="text-ink-500"> · {tx.referenceType} #{tx.referenceId}</span>}
                {tx.createdByName && <span className="text-ink-500"> · by {tx.createdByName}</span>}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}
