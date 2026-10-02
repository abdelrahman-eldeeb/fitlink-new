import { useState } from 'react'
import { Link, useNavigate } from 'react-router-dom'
import { BackButton } from '../../components/BackButton'
import { Trans, useTranslation } from 'react-i18next'
import { FLLogo } from '../../components/Logo'
import { TextField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { authApi } from '../../api/auth'
import { ApiError } from '../../api/client'
import { GoogleSignInButton } from '../../components/GoogleSignInButton'
import { isGoogleConfigured } from '../../lib/googleIdentity'
import { isNativeApp } from '../../lib/platform'
import { setPendingGoogleSignup } from '../../lib/googleSignup'
import { useLightStatusBarText } from '../../lib/statusBar'
import type { UserRole } from '../../types'

const ROLE_HOME: Record<UserRole, string> = {
  CLIENT: '/client/home',
  COACH: '/coach/home',
  GYM_MANAGER: '/gym/home',
  ADMIN: '/admin/dashboard',
}

export function Login() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { completeSession } = useAuth()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [googleSubmitting, setGoogleSubmitting] = useState(false)
  /* Set when Google verified the user but an existing FitLink account
     already uses that address. Holds the token so the follow-up link
     call can present the same one alongside the password. */
  const [linkPrompt, setLinkPrompt] = useState<{ idToken: string; email: string } | null>(null)
  const [linkPassword, setLinkPassword] = useState('')

  async function handlePasswordLogin(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      const user = await authApi.loginWithPassword({ email, password })
      await completeSession(user)
      navigate(ROLE_HOME[user.role], { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('auth.login.failed'))
    } finally {
      setSubmitting(false)
    }
  }

  /**
   * Real Google sign-in. The token goes straight to the backend, which
   * verifies it before deciding anything — nothing here reads its
   * contents, because an unverified claim is worth nothing.
   */
  async function handleGoogleCredential(idToken: string) {
    setGoogleSubmitting(true)
    setError(null)
    try {
      const result = await authApi.googleSignIn(idToken)

      if (result.outcome === 'SUCCESS' && result.user) {
        // Exchange the verified Google identity for an actual session — the
        // call above only says who this is, it does not sign anyone in.
        const user = await authApi.googleSession(idToken)
        await completeSession(user)
        navigate(ROLE_HOME[user.role], { replace: true })
        return
      }

      if (result.outcome === 'LINK_REQUIRED') {
        // Deliberately NOT signed in. An account with this address
        // exists, but holding a Google token for the address does not
        // prove ownership of that account — the password does.
        setLinkPrompt({ idToken, email: result.email ?? '' })
        return
      }

      if (result.outcome === 'REGISTRATION_REQUIRED' && result.profile) {
        // Carry the verified identity to the role picker. The signup
        // call re-verifies this same token server-side.
        setPendingGoogleSignup({ idToken, profile: result.profile })
        navigate('/welcome', { state: { fromGoogle: true } })
        return
      }

      setError(t('auth.login.failed'))
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('auth.login.failed'))
    } finally {
      setGoogleSubmitting(false)
    }
  }

  /** Completes LINK_REQUIRED once the user proves the existing account
   *  is theirs. */
  async function handleLinkSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!linkPrompt) return
    setSubmitting(true)
    setError(null)
    try {
      await authApi.linkGoogle({
        idToken: linkPrompt.idToken,
        password: linkPassword,
      })
      // Linking proves the password; signing in is still a separate step, and
      // this is the one that issues the token.
      const user = await authApi.googleSession(linkPrompt.idToken)
      await completeSession(user)
      navigate(ROLE_HOME[user.role], { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('auth.login.failed'))
    } finally {
      setSubmitting(false)
    }
  }

  /* LINK_REQUIRED — a distinct screen rather than an inline hint,
     because this is a different question from "log in": the user has
     already proved who they are to Google, and is now being asked to
     prove the older FitLink account is also theirs. */
  if (linkPrompt) {
    return (
      <div className="app-shell">
        <div className="px-6 pt-12 pb-6 flex flex-col items-center text-center">
          <FLLogo size={56} className="mb-4" />
          <h1 className="text-2xl font-extrabold text-ink-900">{t('auth.link.title')}</h1>
          <p className="text-sm text-ink-500 mt-2 max-w-xs leading-relaxed">
            <Trans
              i18nKey="auth.link.body"
              values={{ email: linkPrompt.email }}
              components={{ 1: <span className="font-medium text-ink-700 bidi-isolate" /> }}
            />
          </p>
        </div>

        <div className="px-6 flex-1 space-y-4">
          {error && <ErrorBanner message={error} />}

          <form onSubmit={handleLinkSubmit} className="space-y-4">
            <PasswordField
              label={t('auth.field.password')}
              required
              value={linkPassword}
              onChange={setLinkPassword}
              showStrength={false}
              placeholder={t('auth.field.passwordPlaceholder')}
            />
            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? t('auth.link.submitting') : t('auth.link.submit')}
            </Button>
          </form>

          <button
            type="button"
            onClick={() => { setLinkPrompt(null); setLinkPassword(''); setError(null) }}
            className="w-full text-sm font-semibold text-ink-500 py-2"
          >
            {t('auth.link.cancel')}
          </button>

          <p className="text-xs text-ink-500 text-center">
            <Trans
              i18nKey="auth.link.forgot"
              components={{ 1: <Link to="/forgot-password" className="text-brand font-semibold" /> }}
            />
          </p>
        </div>
      </div>
    )
  }

  return (
    // The photo is the whole background, dark in every theme, so the form is
    // always drawn in the dark palette (`dark` scopes the theme tokens to this
    // subtree) straight on it, and its inputs are see-through outlines.
    <div
      className="dark app-page relative flex flex-col
                 [&_input]:!bg-transparent [&_input:not(:focus)]:!border-white/45"
      style={{ background: 'transparent' }}
    >
      <LightStatusBarText />
      <div
        aria-hidden
        className="fixed inset-y-0 left-1/2 -translate-x-1/2 w-full max-w-[430px] overflow-hidden bg-black"
      >
        <img src="/img/login-bg.jpg" alt="" className="w-full h-full object-cover object-[50%_60%]" />
        <div className="absolute inset-0 bg-gradient-to-b from-black/50 via-black/15 to-black/80" />
      </div>
      {/* Back to Welcome, where sign-in is opened from. Only here, on the form:
          Welcome is the entry point and has none, and signing in replaces this
          screen in history, so Back from a home screen never returns to it. */}
      <div className="relative px-5 pt-5">
        <BackButton fallback="/welcome" className="!bg-white/15 hover:!bg-white/25 backdrop-blur-sm" />
      </div>
      {/* Header with logo */}
      <div className="relative px-6 pt-1 pb-6 flex flex-col items-center text-center">
        <FLLogo size={56} className="mb-4" />
        <h1 className="text-2xl font-extrabold text-ink-900">{t('auth.login.title')}</h1>
        <p className="text-sm text-ink-500 mt-1">{t('auth.login.subtitle')}</p>
      </div>

      {/* The people in the photo show between the header and the form. */}
      <div className="flex-1 min-h-[8vh]" />

      <div className="relative px-6 pb-6 space-y-4">
        {error && <ErrorBanner message={error} />}

        {/* Real Google sign-in.

            There is deliberately NO fallback button when Google is not
            configured. There used to be one, styled with Google's logo
            and label, that actually called the legacy device-id login —
            so on a machine without credentials it looked exactly like
            "Sign in with Google", did something entirely unrelated, and
            failed with a 404 for any browser whose locally-generated id
            was not already in the database. A control that lies about
            what it does is worse than no control. */}
        {isGoogleConfigured() ? (
          <GoogleSignInButton
            onCredential={handleGoogleCredential}
            onError={() => setError(t('auth.login.googleUnavailable'))}
            disabled={googleSubmitting}
          />
        ) : (
          <div className="w-full rounded-2xl border border-ink-100 bg-surface-tint-1 px-4 py-3 text-center">
            <p className="text-xs text-ink-500 leading-relaxed">
              {/* In the iOS app Google is off by design, not unconfigured —
                  "not set up on this server" would be untrue there. */}
              {t(isNativeApp() ? 'auth.login.googleUnavailable' : 'auth.login.googleNotConfigured')}
            </p>
          </div>
        )}

        <div className="flex items-center gap-3">
          <div className="flex-1 h-px bg-ink-100" />
          <span className="text-xs font-medium text-ink-500">{t('auth.login.or')}</span>
          <div className="flex-1 h-px bg-ink-100" />
        </div>

        <form onSubmit={handlePasswordLogin} className="space-y-4">
          <TextField
            label={t('auth.field.email')}
            type="email"
            required
            value={email}
            onChange={(e) => setEmail(e.target.value)}
            placeholder={t('auth.field.emailPlaceholder')}
          />
          <div>
            <PasswordField
              label={t('auth.field.password')}
              required
              value={password}
              onChange={setPassword}
              /* Signing in with an existing password — no strength meter, and
                 no placeholder advertising the signup policy. */
              showStrength={false}
              placeholder={t('auth.field.passwordPlaceholder')}
            />
            <div className="flex justify-end mt-1.5">
              <Link to="/forgot-password" className="text-xs font-semibold text-brand">
                {t('auth.login.forgotPassword')}
              </Link>
            </div>
          </div>
          <Button type="submit" fullWidth loading={submitting}>
            {submitting ? t('auth.login.submitting') : t('auth.login.submit')}
          </Button>
        </form>

        {/* One Trans string: Arabic puts the link on the other side of the
            question, so the sentence cannot be assembled from two pieces. */}
        <p className="text-sm text-ink-500 text-center pt-2">
          <Trans
            i18nKey="auth.login.newHere"
            components={{ 1: <Link to="/welcome" className="text-brand font-semibold" /> }}
          />
        </p>
      </div>
    </div>
  )
}

/** The sign-in form's photo runs under the iOS status bar — but only that
 *  screen: the account-link prompt above is a plain light page. */
function LightStatusBarText() {
  useLightStatusBarText()
  return null
}
