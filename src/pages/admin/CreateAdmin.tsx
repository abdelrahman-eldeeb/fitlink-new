import { useState } from 'react'
import { CheckCircle2 } from 'lucide-react'
import { useNavigate } from 'react-router-dom'
import { TopHeader } from '../../components/TopHeader'
import { TextField } from '../../components/Fields'
import { PasswordField } from '../../components/PasswordField'
import { Button } from '../../components/Button'
import { ErrorBanner } from '../../components/Spinner'
import { useToast } from '../../components/Toast'
import { adminAccountsApi } from '../../api/adminAccounts'
import { ApiError } from '../../api/client'

export function AdminCreateAdmin() {
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const { showToast } = useToast()
  const [password, setPassword] = useState('')
  const [fullName, setFullName] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const [done, setDone] = useState(false)

  async function handleSubmit(e: React.FormEvent) {
    e.preventDefault()
    setSubmitting(true)
    setError(null)
    try {
      await adminAccountsApi.createAdmin({ email, password, fullName })
      showToast('Admin account created')
      setDone(true)
      setEmail(''); setPassword(''); setFullName('')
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
          <div className="bg-surface-tint-1 border border-border-brand-subtle rounded-xl px-4 py-3 mb-4 text-brand text-sm font-medium
                          inline-flex items-center gap-2 w-full">
            <CheckCircle2 className="w-4 h-4 flex-shrink-0" /> Admin account created. They can log in at /login immediately.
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
          <Button type="submit" fullWidth loading={submitting}>
            {submitting ? 'Creating…' : 'Create Admin Account'}
          </Button>
        </form>
      </div>
    </div>
  )
}
