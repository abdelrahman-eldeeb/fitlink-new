import { useState } from 'react'
import { useTranslation } from 'react-i18next'
import { MonitorSmartphone, ShieldAlert } from 'lucide-react'
import { CollapsibleSection } from './CollapsibleSection'
import { SectionBody } from './SectionBody'
import { ConfirmModal } from './ConfirmModal'
import { useSection } from '../lib/useSection'
import { useFormat } from '../lib/format'
import { useToast } from './Toast'
import { useAuth } from '../context/AuthContext'
import { authApi } from '../api/auth'
import { ApiError } from '../api/client'
import type { SessionSummaryResponse } from '../types'

/**
 * Where this account is signed in, and one button to end all of it.
 *
 * <h2>Why it exists (HANDOFF §0.2c 2)</h2>
 * The backend has had `GET /api/auth/sessions` and `POST /api/auth/logout-all`
 * since sessions were introduced, and nothing called either — so a person who
 * thought somebody else had their password had no way to see the other
 * sessions or end them. §6aa capped session lifetime at 90 days and swept dead
 * rows, but both of those are the *system* acting on its own clock. Neither
 * helps the case this screen is for, which is someone needing the other
 * sessions dead now rather than in three months.
 *
 * <h2>What is deliberately not shown</h2>
 * No tokens; the server's `SessionSummary` has no field for one. The
 * user-agent and IP are there so an unfamiliar row looks unfamiliar, and they
 * are labelled as the rough evidence they are — the IP is client-influenced
 * through `X-Forwarded-For` and the server records it without deciding
 * anything on it. Presenting it as a location would be inventing a precision
 * this data does not have.
 *
 * <h2>Ending the current session is the point</h2>
 * `logout-all` revokes the session making the request too, so confirming this
 * signs the user out of the device in their hand. That is the intended
 * behaviour — it is the device they trust least in the situation that brings
 * them here — but it is also surprising if it happens unannounced, so the
 * confirmation says it in as many words before it happens.
 */
export function ActiveSessions() {
  const { t } = useTranslation()
  const { logoutEverywhere } = useAuth()
  const { showToast } = useToast()
  const [confirming, setConfirming] = useState(false)
  const [busy, setBusy] = useState(false)

  const sessions = useSection<SessionSummaryResponse[]>(
    () => authApi.sessions(), [], [], t('settings.sessions.loadFailed'))

  async function handleSignOutEverywhere() {
    setBusy(true)
    try {
      // Not caught-and-ignored: if the revocation failed, clearing this device
      // would show a login screen that means nothing while every other device
      // stayed signed in. The context only clears once the server agrees.
      await logoutEverywhere()
      // No success toast — the app has already returned to the login screen,
      // which is the confirmation.
    } catch (e) {
      showToast(e instanceof ApiError ? e.message : t('settings.sessions.signOutAllFailed'))
      setBusy(false)
      setConfirming(false)
    }
  }

  const others = sessions.data.filter(s => !s.current).length

  return (
    <>
      <CollapsibleSection title={t('settings.sessions.title')}
        icon={<MonitorSmartphone className="w-4 h-4 text-brand" />}>
        <div className="pt-3 space-y-3">
          <SectionBody section={sessions} rows={2}>
            <div className="space-y-2">
              {sessions.data.map((session, i) => (
                <SessionRow key={i} session={session} />
              ))}
            </div>

            {/* Offered whether or not there is a second session: somebody who
                came here worried should not have to interpret an absent button,
                and the count below tells them what it will actually do. */}
            <button type="button" onClick={() => setConfirming(true)}
              className="w-full h-11 rounded-card border border-red-200 text-sm font-semibold
                         text-red-700 flex items-center justify-center gap-1.5">
              <ShieldAlert className="w-4 h-4" />
              {t('settings.sessions.signOutAll')}
            </button>
            <p className="text-xs text-ink-500 text-center">
              {others === 0
                ? t('settings.sessions.onlyThisDevice')
                : t('settings.sessions.otherDevices', { count: others })}
            </p>
          </SectionBody>
        </div>
      </CollapsibleSection>

      <ConfirmModal
        open={confirming}
        destructive
        busy={busy}
        title={t('settings.sessions.confirmTitle')}
        message={t('settings.sessions.confirmMessage')}
        confirmLabel={t('settings.sessions.signOutAll')}
        onCancel={() => setConfirming(false)}
        onConfirm={handleSignOutEverywhere} />
    </>
  )
}

function SessionRow({ session }: { session: SessionSummaryResponse }) {
  const { t } = useTranslation()
  const fmt = useFormat()

  const when = session.lastUsedAt ?? session.issuedAt
  return (
    <div className={`border rounded-card p-3 ${
      session.current ? 'border-brand/40 bg-surface-tint-1' : 'border-ink-100'}`}>
      <div className="flex items-start justify-between gap-3">
        <p className="text-sm font-medium text-ink-900 break-all">
          {describeDevice(session.userAgent) ?? t('settings.sessions.unknownDevice')}
        </p>
        {session.current && (
          <span className="text-[11px] font-semibold text-brand shrink-0">
            {t('settings.sessions.thisDevice')}
          </span>
        )}
      </div>
      <p className="text-xs text-ink-500 mt-0.5">
        {when
          ? t('settings.sessions.lastUsed', {
              when: `${fmt.date(when, { month: 'short', day: 'numeric' })} ${
                fmt.time(when, { hour: 'numeric', minute: '2-digit' })}`,
            })
          : t('settings.sessions.neverUsed')}
      </p>
      {session.clientIp && (
        <p className="text-[11px] text-ink-400 mt-0.5">
          {t('settings.sessions.seenFrom', { ip: session.clientIp })}
        </p>
      )}
    </div>
  )
}

/**
 * A readable name for a user-agent, or null when it is not worth guessing at.
 *
 * Kept crude on purpose. A full UA parser is a dependency and a maintenance
 * burden for a string whose only job is to help somebody recognise their own
 * devices, and every one of them is wrong about something. Anything unmatched
 * falls through to "Unknown device" rather than to a confident mislabel —
 * "Windows PC" against a session that was actually a phone is worse than
 * admitting we do not know.
 */
function describeDevice(userAgent: string | null): string | null {
  if (!userAgent) return null
  const ua = userAgent.toLowerCase()
  const os =
    ua.includes('iphone') ? 'iPhone' :
    ua.includes('ipad') ? 'iPad' :
    ua.includes('android') ? 'Android' :
    ua.includes('mac os') || ua.includes('macintosh') ? 'Mac' :
    ua.includes('windows') ? 'Windows' :
    ua.includes('linux') ? 'Linux' : null
  const browser =
    // Order matters: Edge and Opera both carry "chrome", and Chrome carries
    // "safari". Most specific first, or everything reports as Chrome.
    ua.includes('edg/') ? 'Edge' :
    ua.includes('opr/') || ua.includes('opera') ? 'Opera' :
    ua.includes('firefox') ? 'Firefox' :
    ua.includes('chrome') || ua.includes('crios') ? 'Chrome' :
    ua.includes('safari') ? 'Safari' : null

  if (os && browser) return `${browser} · ${os}`
  return browser ?? os
}
