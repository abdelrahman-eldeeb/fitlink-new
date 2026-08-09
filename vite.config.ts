import { defineConfig } from 'vite'
import react from '@vitejs/plugin-react'

// Set TUNNEL=1 when serving through ngrok. It only changes where the HMR
// client dials back to — everything else below is the same either way.
const throughTunnel = process.env.TUNNEL === '1'

export default defineConfig({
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
})
