import { useCallback, useEffect, useState } from 'react'
import { CalendarClock, Check, Clock } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Badge, statusTone } from './Badge'
import { Button } from './Button'
import { Spinner } from './Spinner'
import { useFormat } from '../lib/format'
import { authApi } from '../api/auth'
import { ApiError } from '../api/client'
import type { AppealResponse } from '../types'

/** Mirrors AppealDtos.MAX_APPEAL_LENGTH on the backend. */
export const MAX_APPEAL_LENGTH = 1000

const LONG_DATE: Intl.DateTimeFormatOptions = { year: 'numeric', month: 'long', day: 'numeric' }

/**
 * Why the account is suspended, since when and until when — the top of every
 * suspended screen (client, coach, gym). Renders nothing with nothing to say.
 */
export function SuspensionReasonCard({ reason, since, until }: {
  reason: string | null
  since: string | null
  until: string | null
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  if (!reason && !since && !until) return null
  return (
    <div className="w-full max-w-sm bg-red-50 border border-red-100 rounded-2xl px-4 py-3 mb-4 text-start">
      {reason && (
        <>
          <p className="text-xs font-semibold text-red-700 uppercase mb-1">{t('auth.suspended.reason')}</p>
          <p className="text-sm text-red-700 whitespace-pre-line">{reason}</p>
        </>
      )}
      {since && (
        <p className={`text-xs text-red-600 flex items-center gap-1 ${reason ? 'mt-2' : ''}`}>
          <CalendarClock className="w-3.5 h-3.5" />
          {t('auth.suspended.since', { date: fmt.date(since, LONG_DATE) })}
        </p>
      )}
      {until && (
        <p className={`text-xs text-red-600 flex items-center gap-1 ${reason || since ? 'mt-1' : ''}`}>
          <Clock className="w-3.5 h-3.5" />
          {t('auth.suspended.liftsOn', { date: fmt.date(until, LONG_DATE) })}
        </p>
      )}
    </div>
  )
}

function AppealStatusBadge({ status }: { status: AppealResponse['status'] }) {
  const { t } = useTranslation()
  return <Badge tone={statusTone(status)}>{t(`auth.suspended.appealStatus.${status}`)}</Badge>
}

/**
 * Appealing the suspension (owner decision 2026-09-20): the latest appeal with
 * its status and admin's reply, the form while none is open, and the earlier
 * ones. The same for a suspended client, coach and gym — its only calls are
 * the two the server's suspended allowlist gives every one of them.
 *
 * <p>One appeal per suspension (owner decision 2026-09-20): the form is gone
 * once this suspension has been appealed, whatever admin decided. Appeals
 * older than {@code suspendedAt} belong to an earlier suspension; with no
 * suspendedAt (suspensions from before it was recorded) any appeal counts.
 */
export function SuspensionAppeal({ suspendedAt }: { suspendedAt?: string | null }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const [appeals, setAppeals] = useState<AppealResponse[] | null>(null)
  const [loadFailed, setLoadFailed] = useState(false)
  const [text, setText] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const load = useCallback(() => {
    setLoadFailed(false)
    authApi.suspensionAppeals()
      .then(setAppeals)
      .catch(() => setLoadFailed(true))
  }, [])

  useEffect(() => { load() }, [load])

  async function submit(e: React.FormEvent) {
    e.preventDefault()
    const trimmed = text.trim()
    if (!trimmed) return
    setSubmitting(true)
    setError(null)
    try {
      const created = await authApi.submitSuspensionAppeal(trimmed)
      setAppeals(prev => [created, ...(prev ?? [])])
      setText('')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('auth.suspended.appealFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  if (loadFailed) {
    return (
      <div className="w-full max-w-sm mb-6 bg-amber-50 border border-amber-100 rounded-2xl px-4 py-3 text-sm text-amber-800" role="alert">
        <p>{t('auth.suspended.appealsFailed')}</p>
        <Button variant="outline" className="mt-3 h-10 px-5" onClick={load}>{t('common.tryAgain')}</Button>
      </div>
    )
  }
  if (!appeals) {
    return <div className="flex justify-center py-2 mb-6" role="status"><Spinner /></div>
  }

  const [latest, ...earlier] = appeals
  const open = latest?.status === 'PENDING'
  const appealedThisSuspension = appeals.some(a => !suspendedAt || a.submittedAt >= suspendedAt)
  const tooLong = text.length > MAX_APPEAL_LENGTH

  return (
    <section className="w-full max-w-sm mb-6 text-start" aria-labelledby="suspension-appeal-title">
      <h2 id="suspension-appeal-title" className="text-sm font-semibold text-ink-900 mb-2">
        {t('auth.suspended.appealTitle')}
      </h2>

      {latest && (
        <div className={`rounded-2xl px-4 py-4 mb-3 border ${open ? 'bg-amber-50 border-amber-100' : 'bg-ink-50 border-ink-100'}`}>
          <div className="flex items-center justify-between gap-2 mb-2">
            <p className="text-sm font-semibold text-ink-900">
              {open ? t('auth.suspended.yourAppeal') : t('auth.suspended.previousAppeal')}
            </p>
            <AppealStatusBadge status={latest.status} />
          </div>
          <p className="text-sm text-ink-700 whitespace-pre-line break-words">"{latest.text}"</p>
          <p className="text-xs text-ink-500 mt-2">
            {open
              ? t('auth.suspended.submittedAwaiting', { date: fmt.date(latest.submittedAt) })
              : t('auth.suspended.submittedOn', { date: fmt.date(latest.submittedAt) })}
          </p>
          {latest.adminNotes && (
            <p className="text-sm text-ink-900 mt-2 whitespace-pre-line break-words">
              {t('auth.suspended.adminResponse', { notes: latest.adminNotes })}
            </p>
          )}
          {latest.status === 'REJECTED' && appealedThisSuspension && (
            <p className="text-xs text-ink-500 mt-2">{t('auth.suspended.appealDecided')}</p>
          )}
        </div>
      )}

      {!open && !appealedThisSuspension && (
        <form onSubmit={submit} className="space-y-2">
          {!latest && <p className="text-xs text-ink-500">{t('auth.suspended.appealHint')}</p>}
          {error && (
            <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3" role="alert">
              {error}
            </div>
          )}
          <label htmlFor="suspension-appeal-text" className="sr-only">{t('auth.suspended.appealTitle')}</label>
          <textarea
            id="suspension-appeal-text"
            value={text}
            onChange={e => setText(e.target.value)}
            placeholder={t('auth.suspended.appealPlaceholder')}
            rows={4}
            aria-invalid={tooLong}
            className="w-full px-4 py-3 rounded-2xl border border-ink-200 text-sm outline-none
                       focus:border-border-brand resize-none bg-surface text-ink-900"
          />
          <p className={`text-xs text-end ${tooLong ? 'text-red-700' : 'text-ink-500'}`}>
            {t('auth.suspended.charCount', { count: text.length, max: MAX_APPEAL_LENGTH })}
          </p>
          <Button type="submit" fullWidth loading={submitting} disabled={!text.trim() || tooLong}>
            {submitting ? t('common.submitting') : (
              <span className="inline-flex items-center justify-center gap-1.5">
                <Check className="w-4 h-4" /> {t('auth.suspended.submitAppeal')}
              </span>
            )}
          </Button>
        </form>
      )}

      {earlier.length > 0 && (
        <details className="mt-4">
          <summary className="text-xs font-semibold text-ink-700 cursor-pointer">
            {t('auth.suspended.earlierAppeals', { count: earlier.length })}
          </summary>
          <ul className="mt-2 space-y-2">
            {earlier.map(a => (
              <li key={a.id} className="rounded-xl border border-ink-100 px-3 py-2">
                <div className="flex items-center justify-between gap-2">
                  <span className="text-xs text-ink-500">{fmt.date(a.submittedAt)}</span>
                  <AppealStatusBadge status={a.status} />
                </div>
                <p className="text-xs text-ink-700 mt-1 whitespace-pre-line break-words">"{a.text}"</p>
                {a.adminNotes && (
                  <p className="text-xs text-ink-900 mt-1 whitespace-pre-line break-words">
                    {t('auth.suspended.adminResponse', { notes: a.adminNotes })}
                  </p>
                )}
              </li>
            ))}
          </ul>
        </details>
      )}
    </section>
  )
}
