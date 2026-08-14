import { useState } from 'react'
import { Link, useNavigate, useSearchParams } from 'react-router-dom'
import { FLLogo } from '../../components/Logo'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { api } from '../../api/client'
import { ApiError } from '../../api/client'

export function ResetPassword() {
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
      setError('Passwords do not match.')
      return
    }
    if (!token) {
      setError('Missing reset token. Use the link from the reset email.')
      return
    }
    setSubmitting(true)
    setError(null)
    try {
      await api.post('/api/auth/reset-password', { token, newPassword })
      setDone(true)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not reset password.')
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
            <svg width="28" height="28" viewBox="0 0 24 24" fill="none" stroke="#00C4CC"
              strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
              <path d="M22 11.08V12a10 10 0 11-5.93-9.14" />
              <path d="M22 4L12 14.01l-3-3" />
            </svg>
          </div>
          <h1 className="text-xl font-bold text-ink-900">Password updated</h1>
          <p className="text-sm text-ink-500 mt-2">
            Your password has been changed successfully.
          </p>
        </div>
        <Button fullWidth onClick={() => navigate('/login', { replace: true })}>
          Log in with new password
        </Button>
      </div>
    )
  }

  return (
    <div className="app-shell px-6 pt-12">
      <div className="flex flex-col items-center text-center mb-8">
        <FLLogo size={56} className="mb-4" />
        <h1 className="text-xl font-bold text-ink-900">Set new password</h1>
        <p className="text-sm text-ink-500 mt-2">
          Choose a strong password for your account.
        </p>
      </div>

      {error && <ErrorBanner message={error} />}

      {!token && (
        <ErrorBanner message="No reset token found. Please use the link from your reset email." />
      )}

      <form onSubmit={handleSubmit} className="space-y-4">
        <PasswordField
          label="New password"
          required
          value={newPassword}
          onChange={setNewPassword}
        />
        <PasswordField
          label="Confirm new password"
          required
          value={confirm}
          onChange={setConfirm}
        />
        <Button type="submit" fullWidth loading={submitting} disabled={!token}>
          {submitting ? 'Updating…' : 'Update password'}
        </Button>
      </form>

      <p className="text-center text-sm text-ink-500 mt-5">
        <Link to="/login" className="text-brand font-semibold">Back to login</Link>
      </p>
    </div>
  )
}
