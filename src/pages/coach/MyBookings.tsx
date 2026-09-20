import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import { Calendar, Check, Clock, Phone } from 'lucide-react'
import { Link, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { Dialog } from '../../components/Dialog'
import { PendingCashPayments } from '../../components/PendingCashPayments'
import { cashPaymentsApi } from '../../api/cashPayments'
import { Card } from '../../components/Card'
import { Badge, StatusBadge } from '../../components/Badge'
import { EmptyState } from '../../components/EmptyState'
import { RescheduleWidget } from '../../components/RescheduleWidget'
import { useToast } from '../../components/Toast'
import { SkeletonList } from '../../components/Skeleton'
import { ClientSearchField, DayFilter, ALL_DAYS } from '../../components/ListFilters'
import { matchesName, dayKey } from '../../lib/lifecycle'
import { coachShareOf, coachSharePercentage, isSharedRevenue } from '../../lib/revenueShare'
import { useAuth } from '../../context/AuthContext'
import { bookingsApi } from '../../api/bookings'
import { workoutRequestsApi } from '../../api/workoutRequests'
import { coachesApi } from '../../api/coaches'
import { disputesApi } from '../../api/admin'
import { CoachMyClasses } from './MyClasses'
import type { BookingResponse, DisputeResponse } from '../../types'
import { InPersonPausedNotice } from '../../components/InPersonPausedNotice'

function isPast(str: string)   { return new Date(str) < new Date() }
function isFuture(str: string) { return new Date(str) > new Date() }

const DONE_KEY = 'fitlink_coach_session_done'

function getDone(): Set<number> {
  try { return new Set(JSON.parse(localStorage.getItem(DONE_KEY) ?? '[]')) }
  catch { return new Set() }
}
function markDone(id: number) {
  const s = getDone(); s.add(id)
  localStorage.setItem(DONE_KEY, JSON.stringify([...s]))
}

type StatusTab = 'upcoming' | 'pending' | 'completed'
type TypeTab   = 'sessions' | 'classes'

export function CoachMyBookings() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId, user } = useAuth()
  const [bookings, setBookings] = useState<BookingResponse[]>([])
  /* Booking ids the client has asked a plan for. One call for the whole list
     rather than one per card, which is what the coach-and-status index on
     workout_plan_requests exists for. */
  const [planRequested, setPlanRequested] = useState<Set<number>>(new Set())
  const [bookingDisputes, setBookingDisputes] = useState<Record<number, DisputeResponse>>({})
  const [loading, setLoading] = useState(true)
  const [busyId, setBusyId] = useState<string | null>(null)
  const [statusTab, setStatusTab] = useState<StatusTab>('upcoming')
  const [query, setQuery] = useState('')
  const [day, setDay] = useState<string>(ALL_DAYS)
  const [searchParams, setSearchParams] = useSearchParams()
  /* Home's "N classes today" row links here with ?tab=classes, so landing on
     the Sessions tab would drop the coach one tap short of what they clicked. */
  const [typeTab, setTypeTab]     = useState<TypeTab>(
    searchParams.get('tab') === 'classes' ? 'classes' : 'sessions')
  /* Only a gym-affiliated coach is ever assigned classes, so the toggle is
     hidden for independents rather than offering a permanently empty tab. */
  const [isAffiliated, setIsAffiliated] = useState(false)
  /* The GYM's cut, which is how the backend stores it — null when independent.
     Every price on this page is shown net of it. */
  const [gymSharePct, setGymSharePct] = useState<number | null>(null)
  const { showToast } = useToast()

  // Modals
  const [cancelBookingId, setCancelBookingId] = useState<number | null>(null)
  const [cancelling, setCancelling] = useState(false)


  async function load() {
    if (!profileId) return
    try {
      const list = await bookingsApi.listForCoach(profileId)
      setBookings(list)

      // Best-effort: a failure here costs the badge, not the bookings list.
      workoutRequestsApi.listPendingForCoach(profileId)
        .then(rs => setPlanRequested(new Set(rs.map(r => r.bookingId))))
        .catch(() => {})

      const settled = await Promise.allSettled(
        list.filter(b => b.status === 'CONFIRMED')
          .map(b => disputesApi.getByBookingId(b.id).then(d => ({ id: b.id, dispute: d })))
      )
      const map: Record<number, DisputeResponse> = {}
      settled.forEach(r => { if (r.status === 'fulfilled') map[r.value.id] = r.value.dispute })
      setBookingDisputes(map)
    } finally { setLoading(false) }
  }

  useEffect(() => { load() }, [profileId])

  useEffect(() => {
    if (!profileId) return
    coachesApi.getById(profileId)
      .then(c => {
        setIsAffiliated(!c.isIndependent)
        setGymSharePct(c.gymRevenueSharePercentage)
      })
      .catch(() => { setIsAffiliated(false); setGymSharePct(null) })
  }, [profileId])

  /* Arriving from a slot on the Availability page (?slotId=) narrows the list
     to that slot's bookings, so "who is in this slot" is one tap away. */
  const slotFilter = searchParams.get('slotId')
  const slotFilterId = slotFilter ? Number(slotFilter) : null

  const inTab = bookings.filter(b => {
    if (slotFilterId != null && b.availabilitySlotId !== slotFilterId) return false
    const dispute = bookingDisputes[b.id]
    const awaitingReview = !!dispute && dispute.status === 'OPEN'
    const disputeResolved = !!dispute && !!dispute.resolvedAt
    if (statusTab === 'upcoming') {
      return b.status === 'CONFIRMED' && isFuture(b.scheduledStart)
    } else if (statusTab === 'pending') {
      // Ongoing (started but not ended), past-but-unfinalized, or awaiting admin review
      return awaitingReview || (b.status === 'CONFIRMED' && isPast(b.scheduledStart) && !disputeResolved)
    } else {
      // A resolved dispute (refund or not) always counts as completed
      return !awaitingReview && (
        b.status === 'COMPLETED' ||
        b.status === 'CANCELLED' ||
        disputeResolved ||
        (b.status === 'CONFIRMED' && isPast(b.scheduledEnd) && getDone().has(b.id))
      )
    }
  })

  /* The day dropdown offers the days this tab actually holds, so picking one
     can never land on an empty list. Sorted, and computed before the search
     narrows things — otherwise typing a name would quietly delete days from
     the dropdown underneath the coach's finger. */
  const days = [...new Set(inTab.map(b => dayKey(b.scheduledStart)).filter(Boolean))].sort()
  const filtered = inTab.filter(b =>
    matchesName(b.clientFullName, query)
    && (day === ALL_DAYS || dayKey(b.scheduledStart) === day))

  async function handleComplete(bookingId: number) {
    setBusyId(`complete-${bookingId}`)
    try {
      await bookingsApi.complete(bookingId)
      markDone(bookingId)
      showToast(t('coach.bookings.markedCompleted'))
      await load()
    } catch (e: any) { showToast(e?.message || t('coach.bookings.markFailed'), 'error') }
    finally { setBusyId(null) }
  }

  async function handleCoachCancel() {
    if (!profileId || cancelBookingId === null) return
    setCancelling(true)
    try {
      await bookingsApi.coachCancel(cancelBookingId, profileId)
      setCancelBookingId(null)
      showToast(t('coach.bookings.cancelled'))
      await load()
    } catch (e: any) {
      showToast(e?.message || t('coach.bookings.cancelFailed'), 'error')
    } finally {
      setCancelling(false)
    }
  }

  return (
    <div>
      <TopHeader title={t('client.profile.myBookings.title')} showBack={false} />
      <div className="px-5 mt-3 empty:hidden"><InPersonPausedNotice /></div>
      {/* Make the narrowed view obvious and easy to leave — otherwise an empty
          tab looks like the coach has no bookings at all. */}
      {slotFilterId != null && (
        <div className="mx-5 mt-3 flex items-center justify-between gap-3 rounded-card
                        bg-surface-tint-1 border border-border-brand-subtle px-3 py-2">
          <p className="text-xs text-brand-strong">{t('coach.bookings.oneSlotOnly')}</p>
          <button
            onClick={() => setSearchParams({})}
            className="text-xs font-semibold text-brand flex-shrink-0">
            {t('coach.bookings.showAll')}
          </button>
        </div>
      )}
      <div className="px-5 pb-6 pt-4">

        {/* Cash still owed on sessions this coach ran. It belongs here as well
            as on Earnings: Bookings is where a coach looks after a session,
            which is exactly when the money question comes up. Inside the page
            container so it picks up the same gutters and sits clear of the
            status tabs rather than flush against them. */}
        {profileId && (
          <div className="mb-4">
            <PendingCashPayments
              title={t('coach.earnings.pendingCash')}
              load={() => cashPaymentsApi.pendingSessionsForCoach(profileId)}
            />
          </div>
        )}

        {/* Type toggle: Sessions | Classes — the same split the client's
            bookings page uses. Only affiliated coaches get assigned classes, so
            an independent coach never sees the toggle at all rather than
            being offered a tab that is always empty. */}
        {isAffiliated && (
          <div className="flex gap-2 bg-ink-100 p-1 rounded-full mb-3">
            {(['sessions', 'classes'] as TypeTab[]).map(tab => (
              <button key={tab} onClick={() => setTypeTab(tab)}
                className={`flex-1 py-1.5 text-sm font-semibold rounded-full transition-colors ${
                  typeTab === tab ? 'bg-surface text-ink-900 shadow-sm' : 'text-ink-500'
                }`}>
                {t(tab === 'sessions' ? 'nav.sessions' : 'nav.classes')}
              </button>
            ))}
          </div>
        )}

        {/* Classes bring their own upcoming/completed tabs and accept/decline
            actions, so the session status toggle below steps aside for them. */}
        {typeTab === 'classes' ? <CoachMyClasses embedded /> : (
        <>
        {/* Status toggle: Upcoming | Pending | Completed */}
        <div className="flex gap-2 mb-4">
          {(['upcoming', 'pending', 'completed'] as StatusTab[]).map(s => (
            /* Day resets with the tab: a day that exists among upcoming
               sessions usually doesn't among completed ones, and carrying the
               selection over would open the new tab on an empty list. */
            <button key={s} onClick={() => { setStatusTab(s); setDay(ALL_DAYS) }}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                statusTab === s
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t(`bookings.tab.${s}`)}
            </button>
          ))}
        </div>

        {/* Present whenever the tab holds anything, for every coach. Hiding
            these on short lists made the day dropdown look like a feature some
            coaches got and others didn't, rather than one that simply had
            nothing to narrow. */}
        {inTab.length > 0 && (
          <div className="space-y-2 mb-4">
            <ClientSearchField value={query} onChange={setQuery} />
            {days.length > 0 && <DayFilter value={day} onChange={setDay} days={days} />}
          </div>
        )}

        {loading ? (
          <SkeletonList rows={3} />
        ) : filtered.length === 0 ? (
          /* An empty list because of the filters is a different message from
             an empty tab — "no sessions yet" alongside a search box the coach
             just typed into reads as a bug. */
          inTab.length > 0 ? (
            <EmptyState
              icon={<Calendar className="w-6 h-6 text-brand" />}
              title={t('filters.noMatches')}
            />
          ) : (
            <EmptyState
              icon={<Calendar className="w-6 h-6 text-brand" />}
              title={t(`coach.bookings.empty.${statusTab}`)}
              description={statusTab === 'upcoming' ? t('coach.bookings.emptyHint') : undefined}
              action={statusTab === 'upcoming' ? { label: t('coach.bookings.setAvailability'), to: '/coach/availability' } : undefined}
            />
          )
        ) : (
          <div className="space-y-3">
            {filtered.map((b) => {
              const dispute = bookingDisputes[b.id]
              const past      = isPast(b.scheduledEnd)
              const done      = getDone()
              const finalized = b.status !== 'CONFIRMED' || done.has(b.id)
              return (
                <Card key={b.id}>
                  <div className="flex justify-between items-start mb-1">
                    <p className="font-semibold text-ink-900">
                      {fmt.date(b.scheduledStart, {
                        weekday: 'short', month: 'short', day: 'numeric',
                      })}
                    </p>
                    {dispute && dispute.status === 'OPEN'
                      ? <Badge tone="amber">{t('coach.bookings.awaitingReview')}</Badge>
                      : <StatusBadge status={b.status} />
                    }
                  </div>
                  <p className="text-sm text-ink-500">
                    {fmt.time(b.scheduledStart, {
                      hour: '2-digit', minute: '2-digit',
                    })}
                    {' · '}
                    {/* deliveryMode is the slot's own flag; sessionType alone
                        labelled every in-person type but the legacy IN_PERSON
                        as Online. Same rule as the client's list, so the two
                        sides of a session never disagree about its format. */}
                    {(b.deliveryMode
                      ? b.deliveryMode === 'ONLINE'
                      : b.sessionType.includes('ONLINE')) ? t('deliveryMode.online') : t('deliveryMode.inPerson')}
                    {' · '}
                    {/* An affiliated coach sees what they keep, not what the
                        client paid — the gym's cut never reaches them, so the
                        gross figure was never their number. */}
                    {fmt.egp(coachShareOf(b.price, gymSharePct))}
                    {isSharedRevenue(gymSharePct) && (
                      <span className="text-ink-400">
                        {' '}{t('coach.bookings.yourShare', { percent: coachSharePercentage(gymSharePct) })}
                      </span>
                    )}
                  </p>
                  <p className="text-sm text-ink-700 mt-1">
                    {b.clientFullName}
                    {/* The profile opens once the coach has run a session with
                        the client or sold them a package — an upcoming booking
                        alone does not open it (owner, 2026-09-18), so the link
                        follows the server's answer instead of the status and
                        never lands on "not found". */}
                    {b.clientProfileReachable && b.status !== 'CANCELLED' && !dispute && (
                      <>
                        {' · '}
                        <Link to={`/coach/clients/${b.clientProfileId}/profile`} className="text-brand font-semibold">
                          {t('coach.clients.viewProfile')}
                        </Link>
                      </>
                    )}
                  </p>
                  {/* Sent while the booking is on or done, gone once cancelled. */}
                  {b.clientPhoneNumber && (
                    <a href={`tel:${b.clientPhoneNumber}`}
                      aria-label={t('coach.bookings.callClient', { name: b.clientFullName })}
                      className="py-1 -my-1 text-xs text-brand font-medium inline-flex items-center gap-1">
                      <Phone className="w-3.5 h-3.5" /> <span dir="ltr">{b.clientPhoneNumber}</span>
                    </a>
                  )}

                  {dispute?.resolvedAt && (
                    <div className={`mt-2 rounded-xl p-3 text-xs ${
                      dispute.refundIssued
                        ? 'bg-surface-tint-1 border border-border-brand-subtle'
                        : 'bg-amber-50 border border-amber-100'
                    }`}>
                      <p className={`font-semibold inline-flex items-center gap-1 ${
                        dispute.refundIssued ? 'text-brand' : 'text-amber-700'
                      }`}>
                        {dispute.refundIssued
                          ? <><Check className="w-3.5 h-3.5" /> {t('dispute.refundIssued')}</>
                          : t('dispute.noRefund')}
                      </p>
                      {dispute.resolutionNotes && (
                        <p className="text-ink-700 mt-1">{dispute.resolutionNotes}</p>
                      )}
                    </div>
                  )}
                  {dispute && !dispute.resolvedAt && (
                    <p className="text-xs text-amber-600 font-medium mt-2 inline-flex items-center gap-1">
                      <Clock className="w-3.5 h-3.5" /> {t('coach.bookings.underReview')}
                    </p>
                  )}

                  {b.status === 'CONFIRMED' && isFuture(b.scheduledEnd) && (
                    <div className="flex items-center justify-between mt-2">
                      <Link
                        to={`/coach/bookings/${b.id}/plan`}
                        className="text-xs text-brand font-semibold inline-flex items-center gap-1.5"
                      >
                        {/* The client asked for this one. Saving the plan is
                            what answers them — there is no accept step. */}
                        {planRequested.has(b.id) && (
                          <span className="inline-flex items-center px-2 py-0.5 rounded-pill
                                           bg-amber-100 text-amber-700 text-[11px] font-semibold">
                            {t('coach.bookings.planRequested')}
                          </span>
                        )}
                        {t('coach.bookings.manageWorkoutPlan')} →
                      </Link>
                      {isFuture(b.scheduledStart) && (
                        <button onClick={() => setCancelBookingId(b.id)}
                          className="text-xs text-red-600 font-semibold">
                          {t('coach.bookings.cancelSession')}
                        </button>
                      )}
                    </div>
                  )}
                  {b.status === 'CONFIRMED' && isFuture(b.scheduledStart) && profileId && (
                    <RescheduleWidget booking={b} myRole="COACH" myProfileId={profileId} onChanged={load} />
                  )}
                  {b.status === 'COMPLETED' && (
                    <Link
                      to={`/coach/bookings/${b.id}/plan`}
                      className="text-xs text-brand font-semibold mt-2 inline-block"
                    >
                      {t('coach.bookings.viewWorkoutPlan')} →
                    </Link>
                  )}

                  {/* Marking the session done is the coach's side of a past
                      booking. Reporting a problem is not: a dispute counts
                      against whoever provided the session, so the button that
                      used to sit here raised one against this coach's own
                      account and moved them toward auto-suspension. The
                      client's dispute is still shown above; raising one is
                      theirs. */}
                  {!finalized && past && !dispute && (
                    <div className="flex gap-3 mt-2">
                      <button onClick={() => handleComplete(b.id)}
                        disabled={busyId === `complete-${b.id}`}
                        className="text-xs text-brand font-semibold">
                        {busyId === `complete-${b.id}` ? t('common.saving') : t('coach.sessionPrompt.markCompleted')}
                      </button>
                    </div>
                  )}
                </Card>
              )
            })}
          </div>
        )}
        </>
        )}
      </div>

      {cancelBookingId !== null && (
        <Dialog alert label={t('coach.bookings.cancelTitle')}
          onClose={cancelling ? undefined : () => setCancelBookingId(null)}
          className="fixed inset-0 bg-black/50 flex items-end z-50 px-4 pb-[max(1.5rem,env(safe-area-inset-bottom))]">
          <div className="bg-surface rounded-card w-full p-6 shadow-xl">
            <p className="font-bold text-ink-900 mb-1">{t('coach.bookings.cancelTitle')}</p>
            <p className="text-sm text-ink-500 mb-4">
              {t('coach.bookings.cancelBody')}
            </p>
            <div className="flex gap-3">
              <button
                className="flex-1 h-11 rounded-pill border border-ink-200 text-ink-700 text-sm font-semibold"
                onClick={() => setCancelBookingId(null)}>
                {t('coach.bookings.keepSession')}
              </button>
              <button
                className="flex-1 h-11 rounded-pill bg-danger-fill text-white text-sm font-semibold disabled:opacity-60"
                disabled={cancelling} onClick={handleCoachCancel}>
                {cancelling ? t('coach.availability.cancelling') : t('coach.bookings.cancelSession')}
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </div>
  )
}
