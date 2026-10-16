import { useMemo } from 'react'
import { useTranslation } from 'react-i18next'
import { AlertTriangle, Check, Undo2 } from 'lucide-react'
import { Button } from '../../../Button'
import {
  MUSCLE, applySwap, blockedSlots, demoEquipmentSwapSource as source, requiredEquipment, undoSwap,
  type Alternative, type EquipmentId, type EquipmentStatus, type Exercise, type Workout,
} from '../../../../lib/ai/showcase/equipmentSwap'
import { Note, Processing, Section, Tag, useDemoState, useL, useList, useProcess } from '../kit'

const ID = 'client.equipment-swap' as const
const STATUSES: EquipmentStatus[] = ['available', 'occupied', 'out-of-service']
const PAGE = 3

export function EquipmentSwap() {
  const { t } = useTranslation()
  const L = useL()
  const list = useList()
  const names = source.equipmentNames()
  const [workout, setWorkout] = useDemoState<Workout>(ID, 'workout', source.workout)
  const [status, setStatus] = useDemoState<Record<EquipmentId, EquipmentStatus>>(ID, 'status', source.initialStatus)
  const [slot, setSlot] = useDemoState<string | null>(ID, 'slot', null)
  const [offset, setOffset] = useDemoState(ID, 'offset', 0)
  const [picked, setPicked] = useDemoState<string | null>(ID, 'picked', null)
  const [compare, setCompare] = useDemoState(ID, 'compare', false)
  const [justSwapped, setJustSwapped] = useDemoState<string | null>(ID, 'swapped', null)
  const { busy, run } = useProcess()

  const blocked = blockedSlots(workout, status)
  const item = workout.items.find(i => i.slot === slot) ?? null
  const inWorkout = workout.items.map(i => i.exercise.id)
  const alternatives = useMemo(
    () => (item ? source.alternatives(item.exercise, status, inWorkout) : []),
    [item?.exercise.id, status, inWorkout.join()],
  )
  const shown = alternatives.length ? Array.from({ length: Math.min(PAGE, alternatives.length) }, (_, k) => alternatives[(offset + k) % alternatives.length]) : []
  const choice = alternatives.find(a => a.exercise.id === picked) ?? null
  // Equipment worth showing: what the workout uses now, plus anything an open swap would use.
  const visibleEquipment = [...new Set([...requiredEquipment(workout), ...workout.items.flatMap(i => i.original?.equipment ?? []),
    ...shown.flatMap(a => a.exercise.equipment)])]
  const eq = (ex: Exercise) => ex.equipment.map(e => L(names[e])).join(' + ')
  const level = (ex: Exercise) => t(`aiShowcase.common.level.${ex.level}`)
  const setsReps = (ex: Exercise) => `${ex.sets} × ${L(ex.reps)}`

  function openSwap(s: string) {
    setSlot(s); setOffset(0); setPicked(null); setCompare(false); setJustSwapped(null)
    run(t('aiShowcase.swap.reviewing'), () => {})
  }
  function confirm() {
    if (!item || !choice) return
    setWorkout(w => applySwap(w, item.slot, choice.exercise))
    setJustSwapped(item.slot)
    setSlot(null); setPicked(null)
  }

  const compareRows: [string, string, (a: Alternative) => string][] = item ? [
    [t('aiShowcase.swap.equipment'), eq(item.exercise), a => eq(a.exercise)],
    [t('aiShowcase.swap.muscles'), list(item.exercise.muscles.map(m => L(MUSCLE[m]))),
      a => t('aiShowcase.swap.sharedOf', { n: a.shared.length, total: item.exercise.muscles.length })],
    [t('aiShowcase.swap.setsReps'), setsReps(item.exercise), a => setsReps(a.exercise)],
    [t('aiShowcase.swap.level'), level(item.exercise), a => level(a.exercise)],
  ] : []

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <p className="text-caption text-ink-500">{t('aiShowcase.swap.today')}</p>
          <h3 className="text-h2 text-ink-900">{L(workout.title)}</h3>
        </div>
        <Tag>{t('aiShowcase.common.demoData')}</Tag>
      </div>

      <ol className="mt-3 divide-y divide-ink-100 border-y border-ink-100">
        {workout.items.map(it => {
          const isBlocked = blocked.includes(it.slot)
          const busyEq = it.exercise.equipment.find(e => status[e] !== 'available')
          return (
            <li key={it.slot} className={`py-3 ${slot === it.slot ? 'bg-surface-tint-1 -mx-4 px-4' : ''}`}>
              <div className="flex items-start justify-between gap-3">
                <div className="min-w-0">
                  <p className="text-h3 text-ink-900">{L(it.exercise.name)}</p>
                  <p className="text-caption text-ink-500 mt-0.5">{list(it.exercise.muscles.map(m => L(MUSCLE[m])))}</p>
                  <p className="text-caption text-ink-500 mt-0.5">{eq(it.exercise)}</p>
                </div>
                <p className="text-num-m text-ink-900 tabular-nums shrink-0 text-end">
                  <bdi>{setsReps(it.exercise)}</bdi>
                  {it.exercise.loadKg !== undefined && <span className="block text-caption text-ink-500 font-medium">{t('aiShowcase.common.kg', { n: it.exercise.loadKg })}</span>}
                </p>
              </div>
              {isBlocked && slot !== it.slot && busyEq && (
                <button type="button" onClick={() => openSwap(it.slot)}
                  className="mt-2 inline-flex items-center gap-1.5 h-9 px-3 rounded-pill bg-amber-50 text-amber-800 text-[13px] font-semibold">
                  <AlertTriangle size={15} aria-hidden />
                  {t(status[busyEq] === 'occupied' ? 'aiShowcase.swap.isBusy' : 'aiShowcase.swap.isOut', { name: L(names[busyEq]) })}
                </button>
              )}
              {it.original && (
                <p className="mt-2 flex items-center gap-2 text-caption text-ink-500">
                  {justSwapped === it.slot && <span className="inline-flex items-center gap-1 text-success font-semibold"><Check size={14} aria-hidden /> {t('aiShowcase.swap.updated')}</span>}
                  {t('aiShowcase.swap.swappedFrom', { name: L(it.original.name) })}
                  <button type="button" onClick={() => { setWorkout(w => undoSwap(w, it.slot)); setJustSwapped(null) }}
                    className="inline-flex items-center gap-1 font-semibold text-brand"><Undo2 size={13} aria-hidden /> {t('aiShowcase.swap.undo')}</button>
                </p>
              )}
            </li>
          )
        })}
      </ol>

      {item && (
        <Section title={t('aiShowcase.swap.replace', { name: L(item.exercise.name) })} className="mt-5"
          aside={<button type="button" onClick={() => setSlot(null)} className="text-sm font-semibold text-ink-500">{t('aiShowcase.common.cancel')}</button>}>
          {busy ? <Processing label={busy} /> : alternatives.length === 0 ? (
            <div className="rounded-card border p-4 text-[14px] text-ink-700">{t('aiShowcase.swap.none')}</div>
          ) : (
            <>
              <p className="text-caption text-ink-500">{t('aiShowcase.swap.rule', { shown: shown.length, total: alternatives.length })}</p>
              {compare ? (
                <div className="mt-3 overflow-x-auto">
                  <table className="w-full text-[13px] min-w-[420px]">
                    <thead>
                      <tr className="text-ink-500">
                        <th className="text-start font-medium py-2 pe-2" />
                        <th className="text-start font-medium py-2 pe-2">{L(item.exercise.name)} <span className="text-ink-300">({t('aiShowcase.swap.now')})</span></th>
                        {shown.map(a => <th key={a.exercise.id} className="text-start font-semibold text-ink-900 py-2 pe-2">{L(a.exercise.name)}</th>)}
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-ink-100">
                      {compareRows.map(([label, now, f]) => (
                        <tr key={label}>
                          <td className="py-2 pe-2 text-ink-500">{label}</td>
                          <td className="py-2 pe-2 text-ink-700">{now}</td>
                          {shown.map(a => <td key={a.exercise.id} className="py-2 pe-2 text-ink-900">{f(a)}</td>)}
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              ) : (
                <ul className="mt-3 space-y-2" role="radiogroup" aria-label={t('aiShowcase.swap.alternatives')}>
                  {shown.map(a => {
                    const on = picked === a.exercise.id
                    return (
                      <li key={a.exercise.id}>
                        <button type="button" role="radio" aria-checked={on} onClick={() => setPicked(a.exercise.id)}
                          className={`w-full text-start rounded-card border p-3.5 transition-colors focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand ${
                            on ? 'border-border-brand bg-surface-tint-1' : 'bg-surface'}`}>
                          <span className="flex items-start justify-between gap-3">
                            <span className="min-w-0">
                              <span className="block text-h3 text-ink-900">{L(a.exercise.name)}</span>
                              <span className="block text-caption text-ink-500 mt-0.5">{eq(a.exercise)} · {level(a.exercise)}</span>
                            </span>
                            <span className="text-num-m text-ink-900 tabular-nums shrink-0"><bdi>{setsReps(a.exercise)}</bdi></span>
                          </span>
                          <span className="flex flex-wrap gap-1.5 mt-2">
                            {a.exercise.muscles.map(m => (
                              <span key={m} className={`text-[11px] font-semibold px-2 py-0.5 rounded-pill ${
                                a.shared.includes(m) ? 'bg-surface-tint-2 text-brand' : 'bg-ink-100 text-ink-500'}`}>{L(MUSCLE[m])}</span>
                            ))}
                          </span>
                          <span className="block text-[13px] text-ink-700 mt-2">{L(a.why)}</span>
                          <span className="block text-[13px] text-ink-500 mt-1">{t('aiShowcase.swap.limitation', { text: L(a.limitation) })}</span>
                        </button>
                      </li>
                    )
                  })}
                </ul>
              )}
              <div className="mt-3 flex flex-wrap gap-2">
                <Button size="sm" disabled={!choice} onClick={confirm}>
                  {choice ? t('aiShowcase.swap.swapTo', { name: L(choice.exercise.name) }) : t('aiShowcase.swap.select')}
                </Button>
                <Button size="sm" variant="outline" onClick={() => setCompare(c => !c)}>{compare ? t('aiShowcase.common.backToList') : t('aiShowcase.common.compare')}</Button>
                {alternatives.length > PAGE && (
                  <Button size="sm" variant="ghost" onClick={() => { setOffset(o => (o + 1) % alternatives.length); setPicked(null) }}>
                    {t('aiShowcase.swap.another')}
                  </Button>
                )}
              </div>
            </>
          )}
        </Section>
      )}

      <Section title={t('aiShowcase.swap.equipmentNow')} aside={<Tag>{t('aiShowcase.swap.plannedOccupancy')}</Tag>} className="mt-6">
        <ul className="divide-y divide-ink-100">
          {visibleEquipment.map(e => (
            <li key={e} className="py-2.5 flex items-center justify-between gap-3">
              <span className="text-[14px] text-ink-900 min-w-0 truncate">{L(names[e])}</span>
              <div role="radiogroup" aria-label={t('aiShowcase.swap.statusOf', { name: L(names[e]) })} data-eq={e} className="flex shrink-0 rounded-pill bg-ink-100 p-0.5">
                {STATUSES.map(st => (
                  <button key={st} type="button" role="radio" aria-checked={status[e] === st}
                    onClick={() => setStatus(s => ({ ...s, [e]: st }))}
                    className={`h-8 px-2.5 rounded-pill text-[12px] font-semibold ${
                      status[e] === st ? (st === 'available' ? 'bg-surface text-ink-900 shadow-sm' : 'bg-amber-100 text-amber-800') : 'text-ink-500'}`}>
                    {t(`aiShowcase.swap.status.${st}`)}
                  </button>
                ))}
              </div>
            </li>
          ))}
        </ul>
        <Note>{t('aiShowcase.swap.statusNote')}</Note>
      </Section>
    </div>
  )
}
