// Single place that knows the backend's base URL and how to talk HTTP to
// it. Every other file in src/api/ calls through this instead of using
// fetch() directly - if auth headers or error handling ever need to
// change, this is the only file that changes.

// Empty by default, so every call is a *relative* /api/... path against
// whatever origin the page was served from. That's what makes the app work on
// a phone or through an ngrok tunnel: it used to hardcode
// http://localhost:8080, which on any device other than this Mac points the
// request at that device itself. Vite's dev-server proxy (see vite.config.ts)
// forwards /api to the real backend, so there is one origin and no CORS.
//
// Set VITE_API_BASE_URL to talk to a backend on a different origin — the
// frontend-verify launch config uses it to reach port 8081.
const BASE_URL = import.meta.env.VITE_API_BASE_URL || ''

// Exported for the few call sites (PDF export links) that need a direct URL
// rather than a fetch() call - e.g. an <a href> download link.
export const API_BASE_URL = BASE_URL

export class ApiError extends Error {
  status: number
  body: unknown

  constructor(status: number, message: string, body: unknown) {
    super(message)
    this.status = status
    this.body = body
  }
}

async function request<T>(path: string, options: RequestInit = {}): Promise<T> {
  const response = await fetch(`${BASE_URL}${path}`, {
    ...options,
    headers: {
      'Content-Type': 'application/json',
      ...options.headers,
    },
  })

  // 204 No Content - nothing to parse, several PATCH/DELETE endpoints
  // return this on success (e.g. deactivate plan, close position).
  if (response.status === 204) {
    return undefined as T
  }

  const text = await response.text()
  const data = text ? JSON.parse(text) : null

  if (!response.ok) {
    // Matches GlobalExceptionHandler's ErrorResponse shape on the backend:
    // { status, error, message, timestamp }
    const message = data?.message || `Request failed with status ${response.status}`
    throw new ApiError(response.status, message, data)
  }

  return data as T
}

export const api = {
  get: <T>(path: string) => request<T>(path, { method: 'GET' }),
  post: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'POST', body: body !== undefined ? JSON.stringify(body) : undefined }),
  patch: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'PATCH', body: body !== undefined ? JSON.stringify(body) : undefined }),
  put: <T>(path: string, body?: unknown) =>
    request<T>(path, { method: 'PUT', body: body !== undefined ? JSON.stringify(body) : undefined }),
  delete: <T>(path: string) => request<T>(path, { method: 'DELETE' }),
}
