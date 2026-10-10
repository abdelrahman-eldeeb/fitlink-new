import { useTranslation } from 'react-i18next'
import { Activity } from 'lucide-react'
import { useFormat } from '../lib/format'
import { sleepParts, strain, whole } from '../lib/myHealth'
import { ActivityRow, HeroNumber, MetricStrip } from './CoachUI'
import { Badge } from './Badge'
import type { HealthSnapshot } from '../types'

/**
 * The numbers, for the client and their coach alike: recovery first, then
 * what it rests on (HRV, resting heart rate), sleep, the day's strain, the
 * last workout, and when FitLink last heard from WHOOP.
 */
export function HealthMetrics({ snapshot: s, lastSyncedAt, bare = false }: {
  snapshot: HealthSnapshot
  lastSyncedAt?: string
  /** Inside another container (the coach's collapsible): no card of its own. */
  bare?: boolean
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const dash = '–'
  const sleep = s.sleepDurationMs != null ? sleepParts(s.sleepDurationMs) : null
  const w = s.lastWorkout
  return (
    <div className={bare ? '' : 'mt-5 rounded-panel bg-surface shadow-card p-5'}>
      <HeroNumber label={t('client.myHealth.recovery')}
        value={s.recoveryScore != null ? whole(s.recoveryScore) : dash} unit={s.recoveryScore != null ? '%' : undefined}
        note={s.recoveryFor ? t('client.myHealth.forDay', { date: fmt.date(s.recoveryFor, { weekday: 'short', day: 'numeric', month: 'short' }) }) : null} />
      <MetricStrip size="m" className="mt-4 pt-4 border-t border-ink-100" items={[
        { label: t('client.myHealth.hrv'), value: s.hrvRmssdMs != null ? <Unit value={whole(s.hrvRmssdMs)} unit={t('client.myHealth.msUnit')} /> : dash },
        { label: t('client.myHealth.restingHr'), value: s.restingHeartRate != null ? <Unit value={whole(s.restingHeartRate)} unit={t('client.myHealth.bpmUnit')} /> : dash },
        { label: t(s.strainDayOngoing ? 'client.myHealth.strainToday' : 'client.myHealth.strain'),
          value: s.dayStrain != null ? strain(s.dayStrain) : dash },
      ]} />
      <MetricStrip size="m" className="mt-4 pt-4 border-t border-ink-100" items={[
        { label: t('client.myHealth.sleep'), value: sleep ? t('client.myHealth.hm', sleep) : dash },
        { label: t('client.myHealth.sleepPerformance'),
          value: s.sleepPerformancePercent != null ? `${whole(s.sleepPerformancePercent)}%` : dash },
      ]} />
      {w && (
        <div className="mt-3 pt-1 border-t border-ink-100">
          <ActivityRow icon={<Activity className="w-4 h-4" />}
            title={<span dir="auto">{w.sportName ? capitalise(w.sportName) : t('client.myHealth.workout')}</span>}
            caption={[
              w.startedAt && fmt.date(w.startedAt, { weekday: 'short', day: 'numeric', month: 'short' }),
              w.durationSeconds != null && t('client.myHealth.minutes', { value: Math.round(w.durationSeconds / 60) }),
            ].filter(Boolean).join(' · ')}
            value={w.strain != null ? strain(w.strain) : undefined} />
        </div>
      )}
      <p className="text-[11px] text-ink-500 mt-3 flex items-center gap-1.5 flex-wrap">
        <span>{lastSyncedAt
          ? t('client.myHealth.lastUpdated', { date: fmt.date(lastSyncedAt, { day: 'numeric', month: 'short' }), time: fmt.time(lastSyncedAt, { hour: 'numeric', minute: '2-digit' }) })
          : t('client.myHealth.notSyncedYet')}</span>
        <span aria-hidden>·</span>
        <span>{t('client.myHealth.source')}</span>
        {s.stale && <Badge tone="amber">{t('client.myHealth.notRecent')}</Badge>}
      </p>
    </div>
  )
}

/** A figure with its unit set small, so three fit side by side at 375px. */
function Unit({ value, unit }: { value: string; unit: string }) {
  return <>{value}<span className="text-caption text-ink-500 font-normal ms-1">{unit}</span></>
}

function capitalise(s: string) {
  return s.charAt(0).toUpperCase() + s.slice(1)
}
