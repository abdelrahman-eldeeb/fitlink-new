import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useLocation, useSearchParams } from 'react-router-dom'
import { ArrowLeftRight, Coins, Shuffle, UserCog, UserSearch, Users } from 'lucide-react'
import { NavRow, StatTile, StatusTabs } from '../../components/CoachUI'
import { Card } from '../../components/Card'
import { TopHeader } from '../../components/TopHeader'
import { useAuth } from '../../context/AuthContext'
import { useFormat } from '../../lib/format'
import { gymsApi } from '../../api/gyms'
import { packagesApi } from '../../api/packages'
import { bookingsApi } from '../../api/bookings'
import { sessionTypesApi } from '../../api/sessionTypes'
import { isIndividualSessionType } from './IndividualPricing'
import { GymMyCoaches } from './MyCoaches'
import { GymSessions } from './Sessions'
import { GymPositions } from './Positions'
import type { CoachProfileResponse, GymResponse } from '../../types'

interface CoachSetup {
  gym: GymResponse | null
  coachCount: number | null
  /** Packages and sessions whose client left the coach to the gym. */
  waiting: number | null
  price: number | null
  /** Coaches whose payout split has been set, of all affiliated coaches. */
  splitSet: number | null
}

/** The figures the roster tab's tiles and Manage rows show. Each request
 *  fails on its own, so one missing number never blanks the others. */
function useCoachSetup(profileId: number | null): CoachSetup {
  const [setup, setSetup] = useState<CoachSetup>({
    gym: null, coachCount: null, waiting: null, price: null, splitSet: null,
  })
  useEffect(() => {
    if (!profileId) return
    const patch = (p: Partial<CoachSetup>) => setSetup(prev => ({ ...prev, ...p }))
    gymsApi.getById(profileId).then(gym => patch({ gym })).catch(() => {})
    gymsApi.listAffiliatedCoaches(profileId).then(c => patch({
      coachCount: c.length,
      splitSet: c.filter(x => x.gymRevenueSharePercentage != null).length,
    })).catch(() => {})
    Promise.all([
      packagesApi.listPendingAssignmentsForGym(profileId),
      bookingsApi.listPendingAssignmentsForGym(profileId),
    ]).then(([pkgs, bookings]) => patch({ waiting: pkgs.length + bookings.length })).catch(() => {})
    Promise.all([sessionTypesApi.listActive('COACH'), sessionTypesApi.getGymPricing(profileId)])
      .then(([types, pricing]) => {
        const individual = types.find(st => isIndividualSessionType(st.name))
        const row = individual && pricing.find(p => p.sessionTypeId === individual.id)
        patch({ price: row ? row.priceEgp : null })
      }).catch(() => {})
  }, [profileId])
  return setup
}

type Tab = 'roster' | 'hiring' | 'manage'

/* The second element is a translation key, not a label — the tab strip renders
   it through t() so switching language re-labels the tabs in place. */
const TABS: [Tab, string][] = [
  ['roster', 'gym.coaches.tab.roster'],
  ['manage', 'gym.coaches.tab.manage'],
  ['hiring', 'gym.coaches.tab.hiring'],
]

function tabFrom(value: string | null): Tab {
  return TABS.some(([key]) => key === value) ? (value as Tab) : 'roster'
}

/**
 * Everything about the gym's coaches in one place.
 *
 * Hiring used to be its own bottom-nav entry, but posting a position and
 * managing the people who answered it are the same job seen at two moments —
 * and the roster is where you end up either way. Manage holds the gym-wide
 * coach settings that used to sit on the gym Profile (owner, 2026-10-03).
 *
 * There is no Sessions tab any more: "Manage sessions" on a roster card opens
 * that coach's slots as a pushed screen (`?tab=sessions` + the coach in the
 * history entry), so Back returns to the roster.
 */
export function GymCoaches() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { profileId } = useAuth()
  const setup = useCoachSetup(profileId)
  const [searchParams, setSearchParams] = useSearchParams()
  // Read from the URL on every render, not copied into state once: a Back
  // that pops a history entry has to move the tabs too.
  const tab = tabFrom(searchParams.get('tab'))

  function selectTab(next: Tab) {
    // Kept in the URL so returning from a coach detail lands on the same half.
    // Replaced, not pushed: switching tabs is not a step Back should undo.
    setSearchParams(next === 'roster' ? {} : { tab: next }, { replace: true })
  }

  // Pushed, with the coach in the entry's state (plus `view`, so the gym nav
  // hides as on every sub-screen): Back returns to the roster.
  function manageSessions(coach: CoachProfileResponse) {
    setSearchParams({ tab: 'sessions' }, { state: { coach, view: 'sessions' } })
  }

  const location = useLocation()
  if (searchParams.get('tab') === 'sessions'
    && (location.state as { coach?: CoachProfileResponse } | null)?.coach) {
    return <GymSessions />
  }

  return (
    <div>
      <TopHeader title={t('nav.coaches')} subtitle={t('gym.coaches.subtitle')} showBack={false}
        action={
          /* Finding coaches to hire is a secondary job here — the roster comes first. */
          <Link to="/gym/browse-coaches"
            className="h-9 px-3 rounded-full border border-ink-100 text-xs font-semibold text-brand inline-flex items-center gap-1.5 shrink-0">
            <UserSearch className="w-4 h-4" aria-hidden /> {t('coach.clients.browse')}
          </Link>
        } />

      <div className="px-5 mb-1">
        <StatusTabs<Tab> value={tab} onChange={selectTab}
          options={TABS.map(([key, labelKey]) => ({ value: key, label: t(labelKey) }))} />
      </div>

      {tab === 'roster' && (
        <>
          <div className="px-5 pt-3">
            <div className="flex gap-3">
              <StatTile icon={<Users className="w-5 h-5" />} value={setup.coachCount ?? 0}
                label={t('gym.coachSetup.coaches')} loading={setup.coachCount === null} />
              <StatTile tone="amber" icon={<Shuffle className="w-5 h-5" />} value={setup.waiting ?? 0}
                label={t('gym.coachSetup.awaitingCoach')} loading={setup.waiting === null} />
            </div>
          </div>
          <div className="pt-2">
            <GymMyCoaches embedded onManageSessions={manageSessions} />
          </div>
        </>
      )}
      {/* Gym-wide coach settings (owner, 2026-10-03). Packages are per coach,
          so they open from each roster card instead. */}
      {tab === 'manage' && (
        <div className="px-5 pt-4 pb-8">
          <Card className="py-0">
            <NavRow tile to="/gym/pending-assignments" icon={<UserCog className="w-5 h-5" />}
              label={t('gym.assignments.title')}
              hint={setup.waiting ? t('gym.coachSetup.waitingCount', { count: setup.waiting }) : t('gym.assignments.subtitle')}
              value={setup.gym ? t(setup.gym.autoAssignCoaches ? 'gym.profile.autoAssign' : 'gym.profile.manual') : undefined} />
            <NavRow tile to="/gym/payout" icon={<ArrowLeftRight className="w-5 h-5" />}
              label={t('gym.profile.payout')}
              hint={setup.coachCount
                ? t('gym.profile.payoutSetFor', { count: setup.splitSet ?? 0, total: setup.coachCount })
                : undefined} />
            <NavRow tile to="/gym/pricing" icon={<Coins className="w-5 h-5" />}
              label={t('gym.profile.individualPricing')}
              value={setup.price != null ? fmt.egp(setup.price) : t('client.editProfile.notSet')} />
          </Card>
        </div>
      )}
      {tab === 'hiring' && <GymPositions embedded />}
    </div>
  )
}
