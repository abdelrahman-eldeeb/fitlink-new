import { api, setAuthToken } from './client'
import type {
  AccountStatusResponse, AppealResponse, AuthenticatedResponse, GoogleSignInResponse, LinkGoogleRequest, PasswordLoginRequest,
  RegisterClientRequest, RegisterCoachRequest, SessionSummaryResponse, UserResponse,
} from '../types'

/**
 * Takes the token out of a sign-in response and hands back just the user.
 *
 * <p>Every way of signing in — password, registration, Google — ends here, so
 * there is exactly one line in the app that decides a token has been accepted.
 * Returning the bare user is what lets the six existing call sites stay as they
 * were: they never wanted the token, only the person.
 */
function adoptSession(response: AuthenticatedResponse): UserResponse {
  setAuthToken(response.token)
  return response.user
}

export const authApi = {
  registerClient: (req: RegisterClientRequest) =>
    api.post<AuthenticatedResponse>('/api/auth/register/client', req).then(adoptSession),

  registerCoach: (req: RegisterCoachRequest) =>
    api.post<AuthenticatedResponse>('/api/auth/register/coach', req).then(adoptSession),

  // 409 means "incorrect email or password" - deliberately the same
  // message for both cases (see backend AuthServiceImpl), so don't try to
  // show a more specific error than that.
  loginWithPassword: (req: PasswordLoginRequest) =>
    api.post<AuthenticatedResponse>('/api/auth/login/password', req).then(adoptSession),

  // Real Google sign-in: post the ID token, the backend verifies it
  // against Google's keys. Always 200 on a valid token - the three
  // outcomes (SUCCESS / LINK_REQUIRED / REGISTRATION_REQUIRED) are all
  // normal results in the body, so branch on `outcome`, not on status.
  // A 409 means the token itself was rejected.
  googleSignIn: (idToken: string) =>
    api.post<GoogleSignInResponse>('/api/auth/google', { idToken }),

  // Completes LINK_REQUIRED. Needs the existing account's password -
  // the backend will not attach a Google identity to an account on the
  // strength of a matching email alone.
  linkGoogle: (req: LinkGoogleRequest) =>
    api.post<UserResponse>('/api/auth/google/link', req),

  /**
   * Exchanges a verified Google identity for a session.
   *
   * <p>A second call rather than a token folded into googleSignIn's response,
   * because that response has three possible outcomes and only one of them
   * means "signed in". Only the success and link paths reach this.
   */
  googleSession: (idToken: string) =>
    api.post<AuthenticatedResponse>('/api/auth/google/session', { idToken }).then(adoptSession),

  /** Who the SERVER says you are. Called on boot instead of trusting the copy
   *  of the user in localStorage, which anyone with dev tools can edit — and
   *  it is also how a tab discovers its session was revoked while it was
   *  closed. */
  me: () => api.get<UserResponse>('/api/auth/me'),

  logout: () => api.post<void>('/api/auth/logout', {}),

  /** Suspended or not, until when, why, and whether the QR scanner is on. One
   *  of the few calls a suspended coach's or gym's session may make. */
  accountStatus: () => api.get<AccountStatusResponse>('/api/auth/account-status'),

  /** This account's suspension appeals, newest first — status and admin's reply
   *  included (owner decision 2026-09-20). Reachable from a suspended session. */
  suspensionAppeals: () => api.get<AppealResponse[]>('/api/auth/suspension-appeals'),

  /** Appeal the suspension. One open at a time; up to 1,000 characters. */
  submitSuspensionAppeal: (text: string) =>
    api.post<AppealResponse>('/api/auth/suspension-appeals', { text }),

  /** Everywhere this account is signed in. Carries no tokens — only when, and
   *  roughly from where, which is what makes an entry you do not recognise
   *  recognisable. */
  sessions: () => api.get<SessionSummaryResponse[]>('/api/auth/sessions'),

  /**
   * Sign out of every device, this one included.
   *
   * <p>Not sparing the current session is the point rather than an oversight:
   * this is what somebody reaches for when they think another person has their
   * password, and the device in their hand is the one they trust least. Use
   * `logoutEverywhere` on the auth context rather than calling this directly —
   * the local session has to be cleared too, and the context owns that.
   */
  logoutAll: () => api.post<void>('/api/auth/logout-all', {}),
}
