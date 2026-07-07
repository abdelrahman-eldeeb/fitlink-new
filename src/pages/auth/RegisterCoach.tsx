import { useEffect, useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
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
    <div className="max-w-[430px] mx-auto min-h-screen bg-white overflow-y-auto">
      <TopHeader title="Join as a Coach" subtitle="Needs admin approval" />
      {error && <ErrorBanner message={error} />}
      <form onSubmit={handleSubmit} className="px-5 pt-2 space-y-4 pb-10">
        <TextField label="Full name" required value={fullName} onChange={(e) => setFullName(e.target.value)} />
        <TextField label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <TextField label="Phone number" required value={phoneNumber} onChange={(e) => setPhoneNumber(e.target.value)} placeholder="01012345678" />
        <TextField label="Date of birth" type="date" required value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
        <SelectField label="Gender" required value={gender} onChange={(e) => setGender(e.target.value as 'male' | 'female')}>
          <option value="">Select gender…</option>
          <option value="male">Male</option>
          <option value="female">Female</option>
        </SelectField>
        <TextField label="City" value={city} onChange={(e) => setCity(e.target.value)} placeholder="Alexandria" />
        <div className="grid grid-cols-2 gap-3">
          <TextField label="Years of experience" type="number" min={0} value={experienceYears} onChange={(e) => setExperienceYears(e.target.value)} />
          <label className="block">
            <span className="text-sm font-medium text-ink-700 mb-1.5 block">Specialties</span>
            <p className="text-xs text-ink-500">Set after approval on your profile page.</p>
          </label>
        </div>
        <TextArea label="Experience description" value={experienceDescription} onChange={(e) => setExperienceDescription(e.target.value)} placeholder="Certified strength & conditioning coach with 5 years coaching athletes…" />
        <TextArea label="Bio (1-2 sentences about what you can do for clients)" value={bio} onChange={(e) => setBio(e.target.value)} placeholder="I help clients build strength and confidence through evidence-based training." />
        <label className="block">
          <span className="text-sm font-medium text-ink-700 mb-1.5 block">Certification PDF (optional)</span>
          <input
            type="file" accept=".pdf"
            onChange={(e) => setCertFile(e.target.files?.[0] ?? null)}
            className="text-sm text-ink-700"
          />
          {certFile && <p className="text-xs text-teal-700 mt-1">✓ {certFile.name}</p>}
        </label>
        <label className="flex items-center gap-2 text-sm text-ink-700">
          <input type="checkbox" checked={offersOnline} onChange={(e) => setOffersOnline(e.target.checked)} className="w-4 h-4" />
          I also offer online sessions
        </label>
        <PasswordField label="Password" required value={password} onChange={setPassword} />
        <Button type="submit" fullWidth disabled={submitting}>
          {submitting ? 'Submitting…' : 'Submit for approval'}
        </Button>
      </form>
    </div>
  )
}
