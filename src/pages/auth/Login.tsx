import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { TextField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { authApi } from '../../api/auth'
import { ApiError } from '../../api/client'
import type { UserRole } from '../../types'

const ROLE_HOME: Record<UserRole, string> = {
  CLIENT: '/client/home',
  COACH: '/coach/home',
  GYM_MANAGER: '/gym/home',
  ADMIN: '/admin/dashboard',
}

export function Login() {
  const navigate = useNavigate()
  const { googleId, completeSession } = useAuth()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [googleSubmitting, setGoogleSubmitting] = useState(false)

  async function handlePasswordLogin(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      const user = await authApi.loginWithPassword({ email, password })
      await completeSession(user)
      navigate(ROLE_HOME[user.role], { replace: true })
    } catch (err) {
      // Backend deliberately returns the same message for "no such email"
      // and "wrong password" - don't try to be more specific than that.
      setError(err instanceof ApiError ? err.message : 'Could not log in.')
    } finally {
      setSubmitting(false)
    }
  }

  async function handleGoogleLogin() {
    if (!googleId) return
    setGoogleSubmitting(true)
    setError(null)
    try {
      const user = await authApi.login({ googleId })
      await completeSession(user)
      navigate(ROLE_HOME[user.role], { replace: true })
    } catch (err) {
      if (err instanceof ApiError && err.status === 404) {
        setError('No account found for this Google identity on this device. Sign up first.')
      } else {
        setError(err instanceof ApiError ? err.message : 'Could not log in.')
      }
    } finally {
      setGoogleSubmitting(false)
    }
  }

  return (
    <div className="app-shell">
      <TopHeader title="Log In" />
      <div className="px-5 flex-1">
        {error && <ErrorBanner message={error} />}

        <Button
          fullWidth
          variant="outline"
          className="mt-2"
          disabled={googleSubmitting}
          onClick={handleGoogleLogin}
        >
          {googleSubmitting ? 'Checking…' : 'Continue with Google'}
        </Button>

        <div className="flex items-center gap-3 my-5">
          <div className="flex-1 h-px bg-ink-100" />
          <span className="text-xs text-ink-500">or</span>
          <div className="flex-1 h-px bg-ink-100" />
        </div>

        <form onSubmit={handlePasswordLogin} className="space-y-4">
          <TextField label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} placeholder="you@example.com" />
          <PasswordField label="Password" required value={password} onChange={setPassword} />
          <Button type="submit" fullWidth disabled={submitting}>
            {submitting ? 'Logging in…' : 'Log In'}
          </Button>
        </form>

        <p className="text-sm text-ink-500 text-center mt-6">
          New here?{' '}
          <Link to="/welcome" className="text-teal-700 font-semibold">
            Create an account
          </Link>
        </p>
      </div>
    </div>
  )
}
