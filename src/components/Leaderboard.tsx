import { useTranslation } from 'react-i18next'
import { Link } from 'react-router-dom'
import { ChevronRight, Medal, Trophy } from 'lucide-react'
import { CollapsibleSection } from './CollapsibleSection'
import { VenueImage } from './VenueImage'
import type { LeaderboardEntry } from '../api/leaderboards'
import { leaderboardProfilePath, podiumFor, type LeaderboardKind, type Podium } from '../lib/leaderboard'

/* Medal tints are decoration on an icon, never behind text, so one value
   serves light and dark mode alike. */
const MEDAL: Record<Podium, string> = {
  gold: 'var(--color-rating)',
  silver: '#9CA3AF',
  bronze: '#B87333',
}

/**
 * An Explore leaderboard, collapsed until the client opens it (owner decision
 * 2026-09-26: a dropdown for whoever wants to look). Renders nothing when
 * there are no entries — no empty board, no "coming soon".
 */
export function Leaderboard({ kind, entries }: { kind: LeaderboardKind; entries: LeaderboardEntry[] }) {
  const { t } = useTranslation()
  if (entries.length === 0) return null

  return (
    <CollapsibleSection
      title={t(kind === 'coaches' ? 'client.explore.leaderboard.topCoaches' : 'client.explore.leaderboard.topGyms')}
      icon={<Trophy className="w-4 h-4 text-brand" aria-hidden="true" />}
    >
      <ol className="-mx-1 pt-1">
        {entries.map(e => {
          const podium = podiumFor(e.rank)
          return (
            <li key={e.id}>
              <Link
                to={leaderboardProfilePath(kind, e.id)}
                className="flex items-center gap-3 px-1 py-2.5 rounded-xl active:bg-ink-100"
              >
                <span className="w-7 shrink-0 flex justify-center text-sm font-bold text-ink-700 tabular-nums">
                  {podium ? (
                    <>
                      <Medal className="w-5 h-5" style={{ color: MEDAL[podium] }} aria-hidden="true" />
                      <span className="sr-only">{t('client.explore.leaderboard.rank', { rank: e.rank })}</span>
                    </>
                  ) : (
                    t('client.explore.leaderboard.rank', { rank: e.rank })
                  )}
                </span>
                <VenueImage
                  name={e.name}
                  image={e.image}
                  aspect="1/1"
                  rounded="rounded-full"
                  className="w-10 shrink-0 [&>div:last-child]:hidden [&_span]:text-base"
                />
                <span className={`flex-1 min-w-0 truncate text-sm text-ink-900 ${podium ? 'font-semibold' : 'font-medium'}`}>
                  {e.name}
                </span>
                <ChevronRight className="w-4 h-4 shrink-0 text-ink-500 rtl:rotate-180" aria-hidden="true" />
              </Link>
            </li>
          )
        })}
      </ol>
    </CollapsibleSection>
  )
}
