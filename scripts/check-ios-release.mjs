#!/usr/bin/env node
/**
 * Refuses an iOS project that would ship loading its screens from a server.
 *
 * CAP_SERVER_URL (.env.ios.local) makes `cap sync` write server.url into the
 * native project, so the installed app downloads all of its JavaScript from a
 * development tunnel. Right for a dev phone; for an App Store build it means
 * whoever controls that host controls the app, and it breaks App Review 2.5.2
 * (security audit 2026-10-22, SA-11). Run by `npm run ios:release`; run it by
 * hand before archiving in Xcode.
 */
import { readFileSync } from 'node:fs'

const path = new URL('../ios/App/App/capacitor.config.json', import.meta.url)
let config
try {
  config = JSON.parse(readFileSync(path, 'utf8'))
} catch (e) {
  console.error(`check-ios-release: cannot read ${path.pathname} — run npm run ios:release first.`)
  process.exit(1)
}
const remote = config.server?.url
if (remote) {
  console.error('check-ios-release: REFUSED — the iOS project loads its screens from ' + remote + '.')
  console.error('An App Store build must use its bundled copy. Run: npm run ios:release')
  process.exit(1)
}
if (config.server?.cleartext || config.server?.allowNavigation) {
  console.error('check-ios-release: REFUSED — server.cleartext / allowNavigation is set.')
  process.exit(1)
}
console.log('check-ios-release: OK — the app uses its bundled screens.')
