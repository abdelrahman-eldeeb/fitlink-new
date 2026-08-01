import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { FLLogo } from '../../components/Logo'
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
        setError('No account found for this device. Sign up first.')
      } else {
        setError(err instanceof ApiError ? err.message : 'Could not log in.')
      }
    } finally {
      setGoogleSubmitting(false)
    }
  }

  return (
    <div className="app-shell">
      {/* Header with logo */}
      <div className="px-6 pt-12 pb-6 flex flex-col items-center text-center">
        <FLLogo size={56} className="mb-4" />
        <h1 className="text-2xl font-extrabold text-ink-900">Welcome back</h1>
        <p className="text-sm text-ink-500 mt-1">Log in to your FitLink account</p>
      </div>

      <div className="px-6 flex-1 space-y-4">
        {error && <ErrorBanner message={error} />}

        {/* Google quick-login */}
        <button
          onClick={handleGoogleLogin}
          disabled={googleSubmitting}
          className="w-full h-12 rounded-pill border-2 border-ink-300 bg-white text-sm font-semibold text-ink-700 flex items-center justify-center gap-2 hover:border-teal-500 hover:text-teal-600 transition-colors"
        >
          <svg width="18" height="18" viewBox="0 0 24 24" fill="none">
            <path d="M22.56 12.25c0-.78-.07-1.53-.2-2.25H12v4.26h5.92c-.26 1.37-1.04 2.53-2.21 3.31v2.77h3.57c2.08-1.92 3.28-4.74 3.28-8.09z" fill="#4285F4"/>
            <path d="M12 23c2.97 0 5.46-.98 7.28-2.66l-3.57-2.77c-.98.66-2.23 1.06-3.71 1.06-2.86 0-5.29-1.93-6.16-4.53H2.18v2.84C3.99 20.53 7.7 23 12 23z" fill="#34A853"/>
            <path d="M5.84 14.09c-.22-.66-.35-1.36-.35-2.09s.13-1.43.35-2.09V7.07H2.18C1.43 8.55 1 10.22 1 12s.43 3.45 1.18 4.93l2.85-2.22.81-.62z" fill="#FBBC05"/>
            <path d="M12 5.38c1.62 0 3.06.56 4.21 1.64l3.15-3.15C17.45 2.09 14.97 1 12 1 7.7 1 3.99 3.47 2.18 7.07l3.66 2.84c.87-2.6 3.3-4.53 6.16-4.53z" fill="#EA4335"/>
          </svg>
          {googleSubmitting ? 'Checking…' : 'Continue with Google'}
        </button>

        <div className="flex items-center gap-3">
          <div className="flex-1 h-px bg-ink-100" />
          <span className="text-xs font-medium text-ink-500">or</span>
          <div className="flex-1 h-px bg-ink-100" />
        </div>

        <form onSubmit={handlePasswordLogin} className="space-y-4">
          <TextField
            label="Email"
            type="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder="you@example.com"
          />
          <div>
            <PasswordField
              label="Password"
              required
              value={password}
              onChange={setPassword}
              /* Signing in with an existing password — no strength meter, and
                 no placeholder advertising the signup policy. */
              showStrength={false}
              placeholder="Your password"
            />
            <div className="flex justify-end mt-1.5">
              <Link to="/forgot-password" className="text-xs font-semibold text-teal-600">
                Forgot password?
              </Link>
            </div>
          </div>
          <Button type="submit" fullWidth disabled={submitting}>
            {submitting ? 'Logging in…' : 'Log In'}
          </Button>
        </form>

        <p className="text-sm text-ink-500 text-center pt-2">
          New here?{' '}
          <Link to="/welcome" className="text-teal-600 font-semibold">
            Create an account
          </Link>
        </p>
      </div>
    </div>
  )
}
