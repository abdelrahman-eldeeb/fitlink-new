/**
 * Where Back goes when there is nowhere to go back to.
 *
 * Back is history first: the screen the user actually came from. But a page
 * opened from a notification, a shared link, a bookmark or a fresh tab has no
 * FitLink screen behind it, and `navigate(-1)` there left the app (a fresh tab
 * went to Chrome's New Tab page) — in the store app it would do nothing. For
 * those cases each screen has a parent: the screen that normally links to it,
 * read off the app's own links (audit 2026-09-17), not "home" for everything.
 *
 * Rules are tried in order; the first match wins. A path no rule knows falls
 * back to its role's home, and outside every role area to Welcome.
 */

type Rule = [RegExp, (m: RegExpExecArray) => string]

const RULES: Rule[] = [
  // ── sign-in and sign-up ────────────────────────────────────────────────
  [/^\/(login|register\/[^/]+)$/, () => '/welcome'],
  [/^\/(forgot-password|reset-password)$/, () => '/login'],

  // ── client ─────────────────────────────────────────────────────────────
  [/^\/client\/coach\/(\d+)\/(book|confirm)$/, m => `/client/coach/${m[1]}`],
  [/^\/client\/coach\/\d+$/, () => '/client/explore'],
  [/^\/client\/gym\/(\d+)\/tour$/, m => `/client/gym/${m[1]}`],
  [/^\/client\/gym\/\d+$/, () => '/client/explore'],
  [/^\/client\/package-pay\/(\d+)\/\d+$/, m => `/client/coach/${m[1]}`],
  [/^\/client\/(pay|booking-confirmed)\/\d+$/, () => '/client/bookings'],
  [/^\/client\/class-pay\/\d+$/, () => '/client/explore'],
  [/^\/client\/perks$/, () => '/client/referrals'],
  [/^\/client\/messages\/\d+$/, () => '/client/messages'],
  // Grouped under a Profile entry (2026-10-02): diet in My Progress, the
  // three balances in Wallet, the package inbox in My bundles; My passes is
  // opened from Home.
  [/^\/client\/(diet|grocery)$/, () => '/client/health'],
  [/^\/client\/(tokens|credit|referrals)$/, () => '/client/wallet'],
  [/^\/client\/messages$/, () => '/client/packages'],
  [/^\/client\/passes$/, () => '/client/home'],
  // Everything else under the client is a Profile menu entry.
  [/^\/client\/(health|reports|packages|memberships|inquiries|wallet|edit-profile)$/,
    () => '/client/profile'],

  // ── coach ──────────────────────────────────────────────────────────────
  [/^\/coach\/(scan|earnings)$/, () => '/coach/home'],
  [/^\/coach\/(browse-clients|clients\/\d+\/profile)$/, () => '/coach/clients'],
  [/^\/coach\/(bookings\/\d+\/plan|classes)$/, () => '/coach/bookings'],
  [/^\/coach\/gyms\/(\d+)\/tour$/, m => `/coach/gyms/${m[1]}`],
  [/^\/coach\/gyms\/\d+$/, () => '/coach/hiring'],
  [/^\/coach\/packages$/, () => '/coach/availability'],
  [/^\/coach\/messages\/\d+$/, () => '/coach/messages'],
  [/^\/coach\/messages$/, () => '/coach/clients'],
  [/^\/coach\/(templates|diet-plans|grocery-lists|penalty-pay)$/, () => '/coach/profile'],

  // ── gym ────────────────────────────────────────────────────────────────
  [/^\/gym\/(scan|revenue|attendance)$/, () => '/gym/home'],
  [/^\/gym\/coaches\/(\d+)\/bookings$/, m => `/gym/coaches/${m[1]}`],
  [/^\/gym\/(browse-coaches|coaches\/\d+)$/, () => '/gym/coaches'],
  [/^\/gym\/clients\/\d+\/profile$/, () => '/gym/memberships'],
  // Coach setup moved under Coaches (owner, 2026-10-03): packages open from a
  // roster card, the gym-wide settings from the Manage tab. Tour and penalty
  // pay stay on Profile.
  [/^\/gym\/packages$/, () => '/gym/coaches'],
  [/^\/gym\/(pending-assignments|pricing|payout)$/, () => '/gym/coaches?tab=manage'],
  [/^\/gym\/(tour|penalty-pay)$/, () => '/gym/profile'],

  // ── admin: every page off the tab bar is opened from the dashboard ─────
  [/^\/admin\/.+$/, () => '/admin/dashboard'],
]

const ROLE_HOME: Record<string, string> = {
  client: '/client/home',
  coach: '/coach/home',
  gym: '/gym/home',
  admin: '/admin/dashboard',
}

/** The screen Back leads to when the history has no FitLink screen to return to. */
export function parentOf(pathname: string): string {
  const path = pathname.length > 1 ? pathname.replace(/\/+$/, '') : pathname
  for (const [pattern, to] of RULES) {
    const m = pattern.exec(path)
    if (m) return to(m)
  }
  const area = /^\/(client|coach|gym|admin)(\/|$)/.exec(path)?.[1]
  return area ? ROLE_HOME[area] : '/welcome'
}

/**
 * Whether there is a FitLink screen behind this one in this tab.
 *
 * React Router's browser history numbers its entries in `history.state.idx`,
 * starting at 0 for the entry the app was opened on. The number survives a
 * reload, so refreshing a page reached in-app still counts as having history;
 * a page opened from outside is 0 however many sites the tab visited before.
 */
export function hasInAppHistory(): boolean {
  const idx = (window.history.state as { idx?: unknown } | null)?.idx
  return typeof idx === 'number' && idx > 0
}
