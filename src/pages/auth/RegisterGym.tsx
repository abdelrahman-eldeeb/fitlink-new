import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { TextField, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { allFilled } from '../../lib/form'
import { authApi } from '../../api/auth'
import { gymsApi } from '../../api/gyms'
import { ApiError } from '../../api/client'

const GOVERNORATES = [
  'Cairo','Alexandria','Giza','Qalyubia','Port Said','Suez','Ismailia',
  'Sharqia','Dakahlia','Damietta','Gharbia','Monufia','Kafr El Sheikh',
  'Beheira','Matrouh','North Sinai','South Sinai','Red Sea','New Valley',
  'Assiut','Minya','Beni Suef','Faiyum','Sohag','Qena','Aswan','Luxor',
]

export function RegisterGym() {
  const navigate = useNavigate()
  const { googleId, completeSession } = useAuth()

  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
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
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  // Every required field on the form, so the submit button stays grey until the
  // form can actually be submitted — no live-looking button, no native bubble.
  const complete = allFilled(
    fullName, email, phoneNumber, dateOfBirth, gender,
    businessName, registrationNumber,
    buildingNumber, streetName, area, city, governorate,
    password,
  )

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!gender) { setError('Please select a gender.'); return }
    if (!governorate) { setError('Please select a governorate.'); return }
    const regPattern = /^[A-Za-z0-9/\-]{3,30}$/
    if (!regPattern.test(registrationNumber)) {
      setError('Registration number: letters, digits, / or - only (3-30 characters).')
      return
    }
    setSubmitting(true)
    setError(null)
    try {
      await gymsApi.register({
        googleId: googleId!, password, email, fullName, phoneNumber,
        dateOfBirth, gender,
        businessName, registrationNumber,
        buildingNumber, streetName, area, city, governorate,
        googleMapsUrl: googleMapsUrl || null,
        latitude: null, longitude: null,
      })
      const user = await authApi.loginWithPassword({ email, password })
      await completeSession(user)
      navigate('/gym/home', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Registration failed. Try again.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="app-page overflow-y-auto">
      <TopHeader title="Register Your Gym" subtitle="Needs admin approval" />
      {error && <ErrorBanner message={error} />}
      <form onSubmit={handleSubmit} className="px-5 pt-2 space-y-4 pb-10">
        <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide">Manager Details</p>
        <TextField label="Manager full name" required value={fullName} onChange={(e) => setFullName(e.target.value)} />
        <TextField label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <TextField label="Phone number" required value={phoneNumber} onChange={(e) => setPhoneNumber(e.target.value)} placeholder="01012345678" />
        <TextField label="Date of birth" type="date" required value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
        <SelectField label="Gender" required value={gender} onChange={(e) => setGender(e.target.value as 'male' | 'female')}>
          <option value="">Select gender…</option>
          <option value="male">Male</option>
          <option value="female">Female</option>
        </SelectField>

        <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide pt-2">Business Details</p>
        <TextField label="Business name" required value={businessName} onChange={(e) => setBusinessName(e.target.value)} placeholder="Iron Temple Gym" />
        <TextField
          label="Registration number"
          required value={registrationNumber}
          onChange={(e) => setRegistrationNumber(e.target.value)}
          placeholder="EG-REG-12345"
        />
        <p className="text-xs text-ink-500 -mt-2">Letters, digits, / or - only (3-30 characters)</p>

        <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide pt-2">Address</p>
        <TextField label="Building number" required value={buildingNumber} onChange={(e) => setBuildingNumber(e.target.value)} placeholder="12" />
        <TextField label="Street name" required value={streetName} onChange={(e) => setStreetName(e.target.value)} placeholder="Corniche St" />
        <TextField label="Area / District" required value={area} onChange={(e) => setArea(e.target.value)} placeholder="Sidi Gaber" />
        <TextField label="City" required value={city} onChange={(e) => setCity(e.target.value)} placeholder="Alexandria" />
        <SelectField label="Governorate" required value={governorate} onChange={(e) => setGovernorate(e.target.value)}>
          <option value="">Select governorate…</option>
          {GOVERNORATES.map((g) => <option key={g} value={g}>{g}</option>)}
        </SelectField>
        <TextField
          label="Google Maps link (optional)"
          value={googleMapsUrl}
          onChange={(e) => setGoogleMapsUrl(e.target.value)}
          placeholder="https://maps.google.com/…"
        />

        <p className="text-xs font-semibold text-ink-500 uppercase tracking-wide pt-2">Account Security</p>
        <PasswordField label="Password" required value={password} onChange={setPassword} />
        <Button type="submit" fullWidth loading={submitting} disabled={!complete}>
          {submitting ? 'Submitting…' : 'Submit for approval'}
        </Button>
      </form>
    </div>
  )
}
