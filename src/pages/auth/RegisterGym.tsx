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
import { useAuth } from '../../context/AuthContext'
import { allFilled } from '../../lib/form'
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

  // Anything the person typed or picked. Name and email pre-filled from Google
  // are not their work, so they only count once changed.
  const dirty = fullName !== (googleSignup?.profile.fullName ?? '') || email !== (googleSignup?.profile.email ?? '')
    || [phoneNumber, password, dateOfBirth, gender, businessName, registrationNumber, buildingNumber,
        streetName, area, city, governorate, googleMapsUrl].some(v => v !== '') || pin !== null
  const { prompt: unsavedPrompt, allowLeave } = useUnsavedChangesGuard(dirty)

  // Every required field on the form, so the submit button stays grey until the
  // form can actually be submitted — no live-looking button, no native bubble.
  const complete = allFilled(
    fullName, email, phoneNumber, dateOfBirth, gender,
    businessName, registrationNumber,
    buildingNumber, streetName, area, city, governorate,
    // No password to require when Google is the credential.
    ...(googleSignup ? [] : [password]),
  )

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!gender) { setError(t('auth.register.gym.pickGender')); return }
    if (!governorate) { setError(t('auth.register.gym.pickGovernorate')); return }
    const regPattern = /^[A-Za-z0-9/\-]{3,30}$/
    if (!regPattern.test(registrationNumber)) {
      setError(t('auth.register.gym.regNumberInvalid'))
      return
    }
    setSubmitting(true)
    setError(null)
    try {
      await gymsApi.register({
        googleIdToken: googleSignup?.idToken ?? null,
        password: googleSignup ? null : password,
        email, fullName, phoneNumber,
        dateOfBirth, gender,
        businessName, registrationNumber,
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
      setError(err instanceof ApiError ? err.message : t('auth.register.failed'))
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <SignupScene role="gym">
      {unsavedPrompt}
      <TopHeader title={t('auth.register.gym.title')} subtitle={t('auth.register.gym.subtitle')} />
      {error && <ErrorBanner message={error} />}
      <form onSubmit={handleSubmit} className="px-5 pt-2 space-y-4 pb-10">
        <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide rtl:tracking-normal">{t('auth.register.gym.managerDetails')}</p>
        <TextField label={t('auth.field.managerFullName')} required value={fullName} onChange={(e) => setFullName(e.target.value)} />
        <TextField label={t('auth.field.email')} type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <TextField label={t('auth.field.phone')} required value={phoneNumber} onChange={(e) => setPhoneNumber(e.target.value)} />
        <TextField label={t('auth.field.dateOfBirth')} type="date" required value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
        <SelectField label={t('auth.field.gender')} required value={gender} onChange={(e) => setGender(e.target.value as 'male' | 'female')}>
          <option value="">{t('auth.field.selectGender')}</option>
          <option value="male">{t('gender.male')}</option>
          <option value="female">{t('gender.female')}</option>
        </SelectField>

        <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide rtl:tracking-normal pt-2">{t('auth.register.gym.businessDetails')}</p>
        <TextField label={t('auth.field.businessName')} required value={businessName} onChange={(e) => setBusinessName(e.target.value)} />
        <TextField
          label={t('auth.field.registrationNumber')}
          required value={registrationNumber}
          onChange={(e) => setRegistrationNumber(e.target.value)}
        />
        <p className="text-xs text-ink-500 -mt-2">{t('auth.register.gym.regNumberHint')}</p>

        <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide rtl:tracking-normal pt-2">{t('auth.register.gym.address')}</p>
        <TextField label={t('auth.field.buildingNumber')} required value={buildingNumber} onChange={(e) => setBuildingNumber(e.target.value)} />
        <TextField label={t('auth.field.streetName')} required value={streetName} onChange={(e) => setStreetName(e.target.value)} />
        <TextField label={t('auth.field.area')} required value={area} onChange={(e) => setArea(e.target.value)} />
        <TextField label={t('auth.field.city')} required value={city} onChange={(e) => setCity(e.target.value)} />
        <SelectField label={t('auth.field.governorate')} required value={governorate} onChange={(e) => setGovernorate(e.target.value)}>
          <option value="">{t('auth.field.selectGovernorate')}</option>
          {/* value stays the English name the backend stores; only the label
              is translated, so switching language never rewrites the record. */}
          {GOVERNORATES.map((g) => (
            <option key={g} value={g}>{t(`governorate.${g}`, { defaultValue: g })}</option>
          ))}
        </SelectField>
        <TextField
          label={t('auth.field.googleMapsLink')}
          value={googleMapsUrl}
          onChange={(e) => setGoogleMapsUrl(e.target.value)}
          placeholder="https://maps.google.com/…"
        />

        {/* Optional: the gym's pin on Explore's map; can be set from the profile later. */}
        <SignupPinField value={pin} onChange={setPin} hint={t('location.gymHint')} />

        <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide rtl:tracking-normal pt-2">{t('auth.register.gym.accountSecurity')}</p>
        {/* Google is the credential on a Google signup — see RegisterClient. */}
        {!googleSignup && (
          <PasswordField label={t('auth.field.password')} required value={password} onChange={setPassword} />
        )}
        <Button type="submit" fullWidth loading={submitting} disabled={!complete}>
          {submitting ? t('common.submitting') : t('auth.register.gym.submit')}
        </Button>
      </form>
    </SignupScene>
  )
}
