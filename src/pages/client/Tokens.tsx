import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { Coins, ArrowDownLeft, ArrowUpRight } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { SectionBody } from '../../components/SectionBody'
import { Skeleton, SkeletonRows } from '../../components/Skeleton'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useSection } from '../../lib/useSection'
import { useFormat } from '../../lib/format'
import { useAuth } from '../../context/AuthContext'
import { useIdempotencyKey } from '../../hooks/useIdempotencyKey'
import { tokensApi } from '../../api/tokens'
import { ApiError } from '../../api/client'
import type { TokenPackage, TokenPurchase, TokenStore, TokenTransaction, TokenWallet } from '../../types'

/**
 * The client's FitLink Tokens: the balance, the Token store, and every
 * movement in and out (phase_bu).
 *
 * Buying is gateway-first. Pressing a package starts a card checkout on the
 * server and sends the client to the card form; the card form sends them back
 * here with `?purchase=<id>`, and only then does the server — asking the
 * provider itself — credit the Tokens. Nothing the browser says counts, so a
 * return that arrives before the charge settles shows as pending, not as paid.
 */
export function ClientTokens() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const navigate = useNavigate()
  const { showToast } = useToast()
  const idempotency = useIdempotencyKey()
  const [params, setParams] = useSearchParams()

  const wallet = useSection<TokenWallet | null>(
    () => (profileId ? tokensApi.wallet(profileId) : null), [profileId], null, t('tokens.wallet.loadFailed'))
  const store = useSection<TokenStore | null>(
    () => tokensApi.store(), [], null, t('tokens.store.loadFailed'))

  const [history, setHistory] = useState<TokenTransaction[]>([])
  const [historyPage, setHistoryPage] = useState(0)
  const [historyMore, setHistoryMore] = useState(false)
  const [historyLoading, setHistoryLoading] = useState(true)
  const [historyError, setHistoryError] = useState<string | null>(null)

  const [buyingId, setBuyingId] = useState<number | null>(null)
  const [buyError, setBuyError] = useState<string | null>(null)
  const [returned, setReturned] = useState<TokenPurchase | null>(null)
  const [confirming, setConfirming] = useState(false)

  function loadHistory(page: number) {
    if (!profileId) return
    setHistoryLoading(true); setHistoryError(null)
    tokensApi.transactions(profileId, page)
      .then(p => {
        setHistory(prev => page === 0 ? p.items : [...prev, ...p.items])
        setHistoryPage(p.page)
        setHistoryMore(p.hasNext)
      })
      .catch(() => setHistoryError(t('tokens.history.loadFailed')))
      .finally(() => setHistoryLoading(false))
  }

  useEffect(() => { loadHistory(0) }, [profileId])

  function refresh() {
    wallet.reload()
    loadHistory(0)
  }

  /* Back from the card form. Confirmed once per return: the server credits a
     purchase once however often it is asked, but there is no reason to ask twice. */
  const purchaseParam = params.get('purchase')
  const confirmedFor = useRef<string | null>(null)
  useEffect(() => {
    if (!profileId || !purchaseParam || confirmedFor.current === purchaseParam) return
    confirmedFor.current = purchaseParam
    confirm(Number(purchaseParam))
  }, [profileId, purchaseParam])

  async function confirm(purchaseId: number) {
    if (!profileId || !Number.isFinite(purchaseId)) return
    setConfirming(true); setBuyError(null)
    try {
      const purchase = await tokensApi.confirmPurchase(profileId, purchaseId)
      setReturned(purchase)
      if (purchase.status === 'PAID') {
        showToast(t('tokens.purchase.added', { count: purchase.tokens }))
        refresh()
      }
    } catch (err) {
      setBuyError(err instanceof ApiError ? err.message : t('tokens.purchase.confirmFailed'))
    } finally {
      setConfirming(false)
      // The query string has done its job; a reload should not re-announce it.
      params.delete('purchase'); params.delete('mockReference')
      setParams(params, { replace: true })
    }
  }

  async function buy(pkg: TokenPackage) {
    if (!profileId) return
    setBuyingId(pkg.id); setBuyError(null); setReturned(null)
    try {
      const checkout = await tokensApi.startPurchase(profileId, pkg.id, idempotency.next())
      idempotency.reset()
      // The gateway's page — or, with no gateway connected, straight back here.
      if (checkout.redirectUrl.startsWith('/')) navigate(checkout.redirectUrl)
      else window.location.assign(checkout.redirectUrl)
    } catch (err) {
      idempotency.reset()
      setBuyError(err instanceof ApiError ? err.message : t('tokens.purchase.startFailed'))
    } finally {
      setBuyingId(null)
    }
  }

  const w = wallet.data

  return (
    <div>
      <TopHeader title={t('tokens.title')} />
      <div className="px-5 pb-8 space-y-4">
        {buyError && <ErrorBanner message={buyError} />}

        {confirming && (
          <Card><p className="text-sm text-ink-600">{t('tokens.purchase.checking')}</p></Card>
        )}
        {returned && returned.status === 'PENDING' && (
          <Card className="border border-amber-200 bg-amber-50">
            <p className="text-sm text-amber-800">{t('tokens.purchase.pending')}</p>
            <Button variant="outline" className="mt-2 px-3 py-2 text-sm" onClick={() => confirm(returned.id)}>
              {t('tokens.purchase.checkAgain')}
            </Button>
          </Card>
        )}
        {returned && returned.status === 'FAILED' && (
          <ErrorBanner message={t('tokens.purchase.failed')} />
        )}

        <SectionBody section={wallet} skeleton={
          <Card className="flex flex-col items-center gap-3 py-8">
            <Skeleton className="w-14 h-14 rounded-full" />
            <Skeleton className="h-3 w-24 rounded-full" />
            <Skeleton className="h-7 w-32 rounded-lg" />
          </Card>
        }>
          <Card className="flex flex-col items-center text-center py-8">
            <div className="w-14 h-14 rounded-full bg-surface-tint-1 flex items-center justify-center mb-3">
              <Coins className="w-7 h-7 text-brand" />
            </div>
            <p className="text-sm text-ink-500">{t('tokens.wallet.available')}</p>
            <p className="text-3xl font-bold text-brand mt-1">{t('tokens.count', { count: w?.balance ?? 0 })}</p>
            {w && w.balance > 0 && (
              <p className="text-xs text-ink-500 mt-1">
                {t('tokens.wallet.worth', { amount: fmt.egp(w.valueHeldEgp) })}
              </p>
            )}
            {w && (
              <p className="text-xs text-ink-500 mt-3">
                {t('tokens.wallet.rate', { amount: fmt.egp(w.tokenValueEgp) })}
              </p>
            )}
          </Card>
        </SectionBody>

        <section aria-labelledby="token-store">
          <h2 id="token-store" className="text-sm font-semibold text-ink-900 mb-2">{t('tokens.store.title')}</h2>
          <SectionBody section={store} skeleton={<SkeletonRows rows={2} />}>
            {store.data && store.data.packages.length === 0 ? (
              <EmptyState icon={<Coins className="w-6 h-6 text-brand" />} title={t('tokens.store.empty')} />
            ) : (
              <div className="grid grid-cols-2 gap-3">
                {store.data?.packages.map(p => (
                  <Card key={p.id} className="flex flex-col items-center text-center gap-1">
                    <p className="text-xl font-bold text-ink-900">{t('tokens.count', { count: p.tokens })}</p>
                    <p className="text-sm text-ink-600">{fmt.egp(p.priceEgp)}</p>
                    {p.valueEgp > p.priceEgp && (
                      <p className="text-xs font-semibold text-emerald-700">
                        {t('tokens.store.save', { amount: fmt.egp(p.valueEgp - p.priceEgp) })}
                      </p>
                    )}
                    <Button className="mt-2 w-full py-2 text-sm" loading={buyingId === p.id}
                      disabled={buyingId != null} onClick={() => buy(p)}>
                      {t('tokens.store.buy')}
                    </Button>
                  </Card>
                ))}
              </div>
            )}
            <p className="text-xs text-ink-500 mt-2">{t('tokens.store.note')}</p>
          </SectionBody>
        </section>

        <section aria-labelledby="token-history">
          <h2 id="token-history" className="text-sm font-semibold text-ink-900 mb-2">{t('tokens.history.title')}</h2>
          {historyError && <ErrorBanner message={historyError} />}
          {historyLoading && history.length === 0 ? <SkeletonRows rows={3} /> : history.length === 0 ? (
            <EmptyState icon={<Coins className="w-6 h-6 text-brand" />} title={t('tokens.history.empty')} />
          ) : (
            <Card padded={false}>
              <ul className="divide-y divide-ink-100">
                {history.map(tx => <HistoryRow key={tx.id} tx={tx} />)}
              </ul>
            </Card>
          )}
          {historyMore && (
            <Button variant="ghost" fullWidth className="mt-2" loading={historyLoading}
              onClick={() => loadHistory(historyPage + 1)}>
              {t('tokens.history.more')}
            </Button>
          )}
        </section>
      </div>
    </div>
  )
}

function HistoryRow({ tx }: { tx: TokenTransaction }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const incoming = tx.amount > 0
  return (
    <li className="flex items-start gap-3 px-4 py-3">
      <div className={`w-8 h-8 rounded-full flex items-center justify-center flex-shrink-0 ${
        incoming ? 'bg-emerald-50' : 'bg-surface-tint-1'}`}>
        {incoming
          ? <ArrowDownLeft className="w-4 h-4 text-emerald-700" />
          : <ArrowUpRight className="w-4 h-4 text-brand" />}
      </div>
      <div className="flex-1 min-w-0">
        <p className="text-sm font-medium text-ink-900">{t(`tokens.type.${tx.type}`)}</p>
        {tx.description && <p className="text-xs text-ink-500 truncate">{tx.description}</p>}
        <p className="text-xs text-ink-400">{fmt.date(tx.createdAt, {
          day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</p>
      </div>
      <div className="text-end flex-shrink-0">
        <p className={`text-sm font-semibold ${incoming ? 'text-emerald-700' : 'text-ink-900'}`}>
          <bdi>{tx.amount > 0 ? '+' : ''}{tx.amount}</bdi>
        </p>
        <p className="text-xs text-ink-500">{t('tokens.history.balance', { count: tx.balanceAfter })}</p>
      </div>
    </li>
  )
}
