import { useEffect, useState } from 'react'
import { useFormat } from '../../lib/format'
import { useTranslation } from 'react-i18next'
import type { TFunction } from 'i18next'
import { Link } from 'react-router-dom'
import { CalendarDays, Phone } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { BookingStatusBadge } from '../../components/BookingStatusBadge'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonList } from '../../components/Skeleton'
import { ClientSearchField, DayFilter, ALL_DAYS } from '../../components/ListFilters'
import { matchesName } from '../../lib/lifecycle'
import { coachShareOf, coachSharePercentage, isSharedRevenue } from '../../lib/revenueShare'
import { coachesApi } from '../../api/coaches'
import { useAuth } from '../../context/AuthContext'
import { schedulesApi, type ClassRegistrantResponse } from '../../api/schedules'
import { ratingsApi } from '../../api/ratings'
import { useToast } from '../../components/Toast'
import type { ClassScheduleResponse } from '../../types'
import { ExternalBadge } from '../../components/ExternalBooking'

type Tab = 'upcoming' | 'pending' | 'completed'

function classStart(c: ClassScheduleResponse) { return new Date(`${c.classDate}T${c.startTime}`) }
function classEnd(c: ClassScheduleResponse)   { return new Date(`${c.classDate}T${c.endTime}`) }
function isPast(c: ClassScheduleResponse)     { return classEnd(c) < new Date() }
/** Started but not finished — the class the coach is standing in right now.
 *  Same definition the client's bookings page uses for its Pending tab. */
function isOngoing(c: ClassScheduleResponse) {
  const now = new Date()
  return classStart(c) <= now && classEnd(c) > now
}
/* Both take the locale-bound formatter, so a class card follows the language
   the coach picked rather than the browser's. */
function formatEGP(
  fmt: ReturnType<typeof useFormat>, tr: TFunction,
  price: number | null, gymSharePct: number | null,
) {
  // Shown net of the gym's cut, the same way session prices are on Bookings.
  return price == null ? tr('client.classPay.free') : fmt.egp(coachShareOf(price, gymSharePct))
}

function formatWhen(fmt: ReturnType<typeof useFormat>, c: ClassScheduleResponse) {
  const when = fmt.date(`${c.classDate}T${c.startTime}`, {
    weekday: 'short', month: 'short', day: 'numeric',
  })
  return `${when} · ${c.startTime}–${c.endTime}`
}

/** US-57d — a gym-affiliated coach's own view of the classes their gym put
 *  them on. Assignment is immediate: there is nothing to accept or decline,
 *  so this is a schedule to read rather than a queue to answer. A coach who
 *  can't take a class takes it up with the gym, which reassigns it. */
export function CoachMyClasses({ embedded = false }: { embedded?: boolean } = {}) {
  const { t: tr } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const [classes, setClasses] = useState<ClassScheduleResponse[]>([])
  const [tab, setTab] = useState<Tab>('upcoming')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [query, setQuery] = useState('')
  const [day, setDay] = useState<string>(ALL_DAYS)
  /* Who is in each class — the people with a place, REGISTERED or ATTENDED.
     A class carries no client names of its own, so searching one by client
     means holding its roster — fetched once alongside the classes rather than
     on each keystroke — and the same roster is what the card lists. */
  const [rosterByClass, setRosterByClass] = useState<Record<number, ClassRegistrantResponse[]>>({})
  const [expandedId, setExpandedId] = useState<number | null>(null)
  const [markingId, setMarkingId] = useState<number | null>(null)
  const { showToast } = useToast()
  /* The GYM's cut — every class here belongs to a gym, so prices are shown net
     of it, matching the coach's Bookings page. */
  const [gymSharePct, setGymSharePct] = useState<number | null>(null)

  useEffect(() => {
    if (!profileId) return
    coachesApi.getById(profileId)
      .then(c => setGymSharePct(c.gymRevenueSharePercentage))
      .catch(() => setGymSharePct(null))
  }, [profileId])

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    schedulesApi.listForCoach(profileId)
      .then(setClasses)
      .catch(() => setError(tr('coach.myClasses.loadFailed')))
      .finally(() => setLoading(false))
  }, [profileId])

  useEffect(() => {
    if (classes.length === 0) return
    let cancelled = false
    // Rosters are a convenience for search, so a class whose roster fails to
    // load still lists — it just can't be found by the name of someone in it.
    Promise.allSettled(classes.map(c =>
      schedulesApi.listRegistrants(c.id).then(rs => ({ id: c.id, rs }))))
      .then(results => {
        if (cancelled) return
        const map: Record<number, ClassRegistrantResponse[]> = {}
        results.forEach(r => {
          if (r.status !== 'fulfilled') return
          // The server already leaves out cancelled and no-show places.
          map[r.value.id] = r.value.rs
        })
        setRosterByClass(map)
      })
    return () => { cancelled = true }
  }, [classes])

  /* The coach running the class completes a place once its QR was scanned —
     ATTENDED -> COMPLETED, the same rule as a session (owner, 2026-09-24). It
     moves no money and earns no points; the scan did those. The roster is
     re-read afterwards, so the badge is the server's answer, not a guess. */
  async function markCompleted(classId: number, r: ClassRegistrantResponse) {
    // An external attendee has no QR to scan, so never reaches ATTENDED.
    if (r.clientProfileId == null) return
    setMarkingId(r.registrationId)
    try {
      await ratingsApi.markClassAttended(classId, r.clientProfileId)
      const fresh = await schedulesApi.listRegistrants(classId)
      setRosterByClass(prev => ({ ...prev, [classId]: fresh }))
      showToast(tr('coach.myClasses.markedCompleted'))
    } catch (e: any) {
      showToast(e?.message || tr('coach.myClasses.markAttendedFailed'), 'error')
    } finally {
      setMarkingId(null)
    }
  }

  /* A deactivated class is dead to the coach either way, so it never shows.
     The three tabs partition the rest by the clock: not started, running now,
     finished. Upcoming used to include a class already in progress, which put
     the one happening right now at the bottom of a list of future ones. */
  const active = classes.filter(c => c.isActive !== false)
  const upcoming = active.filter(c => !isPast(c) && !isOngoing(c))
    .sort((a, b) => classEnd(a).getTime() - classEnd(b).getTime())
  const ongoing = active.filter(isOngoing)
    .sort((a, b) => classEnd(a).getTime() - classEnd(b).getTime())
  const completed = active.filter(isPast)
  const inTab = tab === 'upcoming' ? upcoming : tab === 'pending' ? ongoing : completed

  /* classDate is already a plain `yyyy-mm-dd`, so it is its own day key. */
  const days = [...new Set(inTab.map(c => c.classDate))].sort()
  const shown = inTab.filter(c =>
    (day === ALL_DAYS || c.classDate === day)
    // A class matches a name search when someone in it does.
    && (!query.trim() || (rosterByClass[c.id] ?? []).some(r => matchesName(r.clientFullName, query))))

  return (
    <div>
      {!embedded && (
        <TopHeader title={tr('coach.myClasses.title')} subtitle={tr('coach.myClasses.subtitle')} />
      )}
      <div className={embedded ? '' : 'px-5 pb-6'}>

        {error && (
          <div className="bg-red-50 border border-red-100 text-red-700 text-sm rounded-xl
                          px-4 py-3 mb-3">{error}</div>
        )}

        <div className="flex gap-2 mb-4">
          {(['upcoming', 'pending', 'completed'] as Tab[]).map(t => (
            /* Day resets with the tab — the days on offer differ per tab. */
            <button key={t} onClick={() => { setTab(t); setDay(ALL_DAYS) }}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border transition-colors ${
                tab === t
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-200 text-ink-600'
              }`}>
              {t === 'upcoming' ? `${tr('bookings.tab.upcoming')}${upcoming.length ? ` (${upcoming.length})` : ''}`
                : t === 'pending' ? `${tr('bookings.tab.pending')}${ongoing.length ? ` (${ongoing.length})` : ''}`
                : tr('bookings.tab.completed')}
            </button>
          ))}
        </div>

        {inTab.length > 0 && (
          <div className="space-y-2 mb-4">
            <ClientSearchField value={query} onChange={setQuery} />
            {days.length > 0 && <DayFilter value={day} onChange={setDay} days={days} />}
          </div>
        )}

        {loading ? (
          <SkeletonList rows={3} />
        ) : shown.length === 0 ? (
          inTab.length > 0 ? (
            <EmptyState
              icon={<CalendarDays className="w-6 h-6 text-brand" />}
              title={tr('filters.noMatches')}
            />
          ) : (
            <EmptyState
              icon={<CalendarDays className="w-6 h-6 text-brand" />}
              title={tr(`coach.myClasses.empty.${tab}`)}
              description={tr(`coach.myClasses.emptyHint.${tab}`)}
            />
          )
        ) : (
          <div className="space-y-3">
            {shown.map(c => {
              return (
                <Card key={c.id}>
                  {/* No status badge: every class here is one the gym put this
                      coach on, and there is nothing for them to answer. */}
                  <div className="min-w-0">
                    <p className="font-semibold text-ink-900 truncate">{c.className}</p>
                    <p className="text-xs text-ink-500 mt-0.5">{formatWhen(fmt, c)}</p>
                    {c.gymName && <p className="text-xs text-ink-500">{c.gymName}</p>}
                  </div>

                  <div className="flex gap-4 mt-2 text-xs text-ink-500">
                    <span>{c.totalSlots - c.availableSlots}/{c.totalSlots} booked</span>
                    <span>
                      {formatEGP(fmt, tr, c.priceEgp, gymSharePct)}
                      {c.priceEgp != null && isSharedRevenue(gymSharePct) && (
                        <span className="text-ink-400">
                          {' '}{tr('coach.bookings.yourShare', { percent: coachSharePercentage(gymSharePct) })}
                        </span>
                      )}
                    </span>
                  </div>

                  {rosterByClass[c.id] && (
                    <button onClick={() => setExpandedId(expandedId === c.id ? null : c.id)}
                      className="py-2 -my-2 mt-1 text-xs text-brand font-semibold">
                      {expandedId === c.id
                        ? tr('coach.myClasses.hideParticipants')
                        : tr('coach.myClasses.showParticipants', { count: rosterByClass[c.id].length })}
                    </button>
                  )}

                  {expandedId === c.id && rosterByClass[c.id] && (
                    <div className="mt-3 pt-3 border-t border-ink-100 space-y-2">
                      {rosterByClass[c.id].length === 0 ? (
                        <p className="text-xs text-ink-500">{tr('coach.myClasses.noParticipants')}</p>
                      ) : rosterByClass[c.id].map(r => (
                        <div key={r.registrationId} className="py-2 border-b border-ink-100 last:border-0">
                          <div className="flex justify-between items-center gap-2">
                            <div className="min-w-0">
                              <p className="text-sm font-medium text-ink-900 truncate">
                                {r.clientFullName}
                                {r.bookingSource === 'EXTERNAL' && <span className="ms-2"><ExternalBadge /></span>}
                              </p>
                              {r.clientPhoneNumber && (
                                <a href={`tel:${r.clientPhoneNumber}`}
                                  className="text-xs text-brand font-medium inline-flex items-center gap-1">
                                  <Phone className="w-3.5 h-3.5" /> {r.clientPhoneNumber}
                                </a>
                              )}
                            </div>
                            <div className="flex items-center gap-2 shrink-0">
                              {r.lifecycleStatus === 'ATTENDED' && (
                                <button onClick={() => markCompleted(c.id, r)}
                                  disabled={markingId === r.registrationId}
                                  className="h-9 px-3 rounded-pill text-xs font-semibold bg-brand-fill
                                             text-on-fill disabled:opacity-60">
                                  {markingId === r.registrationId
                                    ? tr('common.saving') : tr('coach.sessionPrompt.markCompleted')}
                                </button>
                              )}
                              <BookingStatusBadge status={r.lifecycleStatus} />
                            </div>
                          </div>
                          {r.lifecycleStatus === 'ACTIVE' && r.bookingSource !== 'EXTERNAL' && (
                            <p className="text-xs text-ink-500 mt-1">
                              {tr('coach.myClasses.scanToCheckIn')}{' '}
                              <Link to="/coach/scan" className="text-brand font-semibold">
                                {tr('coach.bookings.openScanner')} →
                              </Link>
                            </p>
                          )}
                          {/* The coach teaching the class may open the profile
                              of anyone with a place in it (owner, 2026-09-19);
                              follow the server's answer rather than the status. */}
                          {r.clientProfileReachable && (
                            <Link to={`/coach/clients/${r.clientProfileId}/profile`}
                              className="text-xs text-ink-500 font-medium mt-1 inline-block">
                              {tr('coach.clients.viewProfile')}
                            </Link>
                          )}
                        </div>
                      ))}
                    </div>
                  )}
                </Card>
              )
            })}
          </div>
        )}
      </div>
    </div>
  )
}
