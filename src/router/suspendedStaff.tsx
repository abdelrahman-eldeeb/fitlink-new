import { createBrowserRouter } from 'react-router-dom'
import { RouteError } from '../pages/RouteFallback'
import { SuspendedStaffHome } from '../pages/auth/SuspendedStaffHome'

/**
 * The whole app for a suspended coach or gym (owner decision 2026-09-19): the
 * restricted screen and the scanner, and nothing else.
 *
 * <p>A router of its own rather than a branch of the main one, so no role
 * layout — and none of the calls those layouts make on mount — is ever
 * mounted. The scanner keeps its usual paths, so its Back and Done land on
 * the restricted screen through the catch-all. Created only when needed, by
 * AppRouter.
 */
export function createSuspendedStaffRouter() {
  const scanner = (home: string) => () => import('../pages/qr/ScanClientQr').then(m => ({
    element: (
      <div className="app-shell">
        <div className="app-scroll flex-1 pb-2 overflow-y-auto">
          <m.ScanClientQr home={home} />
        </div>
      </div>
    ),
  }))
  return createBrowserRouter([
    { path: '/coach/scan', errorElement: <RouteError />, lazy: scanner('/coach/home') },
    { path: '/gym/scan', errorElement: <RouteError />, lazy: scanner('/gym/home') },
    { path: '*', element: <SuspendedStaffHome />, errorElement: <RouteError /> },
  ])
}
