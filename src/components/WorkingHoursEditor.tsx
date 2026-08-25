import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Button } from './Button'
import { useToast } from './Toast'
import { ApiError } from '../api/client'
import { workingHoursApi, type DeliveryMode, type WorkingDayEntry } from '../api/workingHours'

const DAYS = ['MONDAY', 'TUESDAY', 'WEDNESDAY', 'THURSDAY', 'FRIDAY', 'SATURDAY', 'SUNDAY']
const MODES: DeliveryMode[] = ['IN_PERSON', 'ONLINE']
const DURATIONS = [30, 45, 60, 90, 120]

interface DayState { enabled: boolean; startTime: string; endTime: string }
interface ModeState {
  days: Record<string, DayState>
  slotDuration: string
  maxClients: string
}

function emptyMode(): ModeState {
  return {
    days: Object.fromEntries(
      DAYS.map(d => [d, { enabled: false, startTime: '09:00', endTime: '17:00' }])
    ),
    slotDuration: '60',
    maxClients: '1',
  }
}

/**
 * A coach's weekly shifts, kept as two separate schedules.
 *
 * A shift is a range, not a slot: 13:00-18:00 at a 60-minute slot length becomes
 * five bookable hours, not one five-hour block. The server does the dividing and
 * gives the leftover tail its own shorter slot.
 *
 * In-person and online are edited under their own tabs so a coach can work the
 * same day both ways — mornings at a gym, evenings online. They are saved
 * together because the server replaces a coach's whole schedule on every save;
 * sending only the online days would silently delete the in-person ones.
 */
export function WorkingHoursEditor({
  coachProfileId,
  onlineOnly = false,
  onSaved,
}: {
  coachProfileId: number
  /** Gym-affiliated coaches only schedule online; the gym owns their floor time. */
  onlineOnly?: boolean
  onSaved?: () => void
}) {
  const { t } = useTranslation()
  const visibleModes = onlineOnly ? (['ONLINE'] as DeliveryMode[]) : MODES
  const [activeMode, setActiveMode] = useState<DeliveryMode>(visibleModes[0])
  const [state, setState] = useState<Record<DeliveryMode, ModeState>>({
    IN_PERSON: emptyMode(), ONLINE: emptyMode(),
  })
  const [saving, setSaving] = useState(false)
  const [error, setError] = useState<string | null>(null)
  const { showToast } = useToast()

  useEffect(() => {
    workingHoursApi.get(coachProfileId).then(hours => {
      if (hours.length === 0) return
      setState(() => {
        const next = { IN_PERSON: emptyMode(), ONLINE: emptyMode() }
        hours.forEach(h => {
          const m = next[h.deliveryMode]
          m.days[h.dayOfWeek] = {
            enabled: true,
            startTime: h.startTime.slice(0, 5),
            endTime: h.endTime.slice(0, 5),
          }
          m.slotDuration = String(h.slotDurationMinutes)
          m.maxClients = String(h.maxClientsPerSlot)
        })
        return next
      })
    }).catch(() => {})
  }, [coachProfileId])

  function patchMode(mode: DeliveryMode, patch: Partial<ModeState>) {
    setState(prev => ({ ...prev, [mode]: { ...prev[mode], ...patch } }))
  }

  function patchDay(mode: DeliveryMode, day: string, patch: Partial<DayState>) {
    setState(prev => ({
      ...prev,
      [mode]: {
        ...prev[mode],
        days: { ...prev[mode].days, [day]: { ...prev[mode].days[day], ...patch } },
      },
    }))
  }

  async function handleSave() {
    setSaving(true); setError(null)
    const entries: WorkingDayEntry[] = visibleModes.flatMap(mode =>
      Object.entries(state[mode].days)
        .filter(([, d]) => d.enabled)
        .map(([dayOfWeek, d]) => ({
          dayOfWeek,
          startTime: d.startTime,
          endTime: d.endTime,
          slotDurationMinutes: Math.max(5, Number(state[mode].slotDuration) || 60),
          maxClientsPerSlot: Math.max(1, Number(state[mode].maxClients) || 1),
          deliveryMode: mode,
        }))
    )
    try {
      await workingHoursApi.set(coachProfileId, entries)
      showToast(t('workingHours.saved'))
      onSaved?.()
    } catch (err) {
      setError(err instanceof ApiError ? err.message : t('workingHours.saveFailed'))
    } finally {
      setSaving(false)
    }
  }

  const m = state[activeMode]

  return (
    <div className="space-y-3 pt-3">
      <p className="text-xs text-ink-500">
        {t('workingHours.intro')}
      </p>

      {error && <p className="text-xs text-red-600">{error}</p>}

      {visibleModes.length > 1 && (
        <div className="flex gap-2">
          {visibleModes.map(mode => (
            <button key={mode} type="button" onClick={() => setActiveMode(mode)}
              className={`flex-1 h-10 rounded-pill text-xs font-semibold border transition-colors ${
                activeMode === mode
                  ? 'bg-brand-fill text-on-fill border-border-brand'
                  : 'border-ink-300 text-ink-700'
              }`}>
              {t(mode === 'IN_PERSON' ? 'deliveryMode.inPerson' : 'deliveryMode.online')}
            </button>
          ))}
        </div>
      )}

      <div className="flex items-center justify-between gap-3 pb-3 border-b border-ink-100">
        <div className="min-w-0">
          <p className="text-sm font-medium text-ink-700">{t('workingHours.slotLength')}</p>
          <p className="text-[11px] text-ink-400">{t('workingHours.slotLengthHint')}</p>
        </div>
        <select value={m.slotDuration}
          onChange={e => patchMode(activeMode, { slotDuration: e.target.value })}
          className="h-9 px-2 rounded-xl border border-ink-200 text-sm outline-none focus:border-border-brand">
          {DURATIONS.map(d => <option key={d} value={d}>{t('workingHours.minutes', { count: d })}</option>)}
        </select>
      </div>

      <div className="flex items-center justify-between gap-3 pb-3 border-b border-ink-100">
        <div className="min-w-0">
          <p className="text-sm font-medium text-ink-700">{t('workingHours.clientsPerSlot')}</p>
          <p className="text-[11px] text-ink-400">{t('workingHours.clientsPerSlotHint')}</p>
        </div>
        <input type="number" min={1} value={m.maxClients}
          onChange={e => patchMode(activeMode, { maxClients: e.target.value })}
          className="w-16 h-9 px-2 text-center rounded-xl border border-ink-200 text-sm outline-none
                     focus:border-border-brand" />
      </div>

      <div className="space-y-2">
        {DAYS.map(day => {
          const d = m.days[day]
          return (
            <div key={day} className="flex items-center gap-2">
              <button type="button"
                onClick={() => patchDay(activeMode, day, { enabled: !d.enabled })}
                className={`w-16 h-11 rounded-pill text-xs font-semibold border flex-shrink-0 ${
                  d.enabled ? 'bg-brand-fill text-on-fill border-border-brand' : 'border-ink-300 text-ink-500'
                }`}>
                {t(`weekday.short.${day}`)}
              </button>
              <input type="time" value={d.startTime} disabled={!d.enabled}
                onChange={e => patchDay(activeMode, day, { startTime: e.target.value })}
                className="flex-1 min-w-0 h-11 px-2 rounded-xl border border-ink-200 text-sm
                           outline-none focus:border-border-brand disabled:opacity-40" />
              <input type="time" value={d.endTime} disabled={!d.enabled}
                onChange={e => patchDay(activeMode, day, { endTime: e.target.value })}
                className="flex-1 min-w-0 h-11 px-2 rounded-xl border border-ink-200 text-sm
                           outline-none focus:border-border-brand disabled:opacity-40" />
            </div>
          )
        })}
      </div>

      <Button fullWidth loading={saving} onClick={handleSave}>
        {saving ? t('common.saving') : t('workingHours.save')}
      </Button>
    </div>
  )
}
