import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { EmptyState } from '../../components/EmptyState'
import { SkeletonStats } from '../../components/Skeleton'
import { ErrorBanner } from '../../components/Spinner'
import { Users } from 'lucide-react'
import { useAuth } from '../../context/AuthContext'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import type { GymAttendanceChurnResponse, ReportPeriod } from '../../types'

const PERIODS: { value: ReportPeriod; labelKey: string }[] = [
  { value: 'WEEK', labelKey: 'period.WEEK' },
  { value: 'MONTH', labelKey: 'period.MONTH' },
  { value: 'YEAR', labelKey: 'period.YEAR' },
  { value: 'ALL', labelKey: 'period.ALL' },
]

/**
 * One plain-English figure: a count, a sentence saying what it counts, and the
 * percentage underneath as support rather than as the headline.
 *
 * This replaced four tiles reading "Class attendance rate / Retention rate /
 * Churn rate / Memberships expired". Two of those were the same fact — churn
 * is defined as 100 minus retention, so the screen always showed a number and
 * its own opposite — and none of them said what was being divided by what.
 * "0 of 2 members renewed" needs no definition; "100% churn rate" does.
 */
function StatLine({
  count, of, sentence, footnote,
}: {
  count: number
  of: number
  sentence: string
  footnote?: string
}) {
  const { t } = useTranslation()
  return (
    <Card className="py-4">
      <p className="text-2xl font-bold text-ink-900">
        {count} <span className="text-ink-400 font-semibold">{t('gym.attendance.of')}</span> {of}
      </p>
      <p className="text-sm text-ink-700 mt-0.5">{sentence}</p>
      {footnote && <p className="text-xs text-ink-500 mt-1">{footnote}</p>}
    </Card>
  )
}

/** Shown instead of a figure when there is nothing to divide — a rate over an
 *  empty set reads as 0% or 100% and means neither. */
function NothingYet({ text }: { text: string }) {
  return (
    <Card className="py-4">
      <p className="text-sm text-ink-500">{text}</p>
    </Card>
  )
}

/** US-30b — class turnout, most popular classes, and membership renewals. */
export function GymAttendance() {
  const { t } = useTranslation()
  const { profileId } = useAuth()
  const [period, setPeriod] = useState<ReportPeriod>('MONTH')
  const [data, setData] = useState<GymAttendanceChurnResponse | null>(null)
  const [loading, setLoading] = useState(true)
  const [loadError, setLoadError] = useState<string | null>(null)
  const [reloadKey, setReloadKey] = useState(0)

  useEffect(() => {
    if (!profileId) return
    setLoading(true)
    setLoadError(null)
    gymsApi.getAttendanceChurn(profileId, period).then(setData)
      .catch(err => setLoadError(err instanceof ApiError ? err.message : t('gym.attendance.loadFailed')))
      .finally(() => setLoading(false))
  }, [profileId, period, reloadKey])

  return (
    <div>
      <TopHeader title={t('gym.attendance.title')} subtitle={t('gym.attendance.subtitle')} />
      {loadError && <ErrorBanner message={loadError} onRetry={() => { setLoadError(null); setReloadKey(k => k + 1) }} />}
      <div className="px-5 space-y-4 pb-8">

        <div className="flex gap-2">
          {PERIODS.map(p => (
            <button key={p.value} onClick={() => setPeriod(p.value)}
              className={`flex-1 h-11 rounded-pill text-xs font-medium border ${
                period === p.value ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-200 text-ink-600'
              }`}>
              {t(p.labelKey)}
            </button>
          ))}
        </div>

        {loading || !data ? <SkeletonStats tiles={4} /> : (
          <>
            <section>
              <h2 className="text-[17px] font-bold text-ink-900 mb-2">{t('gym.home.classAttendance')}</h2>
              {data.classPlacesBooked === 0 ? (
                <NothingYet text={t('gym.attendance.noClasses')} />
              ) : (
                <StatLine
                  count={data.classPlacesAttended}
                  of={data.classPlacesBooked}
                  sentence={t('gym.attendance.turnoutSentence')}
                  footnote={t('gym.attendance.turnoutFootnote', { percent: data.classAttendanceRatePercent })
                    + (data.classPlacesBooked - data.classPlacesAttended > 0
                      ? ` · ${t('gym.attendance.noShows', { count: data.classPlacesBooked - data.classPlacesAttended })}`
                      : '')}
                />
              )}
            </section>

            <section>
              <p className="font-bold text-ink-900 mb-2">{t('gym.attendance.popularClasses')}</p>
              {data.mostPopularClasses.length === 0 ? (
                <EmptyState icon={<Users className="w-6 h-6 text-brand" />}
                  title={t('gym.attendance.noRegistrations')}
                  description={t('gym.attendance.noRegistrationsHint')}
                  action={{ label: t('gym.attendance.scheduleClass'), to: '/gym/classes' }} />
              ) : (
                <div className="space-y-2">
                  {data.mostPopularClasses.map((c, i) => (
                    <Card key={c.className} className="flex justify-between items-center">
                      <p className="font-medium text-ink-900">
                        <span className="text-ink-400 me-2">#{i + 1}</span>{c.className}
                      </p>
                      <span className="text-sm text-brand font-semibold">{t('gym.home.signups', { count: c.registrationCount })}</span>
                    </Card>
                  ))}
                </div>
              )}
            </section>

            {/* Retention moved here from the Home summary (owner, 2026-10-03):
                memberships that ended in the period, and how many renewed. */}
            <section>
              <h2 className="text-[17px] font-bold text-ink-900 mb-2">{t('gym.home.retention')}</h2>
              {data.membershipsExpiredInPeriod === 0 ? (
                <NothingYet text={t('gym.attendance.noMemberships')} />
              ) : (
                <StatLine
                  count={data.membershipsRenewedInPeriod}
                  of={data.membershipsExpiredInPeriod}
                  sentence={t('gym.attendance.renewSentence')}
                  footnote={t('gym.attendance.retentionFootnote', { percent: data.retentionRatePercent })
                    + ` · ${t('gym.attendance.didntReturn', { count: data.membershipsExpiredInPeriod - data.membershipsRenewedInPeriod })}`}
                />
              )}
            </section>
          </>
        )}
      </div>
    </div>
  )
}
