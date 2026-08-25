import { useEffect, useState } from 'react'
import { Ban, Mail, Check, Clock } from 'lucide-react'
import { useTranslation } from 'react-i18next'
import { Button } from '../../components/Button'
import { StatusBadge } from '../../components/Badge'
import { useAuth } from '../../context/AuthContext'
import { useFormat } from '../../lib/format'
import { appealsApi } from '../../api/admin'
import { ApiError } from '../../api/client'
import type { AppealResponse } from '../../types'

const SUPPORT_EMAIL = 'abdelrahmaneldeeb19@gmail.com'

export function AccountSuspended() {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { user } = useAuth()
  const [appeal, setAppeal] = useState<AppealResponse | null>(null)
  const [reason, setReason] = useState('')
  const [submitting, setSubmitting] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [loading, setLoading] = useState(true)

  useEffect(() => {
    if (!user) { setLoading(false); return }
    appealsApi.getLatest(user.id)
      .then(setAppeal)
      .catch(() => setAppeal(null))
      .finally(() => setLoading(false))
  }, [user])

  async function handleSubmitAppeal(e: React.FormEvent) {
    e.preventDefault()
    if (!user || !reason.trim()) return
    setSubmitting(true)
    setError(null)
    try {
      const created = await appealsApi.submit(user.id, reason.trim())
      setAppeal(created)
      setReason('')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('auth.suspended.appealFailed'))
    } finally {
      setSubmitting(false)
    }
  }

  const isTemporary = !!user?.suspendedUntil
  const canAppeal = !appeal || appeal.status !== 'PENDING'

  return (
    <div className="app-shell flex flex-col items-center justify-center text-center px-8 overflow-y-auto py-10">
      <div className="w-20 h-20 rounded-full bg-red-50 flex items-center justify-center mb-6 flex-shrink-0">
        <Ban className="w-10 h-10 text-red-600" />
      </div>
      {/* Two whole sentences rather than one with a swapped adjective: the
          suspended/disabled distinction lands on a different word in Arabic. */}
      <h1 className="text-2xl font-extrabold text-ink-900 mb-3">
        {isTemporary ? t('auth.suspended.titleTemporary') : t('auth.suspended.titlePermanent')}
      </h1>

      {user?.suspensionReason && (
        <div className="w-full max-w-sm bg-red-50 border border-red-100 rounded-2xl px-4 py-3 mb-4 text-start">
          <p className="text-xs font-semibold text-red-700 uppercase mb-1">{t('auth.suspended.reason')}</p>
          <p className="text-sm text-red-700">{user.suspensionReason}</p>
          {isTemporary && user.suspendedUntil && (
            <p className="text-xs text-red-600 mt-2 inline-flex items-center gap-1">
              <Clock className="w-3.5 h-3.5" />
              {t('auth.suspended.liftsOn', {
                date: fmt.date(user.suspendedUntil, { year: 'numeric', month: 'long', day: 'numeric' }),
              })}
            </p>
          )}
        </div>
      )}

      <p className="text-sm text-ink-500 leading-relaxed mb-6 max-w-sm">
        {t('auth.suspended.mistakeHint')}
      </p>

      {!loading && user && (
        <div className="w-full max-w-sm mb-6">
          {appeal && appeal.status === 'PENDING' ? (
            <div className="bg-amber-50 border border-amber-100 rounded-2xl px-4 py-4 text-start">
              <div className="flex items-center justify-between mb-2">
                <p className="text-sm font-semibold text-ink-900">{t('auth.suspended.yourAppeal')}</p>
                <StatusBadge status={appeal.status} />
              </div>
              <p className="text-sm text-ink-700">"{appeal.reason}"</p>
              <p className="text-xs text-ink-400 mt-2">
                {t('auth.suspended.submittedAwaiting', { date: fmt.date(appeal.submittedAt) })}
              </p>
            </div>
          ) : appeal && appeal.status === 'REJECTED' ? (
            <div className="bg-ink-50 border border-ink-100 rounded-2xl px-4 py-4 text-start mb-3">
              <div className="flex items-center justify-between mb-2">
                <p className="text-sm font-semibold text-ink-900">{t('auth.suspended.previousAppeal')}</p>
                <StatusBadge status={appeal.status} />
              </div>
              <p className="text-sm text-ink-700">"{appeal.reason}"</p>
              {appeal.adminNotes && (
                <p className="text-xs text-ink-500 mt-2">{t('auth.suspended.adminResponse', { notes: appeal.adminNotes })}</p>
              )}
            </div>
          ) : null}

          {canAppeal && (
            <form onSubmit={handleSubmitAppeal} className="text-start space-y-2">
              {error && (
                <div className="bg-red-50 border border-red-100 text-red-700 text-xs rounded-xl px-4 py-3">
                  {error}
                </div>
              )}
              <textarea
                value={reason}
                onChange={e => setReason(e.target.value)}
                placeholder={t('auth.suspended.appealPlaceholder')}
                rows={4}
                className="w-full px-4 py-3 rounded-2xl border border-ink-200 text-sm outline-none
                           focus:border-border-brand resize-none"
              />
              <Button type="submit" fullWidth loading={submitting} disabled={!reason.trim()}>
                {submitting ? t('common.submitting') : (
                  <span className="inline-flex items-center justify-center gap-1.5">
                    <Check className="w-4 h-4" /> {t('auth.suspended.submitAppeal')}
                  </span>
                )}
              </Button>
            </form>
          )}
        </div>
      )}

      <a
        href={`mailto:${SUPPORT_EMAIL}`}
        className="w-full max-w-sm h-12 rounded-pill bg-brand-fill text-on-fill text-sm font-semibold
                   flex items-center justify-center gap-2 flex-shrink-0"
      >
        <Mail className="w-4 h-4" /> {SUPPORT_EMAIL}
      </a>
    </div>
  )
}
