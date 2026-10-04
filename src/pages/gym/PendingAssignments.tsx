import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Shuffle, Check, Phone, UserCheck } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { EmptyState } from '../../components/EmptyState'
import { useToast } from '../../components/Toast'
import { useAuth } from '../../context/AuthContext'
import { packagesApi } from '../../api/packages'
import { bookingsApi } from '../../api/bookings'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type {
  ClientPackageResponse, BookingResponse, CoachPackageResponse, CoachProfileResponse, GymResponse,
} from '../../types'

/**
 * Coach assignments: how a coach is picked when the client leaves it to the
 * gym (auto-assign or manual), and the packages and sessions waiting on that
 * pick. The setting used to sit on the gym Profile and the waiting list on its
 * own "Random assignments" page; the owner put them together under Coaches
 * (2026-10-03), since one decides whether the other fills up.
 */
export function GymPendingAssignments() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [packages, setPackages] = useState<ClientPackageResponse[]>([])
  const { showToast } = useToast()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  const [gymPackages, setGymPackages] = useState<CoachPackageResponse[]>([])
  const [coaches, setCoaches] = useState<CoachProfileResponse[]>([])
  const [error, setError] = useState<string | null>(null)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [assigningPackage, setAssigningPackage] = useState<ClientPackageResponse | null>(null)
  const [packageCoachChoice, setPackageCoachChoice] = useState('')
  const [bookingCoachChoice, setBookingCoachChoice] = useState<Record<number, string>>({})
  const [gym, setGym] = useState<GymResponse | null>(null)
  const [savingMode, setSavingMode] = useState(false)

  function coachName(coachProfileId: number) {
    return coaches.find(c => c.id === coachProfileId)?.fullName ?? `Coach #${coachProfileId}`
  }

  function load() {
    if (!profileId) return
    packagesApi.listPendingAssignmentsForGym(profileId).then(setPackages).catch(() => {})
    bookingsApi.listPendingAssignmentsForGym(profileId).then(setBookings).catch(() => {})
    packagesApi.listGymUsePackages(profileId).then(setGymPackages).catch(() => {})
    gymsApi.listAffiliatedCoaches(profileId).then(setCoaches).catch(() => {})
    gymsApi.getById(profileId).then(setGym).catch(() => {})
  }
  useEffect(load, [profileId])

  /** Saves on tap. updateGym takes the whole details form, so the stored
   *  details go back unchanged with only the assignment mode flipped. */
  async function handleSetAutoAssign(value: boolean) {
    if (!profileId || !gym) return
    setSavingMode(true)
    setError(null)
    try {
      const updated = await gymsApi.updateGym(profileId, {
        businessName: gym.businessName,
        buildingNumber: gym.buildingNumber ?? '',
        streetName: gym.streetName ?? '',
        area: gym.area ?? '',
        city: gym.city,
        governorate: gym.governorate ?? '',
        googleMapsUrl: gym.googleMapsUrl || null,
        bio: gym.bio || null,
        autoAssignCoaches: value,
      })
      setGym(updated)
      showToast(t('gym.profile.saved'))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.profile.settingFailed'))
    } finally {
      setSavingMode(false)
    }
  }

  async function handleAssignPackage() {
    if (!assigningPackage || !packageCoachChoice) return
    setBusyId(`pkg-${assigningPackage.id}`)
    try {
      await packagesApi.assignCoach(assigningPackage.id, { coachPackageId: Number(packageCoachChoice) })
      showToast(t('gym.assignments.assigned'))
      setAssigningPackage(null)
      setPackageCoachChoice('')
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.assignments.assignFailed'))
    } finally {
      setBusyId(null)
    }
  }

  async function handleConfirmBooking(booking: BookingResponse) {
    const chosen = bookingCoachChoice[booking.id]
    const chosenId = chosen ? Number(chosen) : booking.coachProfileId
    setBusyId(`booking-${booking.id}`)
    setError(null)
    try {
      if (chosenId === booking.coachProfileId) {
        await bookingsApi.confirmAssignment(booking.id)
      } else {
        await bookingsApi.reassignCoach(booking.id, chosenId)
      }
      load()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('gym.assignments.confirmFailed'))
    } finally {
      setBusyId(null)
    }
  }

  return (
    <div>
      <TopHeader title={t('gym.assignments.title')} subtitle={t('gym.assignments.subtitle')} backFallback="/gym/coaches?tab=manage" />
      <div className="px-5 space-y-4 pb-6">
        {error && <ErrorBanner message={error} />}

        <section>
          <p className="font-semibold text-ink-900">{t('gym.assignments.howTitle')}</p>
          <p className="text-xs text-ink-500 mt-0.5 mb-3">{t('gym.profile.coachAssignmentHint')}</p>
          <div role="radiogroup" aria-label={t('gym.assignments.howTitle')} className="flex gap-3">
            {([[true, 'autoAssign', 'autoAssignHint', Shuffle], [false, 'manual', 'manualHint', UserCheck]] as const)
              .map(([value, label, hint, Icon]) => {
                const on = gym?.autoAssignCoaches === value
                return (
                  <button key={label} type="button" role="radio" aria-checked={on}
                    onClick={() => { if (!on) handleSetAutoAssign(value) }} disabled={savingMode || !gym}
                    className={`flex-1 py-3.5 px-3 rounded-2xl border text-sm font-semibold text-center transition-colors disabled:opacity-60 ${
                      on ? 'border-border-brand bg-surface-tint-1 text-brand' : 'border-line text-ink-900'
                    }`}>
                    <Icon className="w-5 h-5 mx-auto mb-1" aria-hidden />
                    {t(`gym.profile.${label}`)}
                    <span className="block text-xs font-normal text-ink-500 mt-0.5">{t(`gym.profile.${hint}`)}</span>
                  </button>
                )
              })}
          </div>
        </section>

        <p className="font-bold text-ink-900 pt-2">{t('gym.assignments.waitingTitle')}</p>

        <div>
          <p className="font-semibold text-ink-900 mb-2">{t('coach.availability.packages')}</p>
          {packages.length === 0 ? (
            <EmptyState icon={<Shuffle className="w-6 h-6 text-brand" />} title={t('gym.assignments.noPackages')} />
          ) : (
            <div className="space-y-2">
              {packages.map(p => (
                <Card key={p.id}>
                  <p className="font-semibold text-ink-900">{p.packageName}</p>
                  <p className="text-xs text-ink-500">
                    Currently defaults to {p.coachName} · {p.sessionsRemaining ?? '∞'} sessions
                  </p>
                  <Button className="h-11 px-4 text-sm mt-2" disabled={busyId === `pkg-${p.id}`}
                    onClick={() => { setAssigningPackage(p); setPackageCoachChoice('') }}>
                    {t('gym.assignments.assignCoach')}
                  </Button>
                </Card>
              ))}
            </div>
          )}
        </div>

        <div>
          <p className="font-semibold text-ink-900 mb-2">{t('nav.sessions')}</p>
          {bookings.length === 0 ? (
            <EmptyState icon={<Shuffle className="w-6 h-6 text-brand" />} title={t('gym.assignments.noSessions')} />
          ) : (
            <div className="space-y-2">
              {bookings.map(b => (
                <Card key={b.id}>
                  <p className="font-semibold text-ink-900">{b.clientFullName}</p>
                  {/* The gym settles this session, so it gets the client's
                      number while the booking is on (never once cancelled). */}
                  {b.clientPhoneNumber && (
                    <a href={`tel:${b.clientPhoneNumber}`}
                      aria-label={t('coach.bookings.callClient', { name: b.clientFullName })}
                      className="py-1 -my-1 text-xs text-brand font-medium inline-flex items-center gap-1">
                      <Phone className="w-3.5 h-3.5" /> <span dir="ltr">{b.clientPhoneNumber}</span>
                    </a>
                  )}
                  <p className="text-xs text-ink-500 mb-2">
                    Currently {coachName(b.coachProfileId)} ·{' '}
                    {fmt.date(b.scheduledStart, {
                      weekday: 'short', month: 'short', day: 'numeric', hour: '2-digit', minute: '2-digit',
                    })}
                  </p>
                  <SelectField label={t('gym.assignments.coach')} value={bookingCoachChoice[b.id] ?? String(b.coachProfileId)}
                    onChange={e => setBookingCoachChoice(prev => ({ ...prev, [b.id]: e.target.value }))}>
                    {coaches.map(c => <option key={c.id} value={c.id}>{c.fullName}</option>)}
                  </SelectField>
                  <Button className="h-11 px-4 text-sm mt-2" disabled={busyId === `booking-${b.id}`}
                    onClick={() => handleConfirmBooking(b)}>
                    {busyId === `booking-${b.id}` ? t('client.waitlist.confirming') : (
                      <span className="inline-flex items-center justify-center gap-1.5">
                        <Check className="w-4 h-4" /> {t('common.confirm')}
                      </span>
                    )}
                  </Button>
                </Card>
              ))}
            </div>
          )}
        </div>
      </div>

      {assigningPackage && (
        <Dialog label={t('gym.assignments.assignCoachFor', { name: assigningPackage.packageName })}
          onClose={() => { setAssigningPackage(null); setPackageCoachChoice('') }}
          className="fixed inset-0 bg-black/50 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-panel w-full max-w-sm p-6 shadow-card-md fl-pop">
            <p className="font-bold text-ink-900 mb-3">{t('gym.assignments.assignCoachFor', { name: assigningPackage.packageName })}</p>
            <SelectField label={t('gym.assignments.coach')} value={packageCoachChoice}
              onChange={e => setPackageCoachChoice(e.target.value)}>
              <option value="">{t('gym.classes.chooseCoachOption')}</option>
              {gymPackages.map(gp => (
                <option key={gp.id} value={gp.id}>{coachName(gp.coachProfileId)} · {gp.name}</option>
              ))}
            </SelectField>
            <div className="flex gap-3 mt-4">
              <Button fullWidth variant="outline"
                onClick={() => { setAssigningPackage(null); setPackageCoachChoice('') }}>
                {t('common.cancel')}
              </Button>
              <Button fullWidth disabled={!packageCoachChoice || busyId === `pkg-${assigningPackage.id}`}
                onClick={handleAssignPackage}>
                {busyId === `pkg-${assigningPackage.id}` ? t('common.saving') : t('common.confirm')}
              </Button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}
