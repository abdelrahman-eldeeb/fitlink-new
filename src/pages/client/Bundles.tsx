import { Link, useLocation, useNavigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { MessageSquare } from 'lucide-react'
import { TopHeader } from '../../components/TopHeader'
import { Segmented } from '../../components/Segmented'
import { ChevronRightIcon } from '../../components/Icons'
import { ClientMyPackages } from './MyPackages'
import { ClientMyMemberships } from './MyMemberships'

type Tab = 'packages' | 'memberships'

/**
 * My bundles: My Packages and My Memberships as two tabs of one screen. The
 * tab is the path itself (/client/packages, /client/memberships), so every
 * existing link — the package checkout, the messages inbox — still opens the
 * right tab, and Back/refresh keep it. Switching tabs replaces the entry
 * rather than stacking one per tap.
 *
 * Messages live on the Packages tab: every conversation belongs to a package
 * (phase_bv), and each live package card already has its own message button;
 * the row here opens the whole inbox.
 */
export function ClientBundles() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { pathname } = useLocation()
  const tab: Tab = pathname.endsWith('/memberships') ? 'memberships' : 'packages'

  return (
    <div>
      <TopHeader title={t('client.profile.bundles.title')} />
      <div className="px-5 pb-4">
        <Segmented value={tab} onChange={v => navigate(`/client/${v}`, { replace: true })}
          options={[
            { value: 'packages', label: t('client.profile.myPackages.title') },
            { value: 'memberships', label: t('client.profile.myMemberships.title') },
          ]} />
        {tab === 'packages' && (
          <Link to="/client/messages"
            className="mt-3 flex items-center gap-3 rounded-2xl bg-surface-tint-1 px-4 py-3 active:opacity-70">
            <span className="w-9 h-9 shrink-0 rounded-xl bg-surface flex items-center justify-center">
              <MessageSquare className="w-5 h-5 text-brand" aria-hidden />
            </span>
            <span className="flex-1 min-w-0">
              <span className="block text-sm font-semibold text-ink-900">{t('messages.title')}</span>
              <span className="block text-xs text-ink-500">{t('messages.menuSubtitleClient')}</span>
            </span>
            <ChevronRightIcon />
          </Link>
        )}
      </div>
      {tab === 'packages' ? <ClientMyPackages embedded /> : <ClientMyMemberships embedded />}
    </div>
  )
}
