import { api } from './client'
import type { LoginRequest, PasswordLoginRequest, RegisterClientRequest, RegisterCoachRequest, UserResponse } from '../types'

export const authApi = {
  registerClient: (req: RegisterClientRequest) =>
    api.post<UserResponse>('/api/auth/register/client', req),

  registerCoach: (req: RegisterCoachRequest) =>
    api.post<UserResponse>('/api/auth/register/coach', req),

  // 404 (ApiError with status 404) means "not registered yet" - callers
  // should catch that specifically and redirect to registration.
  login: (req: LoginRequest) =>
    api.post<UserResponse>('/api/auth/login', req),

  // 409 means "incorrect email or password" - deliberately the same
  // message for both cases (see backend AuthServiceImpl), so don't try to
  // show a more specific error than that.
  loginWithPassword: (req: PasswordLoginRequest) =>
    api.post<UserResponse>('/api/auth/login/password', req),
}
