import { useEffect, useState } from 'react'
import { TopHeader } from '../../components/TopHeader'
import { Card } from '../../components/Card'
import { Button } from '../../components/Button'
import { TextField, SelectField } from '../../components/Fields'
import { ErrorBanner, Spinner } from '../../components/Spinner'
import { useAuth } from '../../context/AuthContext'
import { usersApi } from '../../api/users'
import { ApiError } from '../../api/client'

export function ClientEditProfile() {
  const { user } = useAuth()
  const [gender, setGender] = useState('')
  const [dateOfBirth, setDateOfBirth] = useState('')
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState<string | null>(null)
  const [saving, setSaving] = useState(false)
  const [saved, setSaved] = useState(false)

  useEffect(() => {
    if (!user) return
    usersApi.getClientProfile(user.id).then((p) => {
      setGender(p.gender ?? '')
      setDateOfBirth(user.dateOfBirth ?? '')
    }).finally(() => setLoading(false))
  }, [user])

  async function handleSave(e: React.FormEvent) {
    e.preventDefault()
    if (!user) return
    setSaving(true)
    setError(null)
    try {
      await Promise.all([
        usersApi.updateBasicProfile(user.id, { dateOfBirth: dateOfBirth || null }),
        usersApi.updateClientProfile(user.id, { gender: gender || null }),
      ])
      setSaved(true)
      setTimeout(() => setSaved(false), 2000)
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not save profile.')
    } finally {
      setSaving(false)
    }
  }

  if (loading) return <Spinner />

  return (
    <div>
      <TopHeader title="My Profile" />
      <div className="px-5 space-y-4 pb-6">
        <Card className="flex items-center gap-4">
          <div className="w-14 h-14 rounded-full bg-teal-100 flex items-center justify-center text-xl font-bold text-teal-700 flex-shrink-0">
            {user?.fullName.charAt(0)}
          </div>
          <div className="flex-1 min-w-0">
            <p className="font-semibold text-ink-900 truncate">{user?.fullName}</p>
            <p className="text-sm text-ink-500 truncate">{user?.email}</p>
          </div>
        </Card>

        {error && <ErrorBanner message={error} />}

        <Card>
          <p className="font-semibold text-ink-900 mb-3">Edit details</p>
          <form onSubmit={handleSave} className="space-y-3">
            <TextField
              label="Date of birth"
              type="date"
              value={dateOfBirth}
              onChange={(e) => setDateOfBirth(e.target.value)}
            />
            <SelectField label="Gender" value={gender} onChange={(e) => setGender(e.target.value)}>
              <option value="">Prefer not to say</option>
              <option value="male">Male</option>
              <option value="female">Female</option>
            </SelectField>
            <Button type="submit" fullWidth disabled={saving}>
              {saved ? 'Saved ✓' : saving ? 'Saving…' : 'Save Changes'}
            </Button>
          </form>
        </Card>
      </div>
    </div>
  )
}
