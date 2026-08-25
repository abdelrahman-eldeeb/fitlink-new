import { Navigate } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { useAuth } from '../context/AuthContext'
import { Spinner } from './Spinner'
import type { UserRole } from '../types'

export function ProtectedRoute({ role, children }: { role: UserRole; children: React.ReactNode }) {
  const { t } = useTranslation()
  const { user, loading } = useAuth()

  // Session restore hits the backend, so it can outrun a bare ring; the
  // 300ms delay keeps a fast restore from flashing one at all.
  if (loading) return <Spinner delayMs={300} label={t('common.checkingSession')} />
  if (!user) return <Navigate to="/welcome" replace />
  if (user.role !== role) return <Navigate to="/welcome" replace />

  return <>{children}</>
}
