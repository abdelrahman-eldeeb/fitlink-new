import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Link, useSearchParams } from 'react-router-dom'
import { Search } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { GymMyCoaches } from './MyCoaches'
import { GymSessions } from './Sessions'
import { GymPositions } from './Positions'
import type { CoachProfileResponse } from '../../types'

type Tab = 'roster' | 'sessions' | 'hiring'

/* The second element is a translation key, not a label — the tab strip renders
   it through t() so switching language re-labels the tabs in place. */
const TABS: [Tab, string][] = [
  ['roster', 'gym.coaches.tab.roster'],
  ['sessions', 'gym.coaches.tab.sessions'],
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
 * and the roster is where you end up either way. Sessions joins them because a
 * slot only exists for a coach you already have.
 *
 * Each half keeps its own page component; this owns the header, the switch and
 * the browse entry point, so none of them had to be rewritten to live here.
 */
export function GymCoaches() {
  const { t } = useTranslation()
  const [searchParams, setSearchParams] = useSearchParams()
  const [tab, setTab] = useState<Tab>(tabFrom(searchParams.get('tab')))
  // Set when the roster hands a coach over — the Sessions tab opens straight
  // on that coach instead of asking which one again.
  const [sessionCoach, setSessionCoach] = useState<CoachProfileResponse | null>(null)

  function selectTab(next: Tab) {
    setTab(next)
    // Kept in the URL so returning from a coach detail lands on the same half.
    setSearchParams(next === 'roster' ? {} : { tab: next }, { replace: true })
  }

  function manageSessions(coach: CoachProfileResponse) {
    setSessionCoach(coach)
    selectTab('sessions')
  }

  return (
    <div>
      <TopHeader title={t('nav.coaches')} subtitle={t('gym.coaches.subtitle')} showBack={false} />

      <div className="px-5 space-y-3">
        <Link
          to="/gym/browse-coaches"
          className="w-full h-11 rounded-pill bg-brand-fill text-on-fill text-sm font-semibold
                     flex items-center justify-center gap-2"
        >
          <Search className="w-4 h-4" /> {t('gym.coaches.browse')}
        </Link>

        <div className="flex bg-ink-100 rounded-pill p-1">
          {TABS.map(([key, labelKey]) => (
            <button
              key={key}
              onClick={() => selectTab(key)}
              className={`flex-1 h-11 rounded-pill text-sm font-semibold transition-colors ${
                tab === key ? 'bg-brand-fill text-on-fill' : 'text-ink-700'
              }`}
            >
              {t(labelKey)}
            </button>
          ))}
        </div>
      </div>

      {tab === 'roster' && <GymMyCoaches embedded onManageSessions={manageSessions} />}
      {tab === 'sessions' && <GymSessions embedded initialCoach={sessionCoach} />}
      {tab === 'hiring' && <GymPositions embedded />}
    </div>
  )
}
