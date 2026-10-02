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

  // Anything the person typed or picked. Name and email pre-filled from Google
  // are not their work, so they only count once changed.
  const dirty = fullName !== (googleSignup?.profile.fullName ?? '') || email !== (googleSignup?.profile.email ?? '')
    || phoneNumber !== '' || password !== '' || dateOfBirth !== '' || gender !== '' || fitnessGoals.size > 0
  const { prompt: unsavedPrompt, allowLeave } = useUnsavedChangesGuard(dirty)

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

  // Every required field, in one place: the submit button stays grey until all
  // of them are filled, so nobody presses a live-looking button only to be
  // bounced by the browser's own validation bubble.
  const complete = googleSignup
    ? allFilled(fullName, email, phoneNumber, dateOfBirth, gender)
    : allFilled(fullName, email, phoneNumber, dateOfBirth, gender, password)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      const user = await authApi.registerClient({
        googleIdToken: googleSignup?.idToken ?? null,
        // Null on a Google signup: users.password_hash is nullable
        // precisely so such an account can exist without one.
        password: googleSignup ? null : password,
        email, fullName,
        phoneNumber, profileImageUrl: null,
        dateOfBirth, gender,
        fitnessGoalSpecialtyIds: Array.from(fitnessGoals),
        referralCode,
      })
      clearPendingGoogleSignup()
      await completeSession(user)
      allowLeave()   // signed up: the form is done, not abandoned
      navigate('/client/home', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('auth.register.failed'))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <SignupScene role="client">
      {unsavedPrompt}
      <TopHeader title={t('auth.register.client.title')} showBack />
      {error && <ErrorBanner message={error} />}
      {referralCode && (
        <div className="mx-5 mt-2 bg-surface-tint-1 border border-border-brand-subtle text-brand text-xs rounded-xl px-4 py-3">
          {t('auth.register.client.referralNote')}
        </div>
      )}
      <form onSubmit={handleSubmit} className="px-5 pt-2 space-y-4 pb-10">
        <TextField label={t('auth.field.fullName')} required value={fullName} onChange={(e) => setFullName(e.target.value)} placeholder={t('auth.field.fullName')} />
        <TextField label={t('auth.field.email')} type="email" required value={email}
          onChange={(e) => setEmail(e.target.value)}
          readOnly={!!googleSignup} disabled={!!googleSignup} />
        <TextField label={t('auth.field.phone')} required value={phoneNumber} onChange={(e) => setPhoneNumber(e.target.value)} />
        <TextField label={t('auth.field.dateOfBirth')} type="date" required value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
        <SelectField label={t('auth.field.gender')} required value={gender} onChange={(e) => setGender(e.target.value as 'male' | 'female')}>
          <option value="">{t('auth.field.selectGender')}</option>
          <option value="male">{t('gender.male')}</option>
          <option value="female">{t('gender.female')}</option>
        </SelectField>
        {/* Hidden on a Google signup — Google is the credential there,
            and asking for a password too would create a second one
            nobody asked for. The email is read-only for the same
            reason: it is already verified, and the backend rejects a
            signup whose address disagrees with the token. */}
        {!googleSignup && (
          <PasswordField label={t('auth.field.password')} required value={password} onChange={setPassword} />
        )}

        {specialties.length > 0 && (
          <div>
            <p className="text-sm font-medium text-ink-700 mb-2">
              {t('auth.register.client.goalsTitle')}
            </p>
            <p className="text-xs text-ink-500 mb-2">
              {t('auth.register.client.goalsHint')}
            </p>
            <div className="flex flex-wrap gap-2">
              {specialties.map(s => (
                <button
                  key={s.id}
                  type="button"
                  onClick={() => toggleGoal(s.id)}
                  className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                    fitnessGoals.has(s.id)
                      ? 'bg-brand-fill text-on-fill border-border-brand'
                      : 'border-ink-300 text-ink-700'
                  }`}
                >
                  {s.name}
                </button>
              ))}
            </div>
          </div>
        )}

        <div className="pt-4">
          <Button type="submit" fullWidth loading={submitting} disabled={!complete}>
            {submitting ? t('auth.register.creating') : t('auth.register.create')}
          </Button>
        </div>
      </form>
    </SignupScene>
  )
}
