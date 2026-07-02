import { Navigate } from 'react-router-dom'
import { useAuth } from '../context/AuthContext'
import { Spinner } from './Spinner'
import type { UserRole } from '../types'

export function ProtectedRoute({ role, children }: { role: UserRole; children: React.ReactNode }) {
  const { user, loading } = useAuth()

  if (loading) return <Spinner />
  if (!user) return <Navigate to="/welcome" replace />
  if (user.role !== role) return <Navigate to="/welcome" replace />

  return <>{children}</>
}
