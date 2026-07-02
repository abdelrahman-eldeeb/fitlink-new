import { useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField } from '../../components/Fields'
import { ErrorBanner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { ApiError } from '../../api/client'

export function ClientProfile() {
  const { user, logout } = useAuth()
  const [dateOfBirth, setDateOfBirth] = useState(user?.dateOfBirth ?? '')
  const [gender, setGender] = useState('')
  const [saved, setSaved] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleSave(e: React.FormEvent) {
    e.preventDefault()
    if (!user) return
    setError(null)
    try {
      // Both fields are required before any health metric (BMR) can be
      // logged - the backend rejects logMetric() until these are set.
      if (dateOfBirth) await usersApi.updateBasicProfile(user.id, { dateOfBirth })
      if (gender) await usersApi.updateClientProfile(user.id, { gender })
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save profile.')
    }
  }

  return (
    <div>
      <TopHeader title="Profile" showBack={false} />
      <div className="px-5 space-y-4">
        <Card className="flex items-center gap-3">
          <div className="w-14 h-14 rounded-full bg-teal-100 flex items-center justify-center text-xl font-bold text-teal-700">
            {user?.fullName.charAt(0)}
          </div>
          <div>
            <p className="font-semibold text-ink-900">{user?.fullName}</p>
            <p className="text-sm text-ink-500">{user?.email}</p>
          </div>
        </Card>

        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Required for progress tracking</p>
          <form onSubmit={handleSave} className="space-y-3">
            <TextField
              label="Date of birth"
              type="date"
              value={dateOfBirth}
              onChange={(e) => setDateOfBirth(e.target.value)}
            />
            <SelectField label="Gender" value={gender} onChange={(e) => setGender(e.target.value)}>
              <option value="">Select…</option>
              <option value="male">Male</option>
              <option value="female">Female</option>
            </SelectField>
            <Button type="submit" fullWidth>
              {saved ? 'Saved ✓' : 'Save'}
            </Button>
          </form>
        </Card>

        <Button variant="ghost" fullWidth onClick={logout}>
          Sign Out
        </Button>
      </div>
    </div>
  )
}
