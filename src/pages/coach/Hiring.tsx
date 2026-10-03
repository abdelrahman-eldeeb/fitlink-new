import { useTranslation } from 'react-i18next'
import { useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { CoachJobBoard } from './JobBoard'
import { CoachInvitations } from './Invitations'
import { StatusTabs } from '../../components/CoachUI'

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
  // Read from the URL on every render, not copied into state once: the
  // invitations' empty state links to /coach/hiring, which must land on the
  // positions half even though this screen is already mounted.
  const tab: Tab = searchParams.get('tab') === 'invites' ? 'invites' : 'jobs'

  function selectTab(next: Tab) {
    // Kept in the URL so returning from a position detail lands on the same
    // half the coach left from.
    setSearchParams(next === 'invites' ? { tab: 'invites' } : {}, { replace: true })
  }

  return (
    <div>
      <TopHeader title={t('nav.hiring')} subtitle={t('coach.hiring.subtitle')} showBack={false} />

      <div className="px-5 mb-4">
        <StatusTabs<Tab> value={tab} onChange={selectTab} options={[
          { value: 'jobs', label: t('coach.hiring.tab.jobs') },
          { value: 'invites', label: t('coach.hiring.tab.invites') },
        ]} />
      </div>

      {tab === 'jobs' ? <CoachJobBoard embedded /> : <CoachInvitations embedded />}
    </div>
  )
}
