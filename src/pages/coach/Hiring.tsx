import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { CoachJobBoard } from './JobBoard'
import { CoachInvitations } from './Invitations'

type Tab = 'jobs' | 'invites'

/**
 * Open positions and gym invitations, together.
 *
 * They were two bottom-nav entries, which is a lot of permanent real estate for
 * two halves of the same question — where might I work next? Merging them frees
 * a slot for Clients, which coaches reach far more often.
 *
 * Both halves keep their own page components; this only owns the header and the
 * switch, so neither has to be rewritten to live here.
 */
export function CoachHiring() {
  const { t } = useTranslation()
  const [searchParams, setSearchParams] = useSearchParams()
  const [tab, setTab] = useState<Tab>(searchParams.get('tab') === 'invites' ? 'invites' : 'jobs')

  function selectTab(next: Tab) {
    setTab(next)
    // Kept in the URL so returning from a position detail lands on the same
    // half the coach left from.
    setSearchParams(next === 'invites' ? { tab: 'invites' } : {}, { replace: true })
  }

  return (
    <div>
      <TopHeader title={t('nav.hiring')} subtitle={t('coach.hiring.subtitle')} showBack={false} />

      <div className="px-5">
        <div className="flex bg-ink-100 rounded-pill p-1">
          {([['jobs', 'coach.hiring.tab.jobs'], ['invites', 'coach.hiring.tab.invites']] as const).map(([key, labelKey]) => (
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

      {tab === 'jobs' ? <CoachJobBoard embedded /> : <CoachInvitations embedded />}
    </div>
  )
}
