import { useEffect, useState } from 'react'
import { useParams, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { Spinner, ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { schedulesApi } from '../../api/schedules'
import { ApiError } from '../../api/client'
import type { ClassScheduleResponse, GymResponse } from '../../types'

type PayMethod = 'VISA' | 'CASH'

export function ClientGymDetail() {
  const { gymId } = useParams()
  const navigate  = useNavigate()
  const { profileId } = useAuth()

  const [gym,     setGym]     = useState<GymResponse | null>(null)
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [error,   setError]   = useState<string | null>(null)
  const [toast,   setToast]   = useState<string | null>(null)

  // Payment method modal state
  const [payModal,   setPayModal]   = useState<ClassScheduleResponse | null>(null)
  const [payMethod,  setPayMethod]  = useState<PayMethod>('VISA')
  const [registering, setRegistering] = useState<number | null>(null)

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
  }, [gymId])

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
      showToast('Registered successfully ✓')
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

        <p className="font-bold text-ink-900 mt-2">Upcoming Classes</p>

        {classes.length === 0 ? (
          <EmptyState icon="🗒️" title="No upcoming classes" />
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
                  <span className="text-xl">{m === 'VISA' ? '💳' : '💵'}</span>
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
    </div>
  )
}
