import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { FLLogo } from '../../components/Logo'
import { TextField, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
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

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!gender) { setError('Please select a gender.'); return }
    if (!governorate) { setError('Please select a governorate.'); return }
    const regPattern = /^[A-Za-z0-9/\-]{3,30}$/
    if (!regPattern.test(registrationNumber)) {
      setError('Registration number: letters, digits, / or - only (3–30 characters).')
      return
    }
    setSubmitting(true)
    setError(null)
    try {
      await gymsApi.register({
        googleId, password, email, fullName, phoneNumber,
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
    <div className="app-shell">
      {/* Header */}
      <div className="flex flex-col items-center pt-10 pb-6">
        <FLLogo size={48} className="mb-3" />
        <h1 className="text-xl font-bold text-ink-900">Register Your Gym</h1>
        <p className="text-sm text-ink-500 mt-1">Your listing will be reviewed before going live</p>
      </div>

      {error && <div className="px-5"><ErrorBanner message={error} /></div>}

      <form onSubmit={handleSubmit} className="px-5 space-y-4 flex-1 pb-6">
        {/* Manager details */}
        <p className="text-xs font-semibold text-ink-500 uppercase tracking-widest">Manager details</p>
        <TextField label="Full name" required value={fullName} onChange={(e) => setFullName(e.target.value)} />
        <TextField label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <TextField
          label="Phone number"
          required
          value={phoneNumber}
          onChange={(e) => setPhoneNumber(e.target.value)}
          placeholder="01XXXXXXXXX"
        />
        <TextField label="Date of birth" type="date" required value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
        <SelectField label="Gender" required value={gender} onChange={(e) => setGender(e.target.value as 'male' | 'female')}>
          <option value="">Select gender</option>
          <option value="male">Male</option>
          <option value="female">Female</option>
        </SelectField>

        {/* Business details */}
        <p className="text-xs font-semibold text-ink-500 uppercase tracking-widest pt-2">Business details</p>
        <TextField label="Business name" required value={businessName} onChange={(e) => setBusinessName(e.target.value)} />
        <div>
          <TextField
            label="Registration number"
            required
            value={registrationNumber}
            onChange={(e) => setRegistrationNumber(e.target.value)}
          />
          <p className="text-xs text-ink-500 mt-1">Letters, digits, / or – only · 3–30 characters</p>
        </div>

        {/* Address */}
        <p className="text-xs font-semibold text-ink-500 uppercase tracking-widest pt-2">Address</p>
        <TextField label="Building number" required value={buildingNumber} onChange={(e) => setBuildingNumber(e.target.value)} />
        <TextField label="Street name" required value={streetName} onChange={(e) => setStreetName(e.target.value)} />
        <TextField label="Area / District" required value={area} onChange={(e) => setArea(e.target.value)} />
        <TextField label="City" required value={city} onChange={(e) => setCity(e.target.value)} />
        <SelectField label="Governorate" required value={governorate} onChange={(e) => setGovernorate(e.target.value)}>
          <option value="">Select governorate</option>
          {GOVERNORATES.map((g) => <option key={g} value={g}>{g}</option>)}
        </SelectField>
        <TextField
          label="Google Maps link (optional — recommended)"
          value={googleMapsUrl}
          onChange={(e) => setGoogleMapsUrl(e.target.value)}
        />

        {/* Security */}
        <p className="text-xs font-semibold text-ink-500 uppercase tracking-widest pt-2">Account security</p>
        <PasswordField label="Password" required value={password} onChange={setPassword} />

        <div className="pt-2">
          <Button type="submit" fullWidth disabled={submitting}>
            {submitting ? 'Submitting…' : 'Submit for approval'}
          </Button>
        </div>
      </form>
    </div>
  )
}
