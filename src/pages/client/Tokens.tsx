import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useLocation, useNavigate, useSearchParams } from 'react-router-dom'
import { Coins, ArrowDownLeft, ArrowUpRight } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { CardPaymentScreen } from '../../components/CardPaymentScreen'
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
 * Buying is gateway-first. Pressing Buy opens the same Visa checkout screen
 * sessions and classes use (a history entry, so Back returns to the store);
 * Pay there starts a card checkout on the server and sends the client to the
 * card form; the card form sends them back
 * here with `?purchase=<id>`, and only then does the server — asking the
 * provider itself — credit the Tokens. Nothing the browser says counts, so a
 * return that arrives before the charge settles shows as pending, not as paid.
 */
export function ClientTokens() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const navigate = useNavigate()
  const location = useLocation()
  /** The package on the Visa checkout, while that step is open. */
  const payFor = (location.state as { payFor?: TokenPackage } | null)?.payFor ?? null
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

  function buy(pkg: TokenPackage) {
    setBuyError(null); setReturned(null)
    navigate(location.pathname, { state: { payFor: pkg } })
  }

  /* Pay on the Visa step. Errors go back to CardPaymentScreen, which shows
     them; the key is reset either way so a retry is a fresh attempt. */
  async function pay(pkg: TokenPackage) {
    if (!profileId) return
    let checkout
    try {
      checkout = await tokensApi.startPurchase(profileId, pkg.id, idempotency.next())
    } finally {
      idempotency.reset()
    }
    // The gateway's page — or, with no gateway connected, straight back to the
    // store with ?purchase=<id>. Replace: Back from the store should not
    // reopen the Visa step for a purchase already started.
    if (checkout.redirectUrl.startsWith('/')) navigate(checkout.redirectUrl, { replace: true })
    else window.location.assign(checkout.redirectUrl)
  }

  if (payFor) return (
    <CardPaymentScreen
      title={t('client.pay.title')}
      description={t('tokens.purchase.buying')}
      label={t('tokens.count', { count: payFor.tokens })}
      amount={Number(payFor.priceEgp)}
      onPay={() => pay(payFor)}
    />
  )

  const w = wallet.data

  return (
    <div>
      <TopHeader title={t('tokens.title')} />
      <div className="px-5 pb-8 space-y-6">
        {buyError && <ErrorBanner message={buyError} />}

        {confirming && (
          <Card><p className="text-sm text-ink-700">{t('tokens.purchase.checking')}</p></Card>
        )}
        {returned && returned.status === 'PENDING' && (
          <Card className=" bg-amber-50">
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
          {/* Icon-led on purpose (owner, 2026-10-02): no photography here. */}
          <div className="flex flex-col items-center text-center pt-4 pb-2 fl-fade-in">
            <span className="w-20 h-20 rounded-full bg-surface-tint-1 flex items-center justify-center" aria-hidden>
              <Coins className="w-9 h-9 text-brand" />
            </span>
            <p className="text-caption text-ink-500 mt-4">{t('tokens.wallet.available')}</p>
            <p className="mt-1 flex items-baseline justify-center gap-2">
              <span className="text-num-xl !text-[56px] text-ink-900 tabular-nums"><bdi>{w?.balance ?? 0}</bdi></span>
              <span className="text-h3 font-medium text-ink-500">{t('tokens.unit')}</span>
            </p>
            {w && w.balance > 0 && (
              <p className="text-sm text-ink-700 mt-2">
                {t('tokens.wallet.worth', { amount: fmt.egp(w.valueHeldEgp) })}
              </p>
            )}
            {w && (
              <p className="inline-flex items-center h-8 px-3.5 rounded-full bg-ink-100 text-xs font-medium text-ink-700 mt-3">
                {t('tokens.wallet.rate', { amount: fmt.egp(w.tokenValueEgp) })}
              </p>
            )}
          </div>
        </SectionBody>

        <section aria-labelledby="token-store">
          <h2 id="token-store" className="text-h2 text-ink-900 mb-3">{t('tokens.store.title')}</h2>
          <SectionBody section={store} skeleton={<SkeletonRows rows={2} />}>
            {store.data && store.data.packages.length === 0 ? (
              <EmptyState icon={<Coins className="w-6 h-6 text-brand" />} title={t('tokens.store.empty')} />
            ) : (
              <div className="grid grid-cols-2 gap-3">
                {store.data?.packages.map(p => (
                  <div key={p.id} className="flex flex-col items-center text-center rounded-panel bg-surface shadow-card px-3 pt-4 pb-3">
                    <span className="w-11 h-11 rounded-full bg-surface-tint-1 text-brand flex items-center justify-center" aria-hidden>
                      <Coins className="w-5 h-5" />
                    </span>
                    <p className="text-num-l text-ink-900 tabular-nums mt-2"><bdi>{p.tokens}</bdi></p>
                    <p className="text-caption text-ink-500">{t('tokens.unit')}</p>
                    <p className="text-sm font-semibold text-ink-900 tabular-nums mt-1.5"><bdi>{fmt.egp(p.priceEgp)}</bdi></p>
                    {p.valueEgp > p.priceEgp && (
                      <p className="text-xs font-semibold text-brand mt-0.5">
                        {t('tokens.store.save', { amount: fmt.egp(p.valueEgp - p.priceEgp) })}
                      </p>
                    )}
                    <div className="mt-auto pt-3 w-full">
                      <Button size="sm" fullWidth onClick={() => buy(p)}>
                        {t('tokens.store.buy')}
                      </Button>
                    </div>
                  </div>
                ))}
              </div>
            )}
            <p className="text-xs text-ink-500 mt-2">{t('tokens.store.note')}</p>
          </SectionBody>
        </section>

        <section aria-labelledby="token-history">
          <h2 id="token-history" className="text-h2 text-ink-900 mb-1">{t('tokens.history.title')}</h2>
          {historyError && <ErrorBanner message={historyError} />}
          {historyLoading && history.length === 0 ? <SkeletonRows rows={3} /> : history.length === 0 ? (
            <EmptyState icon={<Coins className="w-6 h-6 text-brand" />} title={t('tokens.history.empty')} />
          ) : (
            <ul className="divide-y divide-ink-100">
              {history.map(tx => <HistoryRow key={tx.id} tx={tx} />)}
            </ul>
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
    <li className="flex items-start gap-3 py-3">
      <div className={`w-9 h-9 rounded-full flex items-center justify-center flex-shrink-0 ${
        incoming ? 'bg-success-tint' : 'bg-ink-100'}`}>
        {incoming
          ? <ArrowDownLeft className="w-4 h-4 text-success" />
          : <ArrowUpRight className="w-4 h-4 text-ink-700" />}
      </div>
      <div className="flex-1 min-w-0">
        <p className="text-sm font-medium text-ink-900">{t(`tokens.type.${tx.type}`)}</p>
        {tx.description && <p className="text-xs text-ink-500 truncate">{tx.description}</p>}
        <p className="text-xs text-ink-500">{fmt.date(tx.createdAt, {
          day: 'numeric', month: 'short', hour: '2-digit', minute: '2-digit' })}</p>
      </div>
      <div className="text-end flex-shrink-0">
        <p className={`text-num-m tabular-nums ${incoming ? 'text-success' : 'text-ink-900'}`}>
          <bdi>{tx.amount > 0 ? '+' : ''}{tx.amount}</bdi>
        </p>
        <p className="text-xs text-ink-500">{t('tokens.history.balance', { count: tx.balanceAfter })}</p>
      </div>
    </li>
  )
}
