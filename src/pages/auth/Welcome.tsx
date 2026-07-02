import { useEffect } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { Spinner } from '../../components/Spinner'
import type { UserRole } from '../../types'

const ROLE_HOME: Record<UserRole, string> = {
  CLIENT: '/client/home',
  COACH: '/coach/home',
  GYM_MANAGER: '/gym/home',
  ADMIN: '/admin/dashboard',
}

export function Welcome() {
  const { user, loading } = useAuth()
  const navigate = useNavigate()

  // If loginOrCheckSession (run once on app load by AuthProvider) already
  // found an existing account for this device, skip straight to their
  // role's home - no need to make them tap anything.
  useEffect(() => {
    if (!loading && user) {
      navigate(ROLE_HOME[user.role], { replace: true })
    }
  }, [loading, user, navigate])

  if (loading) return <Spinner />

  return (
    <div className="app-shell px-6 pt-16 pb-10 flex flex-col">
      <div className="flex-1 flex flex-col items-center justify-center text-center">
        <div className="w-16 h-16 rounded-2xl bg-teal-600 flex items-center justify-center text-2xl font-extrabold text-white mb-5">
          F
        </div>
        <h1 className="text-2xl font-extrabold text-ink-900">FitLink</h1>
        <p className="text-ink-500 mt-2 max-w-xs">
          Connect with coaches and gyms in Alexandria - book sessions, follow your plan, track your progress.
        </p>
      </div>

      <div className="space-y-3">
        <p className="text-center text-sm text-ink-500 mb-2">I'm joining as a...</p>
        <Link to="/register/client">
          <RoleTile icon="🧍" title="Client" subtitle="Find coaches & gyms, book sessions" />
        </Link>
        <Link to="/register/coach">
          <RoleTile icon="🏋️" title="Coach" subtitle="Get hired, manage clients & plans" />
        </Link>
        <Link to="/register/gym">
          <RoleTile icon="🏢" title="Gym Manager" subtitle="List your gym, hire coaches, run classes" />
        </Link>

        <p className="text-sm text-ink-500 text-center pt-3">
          Already have an account?{' '}
          <Link to="/login" className="text-teal-700 font-semibold">
            Log in
          </Link>
        </p>
      </div>
    </div>
  )
}

function RoleTile({ icon, title, subtitle }: { icon: string; title: string; subtitle: string }) {
  return (
    <div className="flex items-center gap-3 p-4 rounded-card border border-ink-100 hover:border-teal-300 transition-colors">
      <span className="text-2xl">{icon}</span>
      <div>
        <p className="font-semibold text-ink-900">{title}</p>
        <p className="text-xs text-ink-500">{subtitle}</p>
      </div>
    </div>
  )
}
