import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { TextField, SelectField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { allFilled } from '../../lib/form'
import { authApi } from '../../api/auth'
import { specialtiesApi } from '../../api/specialties'
import { ApiError } from '../../api/client'
import type { Specialty } from '../../types'

export function RegisterClient() {
  const navigate = useNavigate()
  const [searchParams] = useSearchParams()
  const referralCode = searchParams.get('ref')
  const { googleId, completeSession } = useAuth()
  const [fullName, setFullName] = useState('')
  const [email, setEmail] = useState('')
  const [phoneNumber, setPhoneNumber] = useState('')
  const [password, setPassword] = useState('')
  const [dateOfBirth, setDateOfBirth] = useState('')
  const [gender, setGender] = useState<'male' | 'female' | ''>('')
  const [specialties, setSpecialties] = useState<Specialty[]>([])
  const [fitnessGoals, setFitnessGoals] = useState<Set<number>>(new Set())
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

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
  const complete = allFilled(fullName, email, phoneNumber, dateOfBirth, gender, password)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      const user = await authApi.registerClient({
        googleId: googleId!, password, email, fullName,
        phoneNumber, profileImageUrl: null,
        dateOfBirth, gender,
        fitnessGoalSpecialtyIds: Array.from(fitnessGoals),
        referralCode,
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
    <div className="app-page overflow-y-auto">
      <TopHeader title="Join as a Client" showBack />
      {error && <ErrorBanner message={error} />}
      {referralCode && (
        <div className="mx-5 mt-2 bg-teal-50 border border-teal-100 text-teal-700 text-xs rounded-xl px-4 py-3">
          You were invited by a friend — you'll get a welcome discount code after you sign up.
        </div>
      )}
      <form onSubmit={handleSubmit} className="px-5 pt-2 space-y-4 pb-10">
        <TextField label="Full name" required value={fullName} onChange={(e) => setFullName(e.target.value)} placeholder="Full Name" />
        <TextField label="Email" type="email" required value={email} onChange={(e) => setEmail(e.target.value)} />
        <TextField label="Phone number" required value={phoneNumber} onChange={(e) => setPhoneNumber(e.target.value)} placeholder="01012345678" />
        <TextField label="Date of birth" type="date" required value={dateOfBirth} onChange={(e) => setDateOfBirth(e.target.value)} />
        <SelectField label="Gender" required value={gender} onChange={(e) => setGender(e.target.value as 'male' | 'female')}>
          <option value="">Select gender…</option>
          <option value="male">Male</option>
          <option value="female">Female</option>
        </SelectField>
        <PasswordField label="Password" required value={password} onChange={setPassword} />

        {specialties.length > 0 && (
          <div>
            <p className="text-sm font-medium text-ink-700 mb-2">
              What are your fitness goals? (optional)
            </p>
            <p className="text-xs text-ink-500 mb-2">
              We'll use these to recommend coaches who specialize in your areas of interest.
            </p>
            <div className="flex flex-wrap gap-2">
              {specialties.map(s => (
                <button
                  key={s.id}
                  type="button"
                  onClick={() => toggleGoal(s.id)}
                  className={`px-3 py-1.5 rounded-pill text-xs font-medium border ${
                    fitnessGoals.has(s.id)
                      ? 'bg-teal-600 text-white border-teal-600'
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
            {submitting ? 'Creating account…' : 'Create account'}
          </Button>
        </div>
      </form>
    </div>
  )
}
