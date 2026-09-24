/**
 * Google Identity Services (GIS) loader.
 *
 * The browser's only job in this flow is to obtain an ID token from
 * Google and hand it to our backend. It never learns anything about the
 * account from the token itself — the token is opaque to us here, and
 * every claim inside it is verified server-side before it counts for
 * anything (see GoogleTokenVerifier on the backend). Decoding it in the
 * browser to "read the email" would be reading an unverified assertion.
 */

import { isNativeApp } from './platform'

const GIS_SRC = 'https://accounts.google.com/gsi/client'

export const GOOGLE_CLIENT_ID = import.meta.env.VITE_GOOGLE_CLIENT_ID || ''

/** False when no client id is configured, so callers can hide the button
 *  rather than render one that can only fail.
 *
 *  Also false inside the iOS app. Google refuses OAuth from an embedded web
 *  view (`disallowed_useragent`), and the app's `capacitor://localhost` origin
 *  cannot be listed as an authorised JavaScript origin anyway, so the button
 *  there could only fail. Sign-in with Google in the app needs a native SDK
 *  flow — not built. */
export function isGoogleConfigured(): boolean {
  return GOOGLE_CLIENT_ID.length > 0 && !isNativeApp()
}

let loader: Promise<void> | null = null

/** Loads the GIS script once per page, however many buttons ask for it. */
export function loadGoogleIdentity(): Promise<void> {
  if (loader) return loader

  loader = new Promise<void>((resolve, reject) => {
    if (typeof window === 'undefined') {
      reject(new Error('No window'))
      return
    }
    if (window.google?.accounts?.id) {
      resolve()
      return
    }
    const existing = document.querySelector<HTMLScriptElement>(`script[src="${GIS_SRC}"]`)
    if (existing) {
      existing.addEventListener('load', () => resolve())
      existing.addEventListener('error', () => reject(new Error('Failed to load Google Identity Services')))
      return
    }
    const script = document.createElement('script')
    script.src = GIS_SRC
    script.async = true
    script.defer = true
    script.onload = () => resolve()
    script.onerror = () => {
      // Reset so a later attempt can retry rather than being stuck with
      // a permanently rejected promise (offline on first paint, say).
      loader = null
      reject(new Error('Failed to load Google Identity Services'))
    }
    document.head.appendChild(script)
  })

  return loader
}

// Minimal typings for the parts of GIS we actually call. The official
// @types package would pull in the whole SDK surface for three methods.
declare global {
  interface Window {
    google?: {
      accounts: {
        id: {
          initialize(config: {
            client_id: string
            callback: (response: { credential: string }) => void
            auto_select?: boolean
            cancel_on_tap_outside?: boolean
            use_fedcm_for_prompt?: boolean
          }): void
          renderButton(parent: HTMLElement, options: {
            type?: 'standard' | 'icon'
            theme?: 'outline' | 'filled_blue' | 'filled_black'
            size?: 'large' | 'medium' | 'small'
            text?: 'signin_with' | 'signup_with' | 'continue_with' | 'signin'
            shape?: 'rectangular' | 'pill' | 'circle' | 'square'
            width?: number
            locale?: string
          }): void
          disableAutoSelect(): void
        }
      }
    }
  }
}
