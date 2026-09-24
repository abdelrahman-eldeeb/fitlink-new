import { defineConfig, loadEnv } from 'vite'
import react from '@vitejs/plugin-react'

// Set TUNNEL=1 when serving through ngrok. It only changes where the HMR
// client dials back to — everything else below is the same either way.
const throughTunnel = process.env.TUNNEL === '1'

/**
 * `vite build --mode ios` (npm run build:ios) makes the bundle the iOS app
 * ships, reading .env.ios / .env.ios.local on top of .env / .env.local.
 *
 * The app's page lives at capacitor://localhost, so the relative /api default
 * reaches nothing, and iOS App Transport Security refuses plain-http hosts. A
 * build without an https API address could only produce an app that fails
 * every request, so it stops here instead.
 */
function checkIosEnv(mode: string) {
  if (mode !== 'ios') return
  const api = loadEnv(mode, process.cwd(), 'VITE_').VITE_API_BASE_URL || ''
  if (!api.startsWith('https://')) {
    throw new Error(
      `VITE_API_BASE_URL must be an https:// origin for the iOS build (got "${api}"). ` +
      'Put the Cloudflare Tunnel URL in .env.ios.local — see .env.example.')
  }
}

export default defineConfig(({ mode }) => {
  checkIosEnv(mode)
  return {
    plugins: [react()],
    server: {
      // Listen on every interface, not just loopback, so a phone on the same
      // Wi-Fi (or an ngrok tunnel) can reach the dev server at all.
      host: true,
      port: 5173,

      // Vite 5.4.12+ rejects requests whose Host header it doesn't recognise.
      // An ngrok tunnel arrives as <random>.ngrok-free.app, so the whole domain
      // is allowed rather than one throwaway subdomain. localhost and bare IPs
      // are allowed by Vite regardless, so LAN access still works.
      allowedHosts: ['.ngrok-free.app', '.ngrok-free.dev', '.ngrok.app', '.ngrok.io'],

      // The tunnel is HTTPS on 443, but Vite would otherwise tell the HMR client
      // to open a websocket back on port 5173, which isn't exposed. Left alone
      // for normal local/LAN runs, where the default is already correct.
      ...(throughTunnel ? { hmr: { clientPort: 443, protocol: 'wss' as const } } : {}),

      // Everything under /api goes to the Spring backend. This is why the app
      // needs no CORS config and no second tunnel: the browser only ever talks
      // to this origin.
      proxy: {
        '/api': {
          target: 'http://localhost:8080',
          changeOrigin: true,
        },
      },
    },
  }
})
