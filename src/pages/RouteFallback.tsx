import { Link, isRouteErrorResponse, useRouteError } from 'react-router-dom'
import { useTranslation } from 'react-i18next'
import { Compass, TriangleAlert } from 'lucide-react'
import { useAuth } from '../context/AuthContext'
import { buttonClass } from '../components/Button'

/**
 * What a client sees instead of React Router's developer screen.
 *
 * <p>Two things used to reach the raw "Unexpected Application Error! 💿 Hey
 * developer 👋" panel: any URL no route matched, and any error thrown while
 * rendering. Both showed a stack trace and a message written for whoever built
 * the app, to somebody who only mistyped an address or hit a bad response.
 *
 * <p>The way out is role-aware. "Go home" means a different screen for a
 * client, a coach, a gym manager and an admin, and means "sign in" for someone
 * with no session at all — a dead end with a link back to a page they cannot
 * open is still a dead end.
 */

/** Where "home" is for whoever is looking at this. */
function useHome(): { to: string; labelKey: string } {
  const { user } = useAuth()
  switch (user?.role) {
    case 'CLIENT':      return { to: '/client/home',      labelKey: 'notFound.goHome' }
    case 'COACH':       return { to: '/coach/home',       labelKey: 'notFound.goHome' }
    case 'GYM_MANAGER': return { to: '/gym/home',         labelKey: 'notFound.goHome' }
    case 'ADMIN':       return { to: '/admin/dashboard',  labelKey: 'notFound.goHome' }
    // No session: home is the front door, not a page that would bounce them.
    default:            return { to: '/welcome',          labelKey: 'notFound.goSignIn' }
  }
}

function Fallback({ icon, title, description }: {
  icon: React.ReactNode
  title: string
  description: string
}) {
  const { t } = useTranslation()
  const home = useHome()
  return (
    <div className="min-h-[70vh] flex flex-col items-center justify-center text-center px-6 py-12">
      <div className="w-14 h-14 rounded-2xl bg-surface-tint-1 flex items-center justify-center mb-4">
        {icon}
      </div>
      <h1 className="text-lg font-semibold text-ink-900">{title}</h1>
      <p className="text-sm text-ink-500 mt-1.5 max-w-[34ch]">{description}</p>
      <div className="mt-6 w-full max-w-[260px]">
        {/* buttonClass is written for <button>, which centres its own text.
            On a Link the flex centring has to be added — same as EmptyState. */}
        <Link to={home.to}
          className={`${buttonClass({ fullWidth: true })} inline-flex items-center justify-center`}>
          {t(home.labelKey)}
        </Link>
      </div>
    </div>
  )
}

/** The `path: '*'` element — a URL that matched no route. */
export function NotFound() {
  const { t } = useTranslation()
  return (
    <Fallback
      icon={<Compass className="w-7 h-7 text-brand" />}
      title={t('notFound.title')}
      description={t('notFound.body')}
    />
  )
}

/**
 * The `errorElement` — something threw while rendering or loading.
 *
 * <p>A 404 thrown as a route response still reads as "page not found" rather
 * than as a fault, because to the person looking at it that is what it is.
 * Anything else is ours, so it says so plainly and does not ask them to
 * interpret a stack trace. The detail still reaches the console for whoever
 * is debugging.
 */
export function RouteError() {
  const { t } = useTranslation()
  const error = useRouteError()

  if (isRouteErrorResponse(error) && error.status === 404) return <NotFound />

  // Not shown on screen — the person reading it can't act on a stack trace,
  // but a developer opening the console can.
  console.error('Route error:', error)

  return (
    <Fallback
      icon={<TriangleAlert className="w-7 h-7 text-brand" />}
      title={t('routeError.title')}
      description={t('routeError.body')}
    />
  )
}
