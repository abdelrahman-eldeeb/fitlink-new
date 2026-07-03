import { useEffect } from 'react'
import { useNavigate, Link } from 'react-router-dom'
import { useAuth } from '../../context/AuthContext'
import { Spinner } from '../../components/Spinner'
import { FLLogo } from '../../components/Logo'
import { ProfileIcon, BuildingIcon, BriefcaseIcon } from '../../components/Icons'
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

  useEffect(() => {
    if (!loading && user) {
      navigate(ROLE_HOME[user.role], { replace: true })
    }
  }, [loading, user, navigate])

  if (loading) return <Spinner />

  return (
    <div className="app-shell px-6 pt-12 pb-10 flex flex-col">
      {/* Header */}
      <div className="flex flex-col items-center text-center mb-10">
        <FLLogo size={72} className="mb-5" />
        <h1 className="text-3xl font-extrabold text-ink-900 tracking-tight">FitLink</h1>
        <p className="text-ink-500 mt-3 text-sm max-w-xs leading-relaxed">
          Connect with certified coaches and premium gyms across Alexandria.
          Book sessions, track progress, transform your lifestyle.
        </p>
      </div>

      {/* Role tiles */}
      <div className="flex-1 flex flex-col justify-end space-y-3">
        <p className="text-center text-xs font-semibold text-ink-500 uppercase tracking-wider mb-1">
          Join as
        </p>

        <Link to="/register/client">
          <RoleTile
            icon={<ProfileIcon size={22} active />}
            title="Client"
            subtitle="Find coaches & gyms, book sessions"
          />
        </Link>

        <Link to="/register/coach">
          <RoleTile
            icon={<BriefcaseIcon size={22} active />}
            title="Coach"
            subtitle="Get hired, manage clients & plans"
          />
        </Link>

        <Link to="/register/gym">
          <RoleTile
            icon={<BuildingIcon size={22} active />}
            title="Gym Manager"
            subtitle="List your gym, hire coaches, run classes"
          />
        </Link>

        <div className="pt-4 text-center">
          <span className="text-sm text-ink-500">Already have an account? </span>
          <Link to="/login" className="text-sm font-semibold text-teal-600">
            Log in
          </Link>
        </div>
      </div>
    </div>
  )
}

function RoleTile({
  icon,
  title,
  subtitle,
}: {
  icon: React.ReactNode
  title: string
  subtitle: string
}) {
  return (
    <div className="flex items-center gap-4 p-4 rounded-card bg-white shadow-card border border-ink-100 hover:border-teal-400 hover:shadow-card-md transition-all">
      <div className="w-11 h-11 rounded-2xl bg-teal-50 flex items-center justify-center flex-shrink-0">
        {icon}
      </div>
      <div>
        <p className="font-semibold text-ink-900">{title}</p>
        <p className="text-xs text-ink-500 mt-0.5">{subtitle}</p>
      </div>
      <div className="ml-auto">
        <svg width="16" height="16" viewBox="0 0 24 24" fill="none" stroke="#CBD5E1"
          strokeWidth="2" strokeLinecap="round" strokeLinejoin="round">
          <path d="M9 18l6-6-6-6" />
        </svg>
      </div>
    </div>
  )
}
