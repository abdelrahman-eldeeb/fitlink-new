import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { TextField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { adminAccountsApi } from '../../api/adminAccounts'
import { ApiError } from '../../api/client'

export function AdminCreateAdmin() {
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [password, setPassword] = useState('')
  const [fullName, setFullName] = useState('')
  const [phoneNumber, setPhoneNumber] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [done, setDone] = useState(false)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      await adminAccountsApi.createAdmin({
        email, password, fullName,
        phoneNumber: phoneNumber || null,
      })
      setDone(true)
      setEmail(''); setPassword(''); setFullName(''); setPhoneNumber('')
    } catch (err) {
      setError(err instanceof ApiError ? err.message : 'Could not create admin.')
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <div>
      <TopHeader title="Create Admin" subtitle="New admin accounts bypass the normal registration flow" />
      <div className="px-5">
        {error && <ErrorBanner message={error} />}
        {done && (
          <div className="bg-teal-50 border border-teal-100 rounded-xl px-4 py-3 mb-4 text-teal-700 text-sm font-medium">
            ✓ Admin account created. They can log in at /login immediately.
          </div>
        )}
        <form onSubmit={handleSubmit} className="space-y-4">
          <TextField
            label="Full name"
            required
            value={fullName}
            onChange={e => setFullName(e.target.value)}
            placeholder="Admin Name"
          />
          <TextField
            label="Email"
            type="email"
            required
            value={email}
            onChange={e => setEmail(e.target.value)}
          />
          <TextField
            label="Phone number (optional)"
            value={phoneNumber}
            onChange={e => setPhoneNumber(e.target.value)}
            placeholder="01012345678"
          />
          <PasswordField
            label="Password"
            required
            value={password}
            onChange={setPassword}
          />
          <p className="text-xs text-ink-500">
            No DOB, gender, or approval needed — admin accounts are created
            directly by existing admins, not through the public registration flow.
          </p>
          <Button type="submit" fullWidth disabled={submitting}>
            {submitting ? 'Creating…' : 'Create Admin Account'}
          </Button>
        </form>
      </div>
    </div>
  )
}
