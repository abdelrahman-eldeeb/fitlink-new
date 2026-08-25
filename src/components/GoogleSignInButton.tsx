import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { GOOGLE_CLIENT_ID, isGoogleConfigured, loadGoogleIdentity } from '../lib/googleIdentity'

type Props = {
  /** Receives the raw Google ID token. Send it straight to the backend —
   *  nothing in it means anything until the server has verified it. */
  onCredential: (idToken: string) => void
  onError?: (message: string) => void
  disabled?: boolean
}

/** GIS rejects widths above this and silently falls back to a default. */
const GIS_MAX_WIDTH = 400

/**
 * Renders Google's own Sign in with Google button.
 *
 * WHY GOOGLE'S BUTTON RATHER THAN THE APP'S OWN STYLED ONE. Google's
 * branding terms require their button for this flow, and it also carries
 * the correct accessible name in whatever locale the user has. `shape:
 * 'pill'` gets it close enough to the app's pill buttons to sit beside
 * them.
 *
 * Renders nothing when no client id is configured — see NotConfigured in
 * Login for what the caller shows instead. A button that can only fail
 * is worse than no button.
 */
export function GoogleSignInButton({ onCredential, onError, disabled }: Props) {
  const { i18n } = useTranslation()
  const containerRef = useRef<HTMLDivElement>(null)
  const [failed, setFailed] = useState(false)

  /*
   * Both callbacks live in refs and neither is an effect dependency.
   * They are passed as inline arrows by the caller, so their identity
   * changes on EVERY render — as dependencies they re-ran the effect
   * each time, and because renderButton appends rather than replaces,
   * that stacked up a fresh Google button on every keystroke in the
   * form below it.
   */
  const onCredentialRef = useRef(onCredential)
  onCredentialRef.current = onCredential
  const onErrorRef = useRef(onError)
  onErrorRef.current = onError

  useEffect(() => {
    if (!isGoogleConfigured()) return
    let cancelled = false

    loadGoogleIdentity()
      .then(() => {
        const container = containerRef.current
        if (cancelled || !container || !window.google) return

        // Belt and braces against the duplicate-button problem above:
        // language changes legitimately re-run this effect, and GIS
        // appends into whatever is already here.
        container.innerHTML = ''

        window.google.accounts.id.initialize({
          client_id: GOOGLE_CLIENT_ID,
          callback: (response) => onCredentialRef.current(response.credential),
          // No One Tap auto-select: signing someone in the instant a page
          // loads, without them asking, is a surprise on a shared device.
          auto_select: false,
          cancel_on_tap_outside: true,
        })
        window.google.accounts.id.renderButton(container, {
          type: 'standard',
          theme: 'outline',
          size: 'large',
          text: 'continue_with',
          shape: 'pill',
          width: Math.min(container.offsetWidth || 320, GIS_MAX_WIDTH),
          locale: i18n.language,
        })
      })
      .catch(() => {
        if (cancelled) return
        setFailed(true)
        // A blocked or offline script is a normal condition, not a bug —
        // the caller still has email + password to fall back on.
        onErrorRef.current?.('google.unavailable')
      })

    return () => { cancelled = true }
  }, [i18n.language])

  if (!isGoogleConfigured() || failed) return null

  return (
    <div
      ref={containerRef}
      className={`w-full flex justify-center ${disabled ? 'pointer-events-none opacity-60' : ''}`}
      /* GIS renders an iframe-backed button here; height is reserved so
         the form below doesn't jump once it paints. */
      style={{ minHeight: 44 }}
    />
  )
}
