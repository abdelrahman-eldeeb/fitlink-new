import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { SignupScene } from '../../components/SignupScene'
import { TextField, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { allFilled } from '../../lib/form'
import { authApi } from '../../api/auth'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import { clearPendingGoogleSignup, getPendingGoogleSignup } from '../../lib/googleSignup'
import type { Specialty } from '../../types'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'
import { specialtyLabel } from '../../lib/specialtyLabel'
import { EGYPTIAN_MOBILE, STRONG_PASSWORD } from '../../lib/signupRules'
import { SignupProgress, useSignupStep } from '../../components/SignupSteps'

type Step = 1 | 2 | 3
const STEPS = 3

/** Which step a server refusal belongs to, by what it is about. The server's
 *  messages are fixed English sentences (RegistrationValidator). */
function stepOfError(message: string): Step {
  const m = message.toLowerCase()
  if (m.includes('phone') || m.includes('password')) return 1
  if (m.includes('email') || m.includes('birth') || m.includes('years old') || m.includes('gender')) return 2
  return 3
}

/**
 * Client sign-up in three short steps — login (phone, password), about you
 * (name, email, date of birth, gender), fitness goals — kept as one form: the
 * answers live in this component, nothing is sent until "Create account", and
 * the request is the same single registerClient call as before.
 *
 * Steps and Back: see SignupSteps. Date of birth stays on step 2: the server
 * requires it (16+) and the health metrics compute age from it.
 */
export function RegisterClient() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const referralCode = searchParams.get('ref')
  const { completeSession } = useAuth()
  /* Read once on mount: a verified Google identity carried over from a
     REGISTRATION_REQUIRED sign-in. When present, Google IS the
     credential, so the password field goes away and the email is fixed
     to the verified address — the backend rejects a mismatch anyway. */
  const [googleSignup] = useState(() => getPendingGoogleSignup())
  const [fullName, setFullName] = useState(googleSignup?.profile.fullName ?? '')
  const [email, setEmail] = useState(googleSignup?.profile.email ?? '')
  const [phoneNumber, setPhoneNumber] = useState('')
  const [password, setPassword] = useState('')
  const [dateOfBirth, setDateOfBirth] = useState('')
  const [gender, setGender] = useState<'male' | 'female' | ''>('')
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [fitnessGoals, setFitnessGoals] = useState<Set<number>>(new Set())
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [phoneError, setPhoneError] = useState<string | null>(null)
  const [passwordError, setPasswordError] = useState<string | null>(null)

  // Anything the person typed or picked. Name and email pre-filled from Google
  // are not their work, so they only count once changed.
  const dirty = fullName !== (googleSignup?.profile.fullName ?? '') || email !== (googleSignup?.profile.email ?? '')
    || phoneNumber !== '' || password !== '' || dateOfBirth !== '' || gender !== '' || fitnessGoals.size > 0
  const { prompt: unsavedPrompt, allowLeave } = useUnsavedChangesGuard(dirty, { samePathFree: true })

  useEffect(() => {
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
  }, [])

  function toggleGoal(id: number) {
    setFitnessGoals(prev => {
      const next = new Set(prev)
      next.has(id) ? next.delete(id) : next.add(id)
      return next
    })
  }

  // Every required field of a step, in one place: its button stays grey until
  // all of them are filled, so nobody presses a live-looking button only to be
  // bounced by the browser's own validation bubble.
  const step1Done = googleSignup ? allFilled(phoneNumber) : allFilled(phoneNumber, password)
  const step2Done = allFilled(fullName, email, dateOfBirth, gender)

  const { step: current, goTo, backTo } = useSignupStep(!step1Done ? 1 : !step2Done ? 2 : 3)
  const step = current as Step

  function next(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    if (step === 1) {
      const phoneBad = !EGYPTIAN_MOBILE.test(phoneNumber.trim())
      const passwordBad = !googleSignup && !STRONG_PASSWORD.test(password)
      setPhoneError(phoneBad ? t('auth.register.phoneInvalid') : null)
      setPasswordError(passwordBad ? t('auth.register.passwordWeak') : null)
      if (phoneBad || passwordBad) return
    }
    if (step < STEPS) goTo((step + 1) as Step)
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (step < STEPS) return next(e)
    setSubmitting(true)
    setError(null)
    try {
      const user = await authApi.registerClient({
        googleIdToken: googleSignup?.idToken ?? null,
        // Null on a Google signup: users.password_hash is nullable
        // precisely so such an account can exist without one.
        password: googleSignup ? null : password,
        email, fullName,
        phoneNumber: phoneNumber.trim(), profileImageUrl: null,
        dateOfBirth, gender,
        fitnessGoalSpecialtyIds: Array.from(fitnessGoals),
        referralCode,
      })
      clearPendingGoogleSignup()
      await completeSession(user)
      allowLeave()   // signed up: the form is done, not abandoned
      navigate('/client/home', { replace: true })
    } catch (err) {
      const message = err instanceof ApiError ? err.message : t('auth.register.failed')
      setError(message)
      // Back to the step the refusal is about; the answers are all still here
      // and the banner shows there.
      const target = err instanceof ApiError ? stepOfError(message) : 3
      backTo(target)
    } finally {
      setSubmitting(false)
    }
  }

  const subtitles: Record<Step, string> = {
    1: t('auth.register.client.step1'),
    2: t('auth.register.client.step2'),
    3: t('auth.register.client.step3'),
  }

  return (
    <SignupScene role="client">
      {unsavedPrompt}
      <TopHeader title={t('auth.register.client.title')} subtitle={subtitles[step]} showBack />
      <SignupProgress step={step} total={STEPS} />
      {error && <ErrorBanner message={error} />}
      {referralCode && step === 1 && (
        <div className="mx-5 mt-2 bg-surface-tint-1 text-brand text-xs rounded-xl px-4 py-3">
          {t('auth.register.client.referralNote')}
        </div>
      )}
      <form onSubmit={handleSubmit} noValidate={step < STEPS} className="px-5 pt-2 space-y-4 pb-10">
        {step === 1 && (
          <>
            <TextField label={t('auth.field.phone')} required type="tel" inputMode="tel" autoComplete="tel"
              value={phoneNumber} error={phoneError ?? undefined}
              onChange={(e) => { setPhoneNumber(e.target.value); setPhoneError(null) }} />
            {/* Hidden on a Google signup — Google is the credential there,
                and asking for a password too would create a second one
                nobody asked for. */}
            {!googleSignup && (
              <div>
                <PasswordField label={t('auth.field.password')} required value={password}
                  onChange={(v) => { setPassword(v); setPasswordError(null) }} />
                {passwordError && <p role="alert" className="text-xs text-red-600 mt-1.5">{passwordError}</p>}
              </div>
            )}
          </>
        )}

        {step === 2 && (
          <>
            <TextField label={t('auth.field.fullName')} required autoComplete="name" value={fullName}
              onChange={(e) => setFullName(e.target.value)} placeholder={t('auth.field.fullName')} />
            {/* Read-only on a Google signup: the address is already verified,
                and the backend rejects a signup whose address disagrees with
                the token. */}
            <TextField label={t('auth.field.email')} type="email" required autoComplete="email" value={email}
              onChange={(e) => setEmail(e.target.value)}
              readOnly={!!googleSignup} disabled={!!googleSignup} />
            <TextField label={t('auth.field.dateOfBirth')} type="date" required value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
            <SelectField label={t('auth.field.gender')} required value={gender} onChange={(e) => setGender(e.target.value as 'male' | 'female')}>
              <option value="">{t('auth.field.selectGender')}</option>
              <option value="male">{t('gender.male')}</option>
              <option value="female">{t('gender.female')}</option>
            </SelectField>
          </>
        )}

        {step === 3 && (
          <div>
            <p className="text-sm font-medium text-ink-700 mb-2">
              {t('auth.register.client.goalsTitle')}
            </p>
            <p className="text-xs text-ink-500 mb-3">
              {t('auth.register.client.goalsHint')}
            </p>
            <div className="flex flex-wrap gap-2">
              {specialties.map(s => (
                <button
                  key={s.id}
                  type="button"
                  aria-pressed={fitnessGoals.has(s.id)}
                  onClick={() => toggleGoal(s.id)}
                  className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                    fitnessGoals.has(s.id)
                      ? 'bg-brand-fill text-on-fill border-border-brand'
                      : 'border-ink-300 text-ink-700'
                  }`}
                >
                  {specialtyLabel(s.name, t)}
                </button>
              ))}
            </div>
          </div>
        )}

        <div className="pt-4">
          {step < STEPS ? (
            <Button type="submit" fullWidth disabled={step === 1 ? !step1Done : !step2Done}>
              {t('auth.register.next')}
            </Button>
          ) : (
            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? t('auth.register.creating') : t('auth.register.create')}
            </Button>
          )}
        </div>
      </form>
    </SignupScene>
  )
}
