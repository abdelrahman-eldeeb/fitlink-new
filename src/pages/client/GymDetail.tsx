import { useEffect, useState } from 'react'
import { Calendar, CreditCard, Banknote, Check, Wallet } from 'lucide-react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { StarRating } from '../../components/StarRating'
import { PromoCodeField } from '../../components/PromoCodeField'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import { ratingsApi } from '../../api/ratings'
import { membershipsApi } from '../../api/memberships'
import { ApiError } from '../../api/client'
import type { ClassScheduleResponse, GymResponse, GymRatingResponse, MembershipTierResponse } from '../../types'

type PayMethod = 'VISA' | 'CASH'

function formatEGP(p: number | string) {
  return `EGP ${parseFloat(String(p)).toFixed(2)}`
}

export function ClientGymDetail() {
  const { gymId } = useParams()
  const navigate  = useNavigate()
  const { profileId } = useAuth()

  const [gym,     setGym]     = useState<GymResponse | null>(null)
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [reviews, setReviews] = useState<GymRatingResponse[]>([])
  const [tiers,   setTiers]   = useState<MembershipTierResponse[]>([])
  const [error,   setError]   = useState<string | null>(null)
  const [toast,   setToast]   = useState<string | null>(null)

  // Payment method modal state
  const [payModal,   setPayModal]   = useState<ClassScheduleResponse | null>(null)
  const [payMethod,  setPayMethod]  = useState<PayMethod>('VISA')
  const [registering, setRegistering] = useState<number | null>(null)

  // Membership purchase modal state
  const [buyingTier, setBuyingTier] = useState<MembershipTierResponse | null>(null)
  const [purchasing, setPurchasing] = useState(false)
  const [purchaseError, setPurchaseError] = useState<string | null>(null)
  const [membershipPromo, setMembershipPromo] = useState<{ code: string; discountAmount: number; finalAmount: number } | null>(null)

  function showToast(msg: string) { setToast(msg); setTimeout(() => setToast(null), 3000) }

  async function loadClasses() {
    if (!gymId) return
    const list = await schedulesApi.listUpcoming(Number(gymId)).catch(() => [])
    // Filter out classes whose start time has already passed
    const now = new Date()
    setClasses(list.filter(c => new Date(`${c.classDate}T${String(c.startTime).slice(0,5)}`) > now))
  }

  useEffect(() => {
    if (!gymId) return
    gymsApi.getById(Number(gymId)).then(setGym)
    loadClasses()
    ratingsApi.listGymRatings(Number(gymId)).then(setReviews).catch(() => {})
    membershipsApi.listForGym(Number(gymId)).then(list => setTiers(list.filter(t => t.isActive))).catch(() => {})
  }, [gymId])

  async function handlePurchaseMembership() {
    if (!buyingTier || !profileId) return
    setPurchasing(true); setPurchaseError(null)
    try {
      await membershipsApi.purchase({
        clientProfileId: profileId,
        membershipTierId: buyingTier.id,
        promoCode: membershipPromo?.code ?? null,
      })
      setBuyingTier(null)
      setMembershipPromo(null)
      showToast('Membership purchased! View it under My Memberships.')
    } catch (err) {
      setPurchaseError(err instanceof ApiError ? err.message : 'Could not complete purchase.')
    } finally {
      setPurchasing(false)
    }
  }

  // Decides whether to show payment modal or register immediately
  function onRegisterClick(c: ClassScheduleResponse) {
    const price = c.priceEgp != null ? parseFloat(String(c.priceEgp)) : 0
    if (price > 0) {
      setPayModal(c)
      setPayMethod('VISA')
    } else {
      registerDirect(c.id)
    }
  }

  async function registerDirect(classScheduleId: number) {
    if (!profileId) return
    setRegistering(classScheduleId)
    setError(null)
    try {
      await schedulesApi.register(classScheduleId, { clientProfileId: profileId })
      showToast('Registered successfully')
      await loadClasses()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not register.')
    } finally {
      setRegistering(null)
    }
  }

  async function handlePayModalConfirm() {
    if (!payModal || !profileId || !gym) return
    const c = payModal
    setPayModal(null)

    if (payMethod === 'CASH') {
      await registerDirect(c.id)
    } else {
      // Visa → go to ClassPay page
      navigate(`/client/class-pay/${c.id}`, {
        state: {
          className:  c.className,
          gymId:      gym.id,
          gymName:    gym.businessName,
          classDate:  c.classDate,
          startTime:  String(c.startTime).slice(0, 5),
          endTime:    String(c.endTime).slice(0, 5),
          priceEgp:   parseFloat(String(c.priceEgp ?? 0)),
        },
      })
    }
  }

  if (!gym) return <Spinner />

  return (
    <div>
      <TopHeader title={gym.businessName} subtitle={gym.city} />
      <div className="px-5 pb-6 space-y-4">

        {toast && (
          <div className="bg-teal-50 border border-teal-100 text-teal-700 text-sm rounded-xl px-4 py-3">
            {toast}
          </div>
        )}
        {error && <ErrorBanner message={error} />}

        {gym.ratingCount > 0 && (
          <div className="flex items-center gap-1.5">
            <StarRating value={gym.averageRating ?? 0} size={16} />
            <span className="text-sm text-ink-500">
              {gym.averageRating?.toFixed(1)} ({gym.ratingCount} review{gym.ratingCount !== 1 ? 's' : ''})
            </span>
          </div>
        )}

        {reviews.length > 0 && (
          <Card>
            <p className="font-semibold text-ink-900 mb-3">Reviews</p>
            <div className="space-y-3">
              {reviews.map(r => (
                <div key={r.id} className="border-b border-ink-100 last:border-0 pb-3 last:pb-0">
                  <div className="flex items-center justify-between mb-1">
                    <p className="text-sm font-medium text-ink-900">{r.clientFullName}</p>
                    <StarRating value={r.stars} size={14} />
                  </div>
                  {r.reviewText && <p className="text-sm text-ink-700">{r.reviewText}</p>}
                </div>
              ))}
            </div>
          </Card>
        )}

        {tiers.length > 0 && (
          <div>
            <p className="font-bold text-ink-900 mb-2 flex items-center gap-1.5">
              <Wallet className="w-4 h-4 text-teal-600" /> Memberships
            </p>
            <div className="space-y-2">
              {tiers.map(t => (
                <Card key={t.id}>
                  <div className="flex justify-between items-center gap-3">
                    <div>
                      <p className="font-semibold text-ink-900">{t.name}</p>
                      <p className="text-xs text-ink-500">{t.durationDays} days access</p>
                      <p className="text-sm font-semibold text-teal-700 mt-1">{formatEGP(t.price)}</p>
                    </div>
                    <Button className="h-10 px-5" onClick={() => setBuyingTier(t)}>Buy</Button>
                  </div>
                </Card>
              ))}
            </div>
          </div>
        )}

        <p className="font-bold text-ink-900 mt-2">Upcoming Classes</p>

        {classes.length === 0 ? (
          <EmptyState icon={<Calendar className="w-6 h-6 text-teal-600" />} title="No upcoming classes" />
        ) : (
          <div className="space-y-3">
            {classes.map(c => {
              const price = c.priceEgp != null ? parseFloat(String(c.priceEgp)) : 0
              const isFull = c.availableSlots <= 0
              return (
                <Card key={c.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">{c.className}</p>
                    <span className="text-xs font-semibold text-ink-500">
                      {c.availableSlots}/{c.totalSlots} open
                    </span>
                  </div>
                  <p className="text-sm text-ink-500">
                    {new Date(c.classDate).toLocaleDateString(undefined, {
                      weekday: 'short', month: 'short', day: 'numeric',
                    })}
                    {' · '}{String(c.startTime).slice(0, 5)} – {String(c.endTime).slice(0, 5)}
                  </p>
                  {price > 0 && (
                    <p className="text-sm font-semibold text-teal-700 mt-1">
                      EGP {price.toFixed(2)}
                    </p>
                  )}
                  <Button
                    fullWidth
                    className="mt-3 h-10"
                    disabled={isFull || registering === c.id}
                    onClick={() => onRegisterClick(c)}
                  >
                    {isFull
                      ? 'Class Full'
                      : registering === c.id
                        ? 'Registering…'
                        : price > 0 ? `Register — EGP ${price.toFixed(2)}` : 'Register (Free)'}
                  </Button>
                </Card>
              )
            })}
          </div>
        )}
      </div>

      {/* Payment method modal for paid classes */}
      {payModal && (
        <div className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-6">
          <div className="bg-white rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 text-center mb-1">How would you like to pay?</p>
            <p className="text-sm text-ink-500 text-center mb-4">
              {payModal.className} ·{' '}
              EGP {parseFloat(String(payModal.priceEgp ?? 0)).toFixed(2)}
            </p>

            <div className="flex gap-3 mb-4">
              {(['VISA','CASH'] as PayMethod[]).map(m => (
                <button key={m} onClick={() => setPayMethod(m)}
                  className={`flex-1 flex flex-col items-center gap-1 py-3 rounded-card border-2
                              transition-colors ${
                    payMethod === m ? 'border-teal-600 bg-teal-50' : 'border-ink-200'
                  }`}>
                  {m === 'VISA'
                    ? <CreditCard className="w-5 h-5 text-teal-600" />
                    : <Banknote className="w-5 h-5 text-teal-600" />}
                  <span className={`text-sm font-semibold ${
                    payMethod === m ? 'text-teal-700' : 'text-ink-900'
                  }`}>{m === 'VISA' ? 'Visa' : 'Cash'}</span>
                  <span className="text-xs text-ink-500">
                    {m === 'VISA' ? 'Pay online now' : 'Pay at the gym'}
                  </span>
                </button>
              ))}
            </div>

            <Button fullWidth onClick={handlePayModalConfirm}>
              {payMethod === 'CASH' ? 'Book (Pay by Cash)' : 'Continue to Payment'}
            </Button>
            <button
              className="w-full text-xs text-ink-500 py-2 mt-1"
              onClick={() => setPayModal(null)}>
              Cancel
            </button>
          </div>
        </div>
      )}

      {/* Membership purchase modal */}
      {buyingTier && (
        <div className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-white rounded-card w-full max-w-sm p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">Buy this membership?</p>
            <p className="text-sm text-ink-500 mb-3">
              {buyingTier.name} · {buyingTier.durationDays} days access
            </p>
            {membershipPromo ? (
              <div className="mb-4">
                <p className="text-sm text-ink-400 line-through">{formatEGP(buyingTier.price)}</p>
                <p className="text-2xl font-bold text-teal-700">{formatEGP(membershipPromo.finalAmount)}</p>
              </div>
            ) : (
              <p className="text-2xl font-bold text-teal-700 mb-4">{formatEGP(buyingTier.price)}</p>
            )}
            <div className="mb-4">
              <PromoCodeField
                gymId={gym.id}
                amount={Number(buyingTier.price)}
                onApplied={(codeVal, discountAmount, finalAmount) => setMembershipPromo({ code: codeVal, discountAmount, finalAmount })}
                onCleared={() => setMembershipPromo(null)}
              />
            </div>
            {purchaseError && (
              <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3 mb-3">
                {purchaseError}
              </div>
            )}
            <div className="flex gap-3">
              <Button fullWidth variant="outline" onClick={() => { setBuyingTier(null); setMembershipPromo(null) }}>Cancel</Button>
              <Button fullWidth disabled={purchasing} onClick={handlePurchaseMembership}>
                {purchasing ? 'Processing…' : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> Confirm
                  </span>
                )}
              </Button>
            </div>
          </div>
        </div>
      )}
    </div>
  )
}
