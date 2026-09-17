import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { FLLogo } from '../../components/Logo'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { api } from '../../api/client'
import { ApiError } from '../../api/client'

export function ResetPassword() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [params] = useSearchParams()
  const token = params.get('token') ?? ''

  const [newPassword, setNewPassword] = useState('')
  const [confirm, setConfirm] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [done, setDone] = useState(false)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (newPassword !== confirm) {
      setError(t('auth.reset.mismatch'))
      return
    }
    if (!token) {
      setError(t('auth.reset.missingToken'))
      return
    }
    setSubmitting(true)
    setError(null)
    try {
      await api.post('/api/auth/reset-password', { token, newPassword })
      setDone(true)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('auth.reset.failed'))
    } finally {
      setSubmitting(false)
    }
  }

  if (done) {
    return (
      <div className="app-shell px-6 pt-12">
        <div className="flex flex-col items-center text-center mb-8">
          <FLLogo size={56} className="mb-4" />
          <div className="w-14 h-14 rounded-full bg-surface-tint-1 flex items-center justify-center mb-4">
            <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="var(--color-brand)"
              strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M22 11.08V12a10 10 0 11-5.93-9.14" />
              <path d="M22 4L12 14.01l-3-3" />
            </svg>
          </div>
          <h1 className="text-xl font-bold text-ink-900">{t('auth.reset.doneTitle')}</h1>
          <p className="text-sm text-ink-500 mt-2">
            {t('auth.reset.doneBody')}
          </p>
        </div>
        <Button fullWidth onClick={() => navigate('/login', { replace: true })}>
          {t('auth.reset.loginWithNew')}
        </Button>
      </div>
    )
  }

  return (
    <div className="app-shell px-6 pt-12">
      <div className="flex flex-col items-center text-center mb-8">
        <FLLogo size={56} className="mb-4" />
        <h1 className="text-xl font-bold text-ink-900">{t('auth.reset.title')}</h1>
        <p className="text-sm text-ink-500 mt-2">
          {t('auth.reset.subtitle')}
        </p>
      </div>

      {error && <ErrorBanner message={error} />}

      {!token && (
        <ErrorBanner message={t('auth.reset.noToken')} />
      )}

      <form onSubmit={handleSubmit} className="space-y-4">
        <PasswordField
          label={t('auth.field.newPassword')}
          required
          value={newPassword}
          onChange={setNewPassword}
        />
        <PasswordField
          label={t('auth.field.confirmNewPassword')}
          required
          value={confirm}
          onChange={setConfirm}
        />
        <Button type="submit" fullWidth loading={submitting} disabled={!token}>
          {submitting ? t('auth.reset.updating') : t('auth.reset.submit')}
        </Button>
      </form>

      <p className="text-center text-sm text-ink-500 mt-5">
        <Link to="/login" className="text-brand font-semibold">{t('auth.backToLogin')}</Link>
      </p>
    </div>
  )
}
