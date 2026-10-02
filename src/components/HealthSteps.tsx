import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Activity, CalendarDays, Check, Footprints, Heart, Lock, RefreshCw, ShieldCheck, Smartphone, Unlink } from 'lucide-react'
import { CollapsibleSection } from './CollapsibleSection'
import { Button } from './Button'
import { Badge } from './Badge'
import { Dialog } from './Dialog'
import { ErrorBanner } from './Spinner'
import { SkeletonList } from './Skeleton'
import { useToast } from './Toast'
import { useFormat } from '../lib/format'
import { useHealthSteps, type HealthStepsState } from '../hooks/useHealthSteps'
import type { HealthStatus, StepData, StepSource } from '../lib/health'

/**
 * Health & Steps — the client's daily steps from their phone's health store,
 * inside My Progress.
 *
 * Everything here is driven by {@link useHealthSteps}; nothing in this file
 * knows whether Apple Health or Health Connect answered. Each status gets its
 * own copy because each has a different next step — connect, allow, open
 * settings, install, retry, or (in a browser) use the phone app.
 *
 * In a browser this shows what the feature is and where it works. It shows no
 * step count, no "connected" and no sync time, because a browser has none.
 */
export function HealthSteps({ embedded = false }: {
  /** On its own screen (My Progress → Health & Steps) there is no section to
   *  open, so the body renders — and reads the health store — straight away. */
  embedded?: boolean
} = {}) {
  const { t } = useTranslation()
  if (embedded) return <OpenBody />
  return (
    <CollapsibleSection title={t('client.healthSteps.title')}
      icon={<Activity className="w-4 h-4 text-brand" />}>
      <OpenBody />
    </CollapsibleSection>
  )
}

/**
 * Mounted only while the section is open, so the phone's health store is read
 * when the user looks — not on every visit to My Progress — and opening the
 * section is itself a refresh.
 */
function OpenBody() {
  const health = useHealthSteps()
  return (
    <div className="pt-3 space-y-3">
      {health.loading || !health.status
        ? <SkeletonList rows={1} />
        : <StatusBody health={health} status={health.status} />}
    </div>
  )
}

function StatusBody({ health, status }: { health: HealthStepsState; status: HealthStatus }) {
  const { t } = useTranslation()
  const connecting = health.busy === 'connecting'

  switch (status.kind) {
    case 'unavailable':
      return <Unavailable health={health} status={status} />

    case 'not_connected':
      return (
        <Prompt icon={<Footprints className="w-6 h-6 text-brand" />}
          title={t('client.healthSteps.notConnectedTitle')}
          description={t('client.healthSteps.notConnectedHint', { store: storeName(t, status.source) })}
          privacy
          action={
            <Button fullWidth loading={connecting} onClick={() => void health.connect()}>
              {connecting ? t('client.healthSteps.connecting')
                : t('client.healthSteps.connect', { store: storeName(t, status.source) })}
            </Button>
          } />
      )

    case 'permission_required':
      return (
        <Prompt icon={<ShieldCheck className="w-6 h-6 text-brand" />}
          title={t('client.healthSteps.permissionRequiredTitle')}
          description={t('client.healthSteps.permissionRequiredHint', { store: storeName(t, status.source) })}
          privacy
          action={
            <>
              <Button fullWidth loading={connecting} onClick={() => void health.connect()}>
                {connecting ? t('client.healthSteps.connecting') : t('client.healthSteps.allowAccess')}
              </Button>
              <DisconnectLink health={health} source={status.source} />
            </>
          } />
      )

    case 'denied':
    case 'revoked':
      return (
        <Prompt icon={<ShieldCheck className="w-6 h-6 text-brand" />}
          title={t(status.kind === 'denied' ? 'client.healthSteps.deniedTitle' : 'client.healthSteps.revokedTitle')}
          description={t('client.healthSteps.deniedHint', { store: storeName(t, status.source) })}
          action={
            <>
              {/* Not "Connect" again: after a refusal the system sheet does not
                  come back, so the only button that works is the settings one. */}
              <SettingsButton health={health} source={status.source} />
              <Button variant="ghost" fullWidth onClick={health.refresh} loading={health.refreshing}>
                {t('client.healthSteps.checkAgain')}
              </Button>
              <DisconnectLink health={health} source={status.source} />
            </>
          } />
      )

    case 'error':
      return (
        <ErrorBanner inline message={t(`client.healthSteps.error.${status.code}`)} onRetry={health.refresh} />
      )

    case 'connected':
      return <Connected health={health} status={status} />
  }
}

function Unavailable({ health, status }: {
  health: HealthStepsState
  status: Extract<HealthStatus, { kind: 'unavailable' }>
}) {
  const { t } = useTranslation()

  if (status.reason === 'web') {
    // What the feature is, and where it works — with no number, badge or
    // button pretending the browser can do it.
    return (
      <div className="space-y-5">
        <div className="rounded-3xl bg-surface-tint-1 px-5 pt-6 pb-5 text-center">
          <span className="mx-auto w-14 h-14 rounded-full bg-surface flex items-center justify-center shadow-card" aria-hidden>
            <Smartphone className="w-6 h-6 text-brand" />
          </span>
          <p className="font-bold text-ink-900 text-lg mt-4">{t('client.healthSteps.webTitle')}</p>
          <p className="text-sm text-ink-700 mt-1">{t('client.healthSteps.webHint')}</p>
          <div className="grid grid-cols-2 gap-2 mt-5">
            {(['apple_health', 'health_connect'] as const).map(source => (
              <div key={source} className="rounded-2xl bg-surface px-3 py-3 text-start">
                <p className="font-semibold text-ink-900 text-sm">{storeName(t, source)}</p>
                <p className="text-xs text-ink-500 mt-0.5">
                  {t(source === 'apple_health' ? 'client.healthSteps.onIphone' : 'client.healthSteps.onAndroid')}
                </p>
              </div>
            ))}
          </div>
        </div>
        <WhatYouGet />
      </div>
    )
  }

  const canInstall = status.reason === 'not_installed' || status.reason === 'update_required'
  return (
    <Prompt icon={<Smartphone className="w-6 h-6 text-brand" />}
      title={t(`client.healthSteps.unavailable.${status.reason}.title`)}
      description={t(`client.healthSteps.unavailable.${status.reason}.hint`)}
      action={canInstall ? (
        <>
          <Button fullWidth onClick={() => void health.installOrUpdate()}>
            {t(status.reason === 'not_installed' ? 'client.healthSteps.installHc' : 'client.healthSteps.updateHc')}
          </Button>
          <Button variant="ghost" fullWidth onClick={health.refresh} loading={health.refreshing}>
            {t('client.healthSteps.checkAgain')}
          </Button>
        </>
      ) : undefined} />
  )
}

function Connected({ health, status }: {
  health: HealthStepsState
  status: Extract<HealthStatus, { kind: 'connected' }>
}) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const { today, history, readError } = health
  const ios = status.source === 'apple_health'

  return (
    <>
      <div className="flex items-center justify-between gap-3">
        <div className="flex items-center gap-2 min-w-0">
          <p className="font-medium text-ink-900 text-sm truncate">{storeName(t, status.source)}</p>
          <Badge tone="teal">{t('client.healthSteps.connected')}</Badge>
        </div>
        <button type="button" onClick={health.refresh} disabled={health.refreshing}
          aria-label={t('client.healthSteps.refresh')}
          className="w-9 h-9 rounded-pill flex items-center justify-center text-brand hover:bg-surface-tint-1 disabled:opacity-60">
          <RefreshCw className={`w-4 h-4 ${health.refreshing ? 'animate-spin' : ''}`} aria-hidden="true" />
        </button>
      </div>

      {readError && (
        <ErrorBanner inline message={t(`client.healthSteps.error.${readError}`)} onRetry={health.refresh} />
      )}

      {today && (
        <div className="bg-surface-tint-1 rounded-card p-4">
          <p className="text-xs font-medium text-ink-700">{t('client.healthSteps.todaysSteps')}</p>
          <p className="text-3xl font-bold text-brand mt-1 tabular-nums">{fmt.count(today.steps)}</p>
          {!today.recorded && (
            <p className="text-xs text-ink-700 mt-1">
              {t('client.healthSteps.nothingRecorded')}
              {/* HealthKit shows a refused app no samples at all, so an empty
                  day on iPhone may be a permission, not a quiet day. */}
              {ios && ` ${t('client.healthSteps.iosCheckAccess')}`}
            </p>
          )}
          <p className="text-[11px] text-ink-500 mt-2">
            <LastSynced at={status.lastSyncedAt} />
          </p>
        </div>
      )}

      {history.length > 1 && <History days={history} />}

      <DisconnectLink health={health} source={status.source} />
    </>
  )
}

/** Seven days, oldest on the start side. Bars scale to the week's best day; a
 *  day with no samples gets no bar at all rather than a zero-height one. */
function History({ days }: { days: StepData[] }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  const max = Math.max(0, ...days.map(d => d.steps))

  return (
    <div className="border border-ink-100 rounded-card p-3">
      <p className="text-xs font-medium text-ink-700 mb-2">{t('client.healthSteps.lastSevenDays')}</p>
      <ul className="grid grid-cols-7 gap-1.5 items-end">
        {days.map(d => {
          const date = fromKey(d.date)
          const label = fmt.date(date, { weekday: 'short' })
          const height = max > 0 ? Math.max(4, Math.round((d.steps / max) * 56)) : 4
          return (
            <li key={d.date} className="flex flex-col items-center gap-1"
              aria-label={`${fmt.date(date, { weekday: 'long', month: 'short', day: 'numeric' })}: ${
                d.recorded ? t('client.healthSteps.stepsCount', { count: d.steps, value: fmt.count(d.steps) })
                  : t('client.healthSteps.noData')}`}>
              <span className="text-[10px] text-ink-500 tabular-nums" aria-hidden="true">
                {d.recorded ? compact(d.steps) : '·'}
              </span>
              <div className="h-14 w-full flex items-end justify-center" aria-hidden="true">
                {d.recorded && (
                  <div className="w-full max-w-[18px] rounded-t-md bg-brand-fill" style={{ height }} />
                )}
              </div>
              <span className="text-[10px] text-ink-500" aria-hidden="true">{label}</span>
            </li>
          )
        })}
      </ul>
    </div>
  )
}

function LastSynced({ at }: { at: string | null }) {
  const { t } = useTranslation()
  const fmt = useFormat()
  // A clock for the label only ("2 min ago" going stale); reads nothing.
  const [, tick] = useState(0)
  useEffect(() => {
    const id = window.setInterval(() => tick(n => n + 1), 60_000)
    return () => window.clearInterval(id)
  }, [])

  if (!at) return <>{t('client.healthSteps.notSyncedYet')}</>
  const minutes = Math.floor((Date.now() - Date.parse(at)) / 60_000)
  if (minutes < 1) return <>{t('client.healthSteps.syncedJustNow')}</>
  if (minutes < 60) return <>{t('client.healthSteps.syncedMinutesAgo', { count: minutes })}</>
  return <>{t('client.healthSteps.syncedAt', {
    date: fmt.date(at, { month: 'short', day: 'numeric' }),
    time: fmt.time(at, { hour: 'numeric', minute: '2-digit' }),
  })}</>
}

function SettingsButton({ health, source }: { health: HealthStepsState; source: StepSource }) {
  const { t } = useTranslation()
  const { showToast } = useToast()
  if (source === 'apple_health') {
    // No supported link into Health's sharing screen: say where it is.
    return <p className="text-xs text-ink-700 text-center">{t('client.healthSteps.iosSettingsPath')}</p>
  }
  return (
    <Button fullWidth onClick={async () => {
      if (!(await health.openSettings())) showToast(t('client.healthSteps.settingsFailed'))
    }}>
      {t('client.healthSteps.openHcSettings')}
    </Button>
  )
}

/**
 * Disconnect, with what it does and does not do spelled out. Stopping FitLink
 * is not the same as withdrawing the phone's permission: Health Connect lets
 * an app do both (offered as a separate choice); HealthKit only lets the user
 * withdraw it, in the Health app.
 */
function DisconnectLink({ health, source }: { health: HealthStepsState; source: StepSource }) {
  const { t } = useTranslation()
  const { showToast } = useToast()
  const [open, setOpen] = useState(false)
  const [revoke, setRevoke] = useState(false)
  const busy = health.busy === 'disconnecting'
  const title = t('client.healthSteps.disconnectTitle', { store: storeName(t, source) })

  async function confirm() {
    const res = await health.disconnect(revoke && health.service.canRevokePermission)
    setOpen(false)
    setRevoke(false)
    if (!res) showToast(t('client.healthSteps.disconnectFailed'))
    else if (res.permissionRevoked) showToast(t('client.healthSteps.disconnectedAndRevoked'))
    else showToast(t('client.healthSteps.disconnected'))
  }

  return (
    <>
      <div className="flex justify-center">
        <button type="button" onClick={() => setOpen(true)}
          className="text-xs text-ink-500 inline-flex items-center gap-1 underline">
          <Unlink className="w-3.5 h-3.5" aria-hidden="true" /> {t('client.healthSteps.disconnect')}
        </button>
      </div>

      {open && (
        <Dialog label={title} alert onClose={busy ? undefined : () => setOpen(false)}
          className="fixed inset-0 bg-black/40 flex items-center justify-center z-50 px-6">
          <div className="bg-surface rounded-card w-full max-w-sm p-5">
            <p className="font-semibold text-ink-900 mb-2">{title}</p>
            <p className="text-sm text-ink-700 leading-relaxed">
              {t('client.healthSteps.disconnectBody')}
            </p>
            {health.service.canRevokePermission ? (
              <label className="flex items-start gap-2 mt-3 text-sm text-ink-700">
                <input type="checkbox" className="mt-0.5 accent-[var(--color-brand-fill)]"
                  checked={revoke} onChange={e => setRevoke(e.target.checked)} disabled={busy} />
                <span>{t('client.healthSteps.alsoRevoke', { store: storeName(t, source) })}</span>
              </label>
            ) : (
              <p className="text-xs text-ink-500 mt-3">{t('client.healthSteps.iosRevokeNote')}</p>
            )}
            <div className="flex gap-2 mt-4">
              <Button variant="ghost" className="flex-1 h-11" onClick={() => setOpen(false)} disabled={busy}>
                {t('common.cancel')}
              </Button>
              <button type="button" onClick={() => void confirm()} disabled={busy}
                className="flex-1 h-11 rounded-pill text-sm font-semibold bg-danger-fill text-white disabled:opacity-60">
                {busy ? t('common.working') : t('client.healthSteps.disconnect')}
              </button>
            </div>
          </div>
        </Dialog>
      )}
    </>
  )
}

/** A connect / allow / fix step: one clear panel, then what the feature gives. */
function Prompt({ icon, title, description, action, privacy = false }: {
  icon: React.ReactNode
  title: string
  description: string
  action?: React.ReactNode
  privacy?: boolean
}) {
  return (
    <div className="space-y-5">
      <div className="rounded-3xl bg-surface-tint-1 px-5 pt-6 pb-5 text-center">
        <span className="mx-auto w-14 h-14 rounded-full bg-surface flex items-center justify-center shadow-card" aria-hidden>
          {privacy ? <Heart className="w-6 h-6 text-red-500 fill-red-500" /> : icon}
        </span>
        <p className="font-bold text-ink-900 text-lg mt-4">{title}</p>
        <p className="text-sm text-ink-700 mt-1">{description}</p>
        {action && <div className="mt-5 space-y-2">{action}</div>}
      </div>
      {privacy && <WhatYouGet />}
    </div>
  )
}

/** Only what the feature really does: today's count, the week, and where the
 *  data stays. */
function WhatYouGet() {
  const { t } = useTranslation()
  const items = [
    { icon: Footprints, text: t('trainee.steps.getToday') },
    { icon: CalendarDays, text: t('trainee.steps.getWeek') },
    { icon: Lock, text: t('trainee.steps.getPrivate') },
  ]
  return (
    <div className="rounded-2xl border border-ink-100 px-4 py-4">
      <p className="text-sm font-semibold text-ink-900 mb-3">{t('trainee.steps.getTitle')}</p>
      <ul className="space-y-2.5">
        {items.map(({ icon: Icon, text }) => (
          <li key={text} className="flex items-start gap-2.5 text-sm text-ink-700">
            <span className="mt-0.5 w-5 h-5 rounded-full bg-surface-tint-1 flex items-center justify-center shrink-0" aria-hidden>
              <Check className="w-3 h-3 text-brand" strokeWidth={3} />
            </span>
            <span className="flex-1">{text}</span>
            <Icon className="w-4 h-4 text-ink-500 mt-0.5 shrink-0" aria-hidden />
          </li>
        ))}
      </ul>
      <p className="text-xs text-ink-500 mt-3">{t('client.healthSteps.privacy')}</p>
    </div>
  )
}

type Translate = ReturnType<typeof useTranslation>['t']

function storeName(t: Translate, source: StepSource): string {
  return t(`client.healthSteps.source.${source}`)
}

/** A local calendar key as a local Date at noon — noon so no DST shift can
 *  move the weekday label onto a neighbouring day. */
function fromKey(key: string): Date {
  const [y, m, d] = key.split('-').map(Number)
  return new Date(y, m - 1, d, 12)
}

/** 8421 → "8.4k" for the narrow bar labels; the full count is in aria-label. */
function compact(n: number): string {
  return n >= 10_000 ? `${Math.round(n / 1000)}k` : n >= 1000 ? `${(n / 1000).toFixed(1)}k` : String(n)
}
