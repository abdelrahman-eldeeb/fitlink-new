import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { TextField, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { authApi } from '../../api/auth'
import { ApiError } from '../../api/client'

const EGYPTIAN_GOVERNORATES = [
  'Cairo','Alexandria','Giza','Qalyubia','Port Said','Suez','Ismailia',
  'Sharqia','Dakahlia','Damietta','Gharbia','Monufia','Kafr El Sheikh',
  'Beheira','Matrouh','North Sinai','South Sinai','Red Sea','New Valley',
  'Assiut','Minya','Beni Suef','Faiyum','Sohag','Qena','Aswan','Luxor',
]

export function RegisterClient() {
  const navigate = useNavigate()
  const { googleId, completeSession } = useAuth()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [phoneNumber, setPhoneNumber] = useState('')
  const [password, setPassword] = useState('')
  const [dateOfBirth, setDateOfBirth] = useState('')
  const [gender, setGender] = useState<'male' | 'female' | ''>('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!gender) { setError('Please select a gender.'); return }
    setSubmitting(true)
    setError(null)
    try {
      const user = await authApi.registerClient({
        googleId, password, email, fullName,
        phoneNumber, profileImageUrl: null,
        dateOfBirth, gender,
      })
      await completeSession(user)
      navigate('/client/home', { replace: true })
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Registration failed. Try again.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div className="app-shell">
      <TopHeader title="Join as a Client" />
      {error && <ErrorBanner message={error} />}
      <form onSubmit={handleSubmit} className="px-5 pt-2 space-y-4 flex-1 pb-6">
        <TextField label="Full name" required value={fullName} onChange={(e) => setFullName(e.target.value)} placeholder="Mona Ali" />
        <TextField label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <TextField label="Phone number" required value={phoneNumber} onChange={(e) => setPhoneNumber(e.target.value)} placeholder="01012345678" />
        <TextField label="Date of birth" type="date" required value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
        <SelectField label="Gender" required value={gender} onChange={(e) => setGender(e.target.value as 'male' | 'female')}>
          <option value="">Select gender…</option>
          <option value="male">Male</option>
          <option value="female">Female</option>
        </SelectField>
        <PasswordField label="Password" required value={password} onChange={setPassword} />
        <div className="pt-4">
          <Button type="submit" fullWidth disabled={submitting}>
            {submitting ? 'Creating account…' : 'Create account'}
          </Button>
        </div>
      </form>
    </div>
  )
}
