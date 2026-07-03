import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { FLLogo } from '../../components/Logo'
import { TextField, TextArea, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { authApi } from '../../api/auth'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import type { Specialty } from '../../types'

export function RegisterCoach() {
  const navigate = useNavigate()
  const { googleId, completeSession } = useAuth()

  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [phoneNumber, setPhoneNumber] = useState('')
  const [password, setPassword] = useState('')
  const [dateOfBirth, setDateOfBirth] = useState('')
  const [gender, setGender] = useState<'male' | 'female' | ''>('')
  const [city, setCity] = useState('')
  const [bio, setBio] = useState('')
  const [experienceYears, setExperienceYears] = useState('')
  const [experienceDescription, setExperienceDescription] = useState('')
  const [offersOnline, setOffersOnline] = useState(false)
  const [certFile, setCertFile] = useState<File | null>(null)
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  useEffect(() => {
    specialtiesApi.listActive().then(setSpecialties).catch(() => {})
  }, [])

  async function readFileAsBase64(file: File): Promise<string> {
    return new Promise((res, rej) => {
      const reader = new FileReader()
      reader.onload = () => res((reader.result as string).split(',')[1])
      reader.onerror = rej
      reader.readAsDataURL(file)
    })
  }

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    if (!gender) { setError('Please select a gender.'); return }
    setSubmitting(true)
    setError(null)
    try {
      const certificationPdf = certFile ? await readFileAsBase64(certFile) : null
      const user = await authApi.registerCoach({
        googleId, password, email, fullName, phoneNumber,
        profileImageUrl: null, dateOfBirth, gender,
        bio: bio || null,
        experienceYears: experienceYears ? Number(experienceYears) : null,
        experienceDescription: experienceDescription || null,
        certificationPdf,
        isIndependent: true,
        offersOnline,
        city: city || null,
      })
      await completeSession(user)
      navigate('/coach/home', { replace: true })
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
        <h1 className="text-xl font-bold text-ink-900">Join as a Coach</h1>
        <p className="text-sm text-ink-500 mt-1">Your account will be reviewed before activation</p>
      </div>

      {error && <div className="px-5"><ErrorBanner message={error} /></div>}

      <form onSubmit={handleSubmit} className="px-5 space-y-4 flex-1 pb-6">
        {/* Personal */}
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
        <TextField label="City" value={city} onChange={(e) => setCity(e.target.value)} />

        {/* Professional */}
        <div className="grid grid-cols-2 gap-3">
          <TextField
            label="Years of experience"
            type="number"
            min={0}
            value={experienceYears}
            onChange={(e) => setExperienceYears(e.target.value)}
          />
          <div>
            <span className="text-sm font-medium text-ink-700 block mb-1.5">Specialties</span>
            <p className="text-xs text-ink-500 mt-1">Set from your profile after approval.</p>
          </div>
        </div>

        <TextArea
          label="Experience description"
          value={experienceDescription}
          onChange={(e) => setExperienceDescription(e.target.value)}
        />

        <TextArea
          label="Bio (1–2 sentences — what you can do for clients)"
          value={bio}
          onChange={(e) => setBio(e.target.value)}
        />

        {/* Certification */}
        <label className="block">
          <span className="text-sm font-medium text-ink-700 mb-1.5 block">
            Certification PDF <span className="text-ink-400 font-normal">(optional)</span>
          </span>
          <input
            type="file"
            accept=".pdf"
            onChange={(e) => setCertFile(e.target.files?.[0] ?? null)}
            className="text-sm text-ink-700"
          />
          {certFile && <p className="text-xs text-teal-600 mt-1">✓ {certFile.name} selected</p>}
        </label>

        {/* Online toggle */}
        <label className="flex items-center gap-2 text-sm text-ink-700">
          <input
            type="checkbox"
            checked={offersOnline}
            onChange={(e) => setOffersOnline(e.target.checked)}
            className="w-4 h-4 accent-teal-600"
          />
          I offer online sessions
        </label>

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
