import { SignupPinField } from '../../components/map/LocationPicker'
import type { Pin } from '../../components/map/PinMap'
import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { SignupScene } from '../../components/SignupScene'
import { TextField, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { SignupProgress, useSignupStep } from '../../components/SignupSteps'
import { useAuth } from '../../context/AuthContext'
import { allFilled } from '../../lib/form'
import { EGYPTIAN_MOBILE, STRONG_PASSWORD } from '../../lib/signupRules'
import { clearPendingGoogleSignup, getPendingGoogleSignup } from '../../lib/googleSignup'
import { authApi } from '../../api/auth'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'
import { useUnsavedChangesGuard } from '../../hooks/useUnsavedChangesGuard'

const GOVERNORATES = [
  'Cairo','Alexandria','Giza','Qalyubia','Port Said','Suez','Ismailia',
  'Sharqia','Dakahlia','Damietta','Gharbia','Monufia','Kafr El Sheikh',
  'Beheira','Matrouh','North Sinai','South Sinai','Red Sea','New Valley',
  'Assiut','Minya','Beni Suef','Faiyum','Sohag','Qena','Aswan','Luxor',
]

const STEPS = 4

/** Same pattern the server checks (GymServiceImpl.validateGymDetails). */
const REGISTRATION_NUMBER = /^[A-Za-z0-9/-]{3,30}$/

/** Which step a server refusal belongs to, by what it is about. The server's
 *  messages are fixed English sentences (RegistrationValidator, GymServiceImpl). */
function stepOfError(message: string): number {
  const m = message.toLowerCase()
  if (m.includes('phone') || m.includes('password')) return 1
  if (m.includes('email') || m.includes('birth') || m.includes('years old') || m.includes('gender')) return 2
  if (m.includes('gym') || m.includes('registration') || m.includes('address')) return 3
  return 4
}

/**
 * Gym sign-up in four short steps (owner brief 2026-10-05), one form
 * underneath: every answer lives here and the application is sent once, by
 * "Submit for approval" on step 4 — the same single register call as before.
 * Steps and Back: see SignupSteps.
 *
 *   1 phone, password
 *   2 the manager: name, email, date of birth, gender
 *   3 the gym: name, registration number, address (incl. Google Maps link)
 *   4 the gym's pin on the map → Submit for approval
 *
 * The pin stays optional, as it was: it can be dropped from the gym's profile
 * later. Until it is, the gym's coaches have no map location either — theirs is
 * derived from it.
 */
export function RegisterGym() {
  const { t } = useTranslation()
  const navigate = useNavigate()
  const { completeSession } = useAuth()
  /* Verified Google identity carried from sign-in — see RegisterClient. */
  const [googleSignup] = useState(() => getPendingGoogleSignup())

  const [fullName, setFullName] = useState(googleSignup?.profile.fullName ?? '')
  const [email, setEmail] = useState(googleSignup?.profile.email ?? '')
  const [phoneNumber, setPhoneNumber] = useState('')
  const [password, setPassword] = useState('')
  const [dateOfBirth, setDateOfBirth] = useState('')
  const [gender, setGender] = useState<'male' | 'female' | ''>('')
  const [businessName, setBusinessName] = useState('')
  const [registrationNumber, setRegistrationNumber] = useState('')
  const [buildingNumber, setBuildingNumber] = useState('')
  const [streetName, setStreetName] = useState('')
  const [area, setArea] = useState('')
  const [city, setCity] = useState('')
  const [governorate, setGovernorate] = useState('')
  const [googleMapsUrl, setGoogleMapsUrl] = useState('')
  const [pin, setPin] = useState<Pin | null>(null)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  // Field-level messages, shown only on the step being left.
  const [phoneError, setPhoneError] = useState<string | null>(null)
  const [passwordError, setPasswordError] = useState<string | null>(null)
  const [regNumberError, setRegNumberError] = useState<string | null>(null)

  // Anything the person typed or picked. Name and email pre-filled from Google
  // are not their work, so they only count once changed.
  const dirty = fullName !== (googleSignup?.profile.fullName ?? '') || email !== (googleSignup?.profile.email ?? '')
    || [phoneNumber, password, dateOfBirth, gender, businessName, registrationNumber, buildingNumber,
        streetName, area, city, governorate, googleMapsUrl].some(v => v !== '') || pin !== null
  const { prompt: unsavedPrompt, allowLeave } = useUnsavedChangesGuard(dirty, { samePathFree: true })

  // What each step needs before Next. Step 4's pin is optional.
  const stepDone = [
    // No password to require when Google is the credential.
    googleSignup ? allFilled(phoneNumber) : allFilled(phoneNumber, password),
    allFilled(fullName, email, dateOfBirth, gender),
    allFilled(businessName, registrationNumber, buildingNumber, streetName, area, city, governorate),
  ]
  const firstIncomplete = stepDone.findIndex(done => !done) + 1 || STEPS
  const { step, goTo, backTo } = useSignupStep(firstIncomplete)

  /** The checks a step makes on Next beyond "is everything filled". */
  function stepValid(): boolean {
    if (step === 1) {
      const phoneBad = !EGYPTIAN_MOBILE.test(phoneNumber.trim())
      const passwordBad = !googleSignup && !STRONG_PASSWORD.test(password)
      setPhoneError(phoneBad ? t('auth.register.phoneInvalid') : null)
      setPasswordError(passwordBad ? t('auth.register.passwordWeak') : null)
      return !phoneBad && !passwordBad
    }
    if (step === 2 && !gender) { setError(t('auth.register.gym.pickGender')); return false }
    if (step === 3) {
      if (!REGISTRATION_NUMBER.test(registrationNumber.trim())) {
        setRegNumberError(t('auth.register.gym.regNumberInvalid'))
        return false
      }
      if (!governorate) { setError(t('auth.register.gym.pickGovernorate')); return false }
    }
    return true
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setError(null)
    if (!stepValid()) return
    if (step < STEPS) { goTo(step + 1); return }
    setSubmitting(true)
    try {
      await gymsApi.register({
        googleIdToken: googleSignup?.idToken ?? null,
        password: googleSignup ? null : password,
        email, fullName, phoneNumber: phoneNumber.trim(),
        dateOfBirth, gender,
        businessName, registrationNumber: registrationNumber.trim(),
        buildingNumber, streetName, area, city, governorate,
        googleMapsUrl: googleMapsUrl || null,
        latitude: pin?.[0] ?? null, longitude: pin?.[1] ?? null,
      })
      /* Gym signup registers, then signs in to get the session. On a
         Google signup there is no password to sign in WITH, so the same
         verified token is used instead — the account was just created
         with that identity linked, so this now resolves to SUCCESS. */
      let user
      if (googleSignup) {
        const result = await authApi.googleSignIn(googleSignup.idToken)
        if (result.outcome !== 'SUCCESS' || !result.user) {
          throw new ApiError(409, t('auth.register.failed'), null)
        }
        user = await authApi.googleSession(googleSignup.idToken)
      } else {
        user = await authApi.loginWithPassword({ email, password })
      }
      clearPendingGoogleSignup()
      await completeSession(user)
      allowLeave()   // signed up: the form is done, not abandoned
      navigate('/gym/home', { replace: true })
    } catch (err) {
      const message = err instanceof ApiError ? err.message : t('auth.register.failed')
      setError(message)
      // Back to the step the refusal is about; every answer is still here.
      if (err instanceof ApiError) backTo(stepOfError(message))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <SignupScene role="gym">
      {unsavedPrompt}
      <TopHeader title={t('auth.register.gym.title')} subtitle={t(`auth.register.gym.step${step}`)} />
      <SignupProgress step={step} total={STEPS} />
      {error && <ErrorBanner message={error} />}
      <form onSubmit={handleSubmit} noValidate={step < STEPS} className="px-5 pt-2 space-y-4 pb-10">

        {step === 1 && (
          <>
            <TextField label={t('auth.field.phone')} required type="tel" inputMode="tel" autoComplete="tel"
              value={phoneNumber} error={phoneError ?? undefined}
              onChange={e => { setPhoneNumber(e.target.value); setPhoneError(null) }} />
            {/* Google is the credential on a Google signup — see RegisterClient. */}
            {!googleSignup && (
              <div>
                <PasswordField label={t('auth.field.password')} required value={password}
                  onChange={v => { setPassword(v); setPasswordError(null) }} />
                {passwordError && <p role="alert" className="text-xs text-red-600 mt-1.5">{passwordError}</p>}
              </div>
            )}
          </>
        )}

        {step === 2 && (
          <>
            <TextField label={t('auth.field.managerFullName')} required autoComplete="name" value={fullName}
              onChange={e => setFullName(e.target.value)} />
            {/* Read-only on a Google signup: already verified, and the backend
                rejects an address that disagrees with the token. */}
            <TextField label={t('auth.field.email')} type="email" required autoComplete="email" value={email}
              onChange={e => setEmail(e.target.value)}
              readOnly={!!googleSignup} disabled={!!googleSignup} />
            <TextField label={t('auth.field.dateOfBirth')} type="date" required value={dateOfBirth}
              onChange={e => setDateOfBirth(e.target.value)} />
            <SelectField label={t('auth.field.gender')} required value={gender} onChange={e => setGender(e.target.value as 'male' | 'female')}>
              <option value="">{t('auth.field.selectGender')}</option>
              <option value="male">{t('gender.male')}</option>
              <option value="female">{t('gender.female')}</option>
            </SelectField>
          </>
        )}

        {step === 3 && (
          <>
            <TextField label={t('auth.field.businessName')} required value={businessName}
              onChange={e => setBusinessName(e.target.value)} />
            <TextField
              label={t('auth.field.registrationNumber')}
              required dir="ltr" autoComplete="off" value={registrationNumber}
              hint={t('auth.register.gym.regNumberHint')} error={regNumberError ?? undefined}
              onChange={e => { setRegistrationNumber(e.target.value); setRegNumberError(null) }}
            />

            <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide rtl:tracking-normal pt-2">{t('auth.register.gym.address')}</p>
            <TextField label={t('auth.field.buildingNumber')} required value={buildingNumber} onChange={e => setBuildingNumber(e.target.value)} />
            <TextField label={t('auth.field.streetName')} required value={streetName} onChange={e => setStreetName(e.target.value)} />
            <TextField label={t('auth.field.area')} required value={area} onChange={e => setArea(e.target.value)} />
            <TextField label={t('auth.field.city')} required value={city} onChange={e => setCity(e.target.value)} />
            <SelectField label={t('auth.field.governorate')} required value={governorate} onChange={e => setGovernorate(e.target.value)}>
              <option value="">{t('auth.field.selectGovernorate')}</option>
              {/* value stays the English name the backend stores; only the label
                  is translated, so switching language never rewrites the record. */}
              {GOVERNORATES.map((g) => (
                <option key={g} value={g}>{t(`governorate.${g}`, { defaultValue: g })}</option>
              ))}
            </SelectField>
            <TextField
              label={t('auth.field.googleMapsLink')}
              dir="ltr"
              value={googleMapsUrl}
              onChange={e => setGoogleMapsUrl(e.target.value)}
              placeholder="https://maps.google.com/…"
            />
          </>
        )}

        {/* Optional: the gym's pin on Explore's map, and where its coaches are
            found; can be set from the profile later. */}
        {step === 4 && (
          <SignupPinField value={pin} onChange={setPin} hint={t('location.gymHint')} />
        )}

        <div className="pt-4">
          {step < STEPS ? (
            <Button type="submit" fullWidth disabled={!stepDone[step - 1]}>
              {t('auth.register.next')}
            </Button>
          ) : (
            <Button type="submit" fullWidth loading={submitting}>
              {submitting ? t('common.submitting') : t('auth.register.gym.submit')}
            </Button>
          )}
        </div>
      </form>
    </SignupScene>
  )
}
