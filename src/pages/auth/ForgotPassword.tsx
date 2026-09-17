import { useState } from 'react'
import { Link } from 'react-router-dom'
import { Trans, useTranslation } from 'react-i18next'
import { FLLogo } from '../../components/Logo'
import { TextField } from '../../components/Fields'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { api } from '../../api/client'
import { ApiError } from '../../api/client'

export function ForgotPassword() {
  const { t } = useTranslation()
  const [email, setEmail] = useState('')
  const [sent, setSent] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      await api.post('/api/auth/forgot-password', { email })
    } catch (err) {
      // Only surface a real error if the server is completely unreachable.
      // Do NOT distinguish "no account found" from "email sent" — both
      // show the same success screen to prevent email enumeration.
      if (err instanceof ApiError && err.status >= 500) {
        setError(t('auth.forgot.serverError'))
        setSubmitting(false)
        return
      }
    }
    // Always show the sent screen regardless of whether an account exists.
    setSent(true)
    setSubmitting(false)
  }

  if (sent) {
    return (
      <div className="app-shell px-6 pt-12 flex flex-col items-center text-center">
        <FLLogo size={56} className="mb-6" />

        {/* Envelope illustration */}
        <div className="w-20 h-20 rounded-full bg-surface-tint-1 flex items-center justify-center mb-5">
          <svg width="40" height="40" viewBox="0 0 24 24" fill="none"
            stroke="var(--color-brand)" strokeWidth="1.6" strokeLinecap="round" strokeLinejoin="round">
            <path d="M4 4h16c1.1 0 2 .9 2 2v12c0 1.1-.9 2-2 2H4c-1.1 0-2-.9-2-2V6c0-1.1.9-2 2-2z" />
            <polyline points="22,6 12,13 2,6" />
          </svg>
        </div>

        <h1 className="text-xl font-bold text-ink-900">{t('auth.forgot.sentTitle')}</h1>
        {/* The address is interpolated into one sentence rather than spliced
            between two fragments — Arabic puts it elsewhere in the clause. */}
        <p className="text-sm text-ink-500 mt-2 max-w-xs leading-relaxed">
          <Trans
            i18nKey="auth.forgot.sentBody"
            values={{ email }}
            components={{ 1: <span className="font-medium text-ink-700 bidi-isolate" /> }}
          />
        </p>
        <p className="text-xs text-ink-400 mt-3 max-w-xs">
          {t('auth.forgot.sentHint')}
        </p>

        <div className="mt-8 w-full space-y-3">
          <Button
            fullWidth
            variant="outline"
            onClick={() => { setSent(false); setEmail('') }}
          >
            {t('auth.forgot.tryDifferent')}
          </Button>
          <Link to="/login">
            <Button fullWidth variant="ghost">{t('auth.backToLogin')}</Button>
          </Link>
        </div>
      </div>
    )
  }

  return (
    <div className="app-shell px-6 pt-12">
      <div className="flex flex-col items-center text-center mb-8">
        <FLLogo size={56} className="mb-4" />
        <h1 className="text-xl font-bold text-ink-900">{t('auth.forgot.title')}</h1>
        <p className="text-sm text-ink-500 mt-2 max-w-xs leading-relaxed">
          {t('auth.forgot.subtitle')}
        </p>
      </div>

      {error && <ErrorBanner message={error} />}

      <form onSubmit={handleSubmit} className="space-y-4">
        <TextField
          label={t('auth.field.emailAddress')}
          type="email"
          required
          value={email}
          onChange={(e) => setEmail(e.target.value)}
        />
        <Button type="submit" fullWidth loading={submitting}>
          {submitting ? t('auth.forgot.sending') : t('auth.forgot.submit')}
        </Button>
      </form>

      <p className="text-center text-sm text-ink-500 mt-6">
        <Trans
          i18nKey="auth.forgot.rememberPassword"
          components={{ 1: <Link to="/login" className="text-brand font-semibold" /> }}
        />
      </p>
    </div>
  )
}
