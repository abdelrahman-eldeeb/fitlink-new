import { useEffect, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { ChevronDown, Minus, Plus } from 'lucide-react'
import { Button } from './Button'
import { Segmented } from './Segmented'
import { Switch } from './CoachUI'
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
 * same day both ways — mornings at a gym, evenings online. An independent
 * coach saves both together: the server replaces their whole schedule.
 *
 * A gym-affiliated week is split between two editors. The gym owns the
 * in-person half and the coach the online half (owner, 2026-10-03); each side
 * sends only its own mode, and the server replaces only that mode's rows.
 */
export function WorkingHoursEditor({
  coachProfileId,
  onlineOnly = false,
  inPersonOnly = false,
  onSaved,
}: {
  coachProfileId: number
  /** Gym-affiliated coaches only schedule online; the gym owns their floor time. */
  onlineOnly?: boolean
  /** A gym sets only its coach's in-person hours; online is the coach's own. */
  inPersonOnly?: boolean
  onSaved?: () => void
}) {
  const { t } = useTranslation()
  const visibleModes: DeliveryMode[] = onlineOnly ? ['ONLINE'] : inPersonOnly ? ['IN_PERSON'] : MODES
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
  const [openDay, setOpenDay] = useState<string | null>(null)

  return (
    <div className="space-y-5 pt-1">
      <p className="text-sm text-ink-500">{t('workingHours.intro')}</p>

      {error && <p className="text-xs text-red-600">{error}</p>}

      {visibleModes.length > 1 && (
        <Segmented value={activeMode} onChange={v => { setActiveMode(v as DeliveryMode); setOpenDay(null) }}
          options={visibleModes.map(mode => ({
            value: mode, label: t(mode === 'IN_PERSON' ? 'deliveryMode.inPerson' : 'deliveryMode.online'),
          }))} />
      )}

      {/* How each shift is cut up — one line, two inline controls. */}
      <div className="flex items-center gap-3 py-1">
        <label className="flex-1 min-w-0">
          <span className="block text-xs text-ink-500">{t('workingHours.slotLength')}</span>
          <select value={m.slotDuration}
            onChange={e => patchMode(activeMode, { slotDuration: e.target.value })}
            className="mt-1 w-full h-10 px-2 rounded-xl border border-ink-100 bg-surface text-sm font-semibold text-ink-900 outline-none focus:border-border-brand">
            {DURATIONS.map(d => <option key={d} value={d}>{t('workingHours.minutes', { count: d })}</option>)}
          </select>
        </label>
        <div className="flex-1 min-w-0">
          <span className="block text-xs text-ink-500">{t('workingHours.clientsPerSlot')}</span>
          <div className="mt-1 flex items-center h-10 rounded-xl border border-ink-100">
            <button type="button" aria-label={t('coachUi.decrease', { label: t('workingHours.clientsPerSlot') })}
              disabled={Number(m.maxClients) <= 1}
              onClick={() => patchMode(activeMode, { maxClients: String(Math.max(1, Number(m.maxClients) - 1)) })}
              className="w-10 h-full flex items-center justify-center text-ink-700 disabled:opacity-30"><Minus className="w-4 h-4" /></button>
            <input type="number" min={1} value={m.maxClients} aria-label={t('workingHours.clientsPerSlot')}
              onChange={e => patchMode(activeMode, { maxClients: e.target.value })}
              className="flex-1 min-w-0 bg-transparent text-center text-sm font-semibold text-ink-900 outline-none tabular-nums" />
            <button type="button" aria-label={t('coachUi.increase', { label: t('workingHours.clientsPerSlot') })}
              onClick={() => patchMode(activeMode, { maxClients: String((Number(m.maxClients) || 0) + 1) })}
              className="w-10 h-full flex items-center justify-center text-ink-700"><Plus className="w-4 h-4" /></button>
          </div>
        </div>
      </div>
      <p className="text-[11px] text-ink-500 -mt-3">{t('workingHours.slotLengthHint')}</p>

      {/* The week at a glance: switch a day on, tap it to set its hours. */}
      <ul className="border-y border-ink-100 divide-y divide-ink-100">
        {DAYS.map(day => {
          const d = m.days[day]
          const open = openDay === day && d.enabled
          return (
            <li key={day}>
              <div className="flex items-center gap-3 py-3">
                <span className={`w-11 text-sm font-bold ${d.enabled ? 'text-ink-900' : 'text-ink-500'}`}>
                  {t(`weekday.short.${day}`)}
                </span>
                <Switch checked={d.enabled} label={t(`weekday.short.${day}`)}
                  onChange={on => { patchDay(activeMode, day, { enabled: on }); setOpenDay(on ? day : null) }} />
                <button type="button" disabled={!d.enabled} onClick={() => setOpenDay(open ? null : day)}
                  aria-expanded={open}
                  className="flex-1 min-w-0 flex items-center justify-end gap-2 text-sm disabled:cursor-default">
                  <span className={`tabular-nums ${d.enabled ? 'font-semibold text-ink-900' : 'text-ink-500'}`} dir="ltr">
                    {d.enabled ? `${d.startTime} – ${d.endTime}` : t('workingHours.unavailable')}
                  </span>
                  {d.enabled && <ChevronDown className={`w-4 h-4 text-ink-500 transition-transform ${open ? 'rotate-180' : ''}`} aria-hidden />}
                </button>
              </div>
              {open && (
                <div className="grid grid-cols-2 gap-3 pb-3 fl-view-in">
                  <label>
                    <span className="block text-xs text-ink-500 mb-1">{t('coach.availability.start')}</span>
                    <input type="time" value={d.startTime}
                      onChange={e => patchDay(activeMode, day, { startTime: e.target.value })}
                      className="w-full h-11 px-3 rounded-xl border border-ink-100 bg-surface text-sm font-semibold text-ink-900 outline-none focus:border-border-brand" />
                  </label>
                  <label>
                    <span className="block text-xs text-ink-500 mb-1">{t('coach.availability.end')}</span>
                    <input type="time" value={d.endTime}
                      onChange={e => patchDay(activeMode, day, { endTime: e.target.value })}
                      className="w-full h-11 px-3 rounded-xl border border-ink-100 bg-surface text-sm font-semibold text-ink-900 outline-none focus:border-border-brand" />
                  </label>
                </div>
              )}
            </li>
          )
        })}
      </ul>

      <Button fullWidth loading={saving} onClick={handleSave}>
        {saving ? t('common.saving') : t('workingHours.save')}
      </Button>
    </div>
  )
}
