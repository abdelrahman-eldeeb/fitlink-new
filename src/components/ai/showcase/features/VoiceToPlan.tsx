import { useTranslation } from 'react-i18next'
import { AlertTriangle, Check, Mic, Play } from 'lucide-react'
import { Button } from '../../../Button'
import {
  WEEKDAYS, applyInstructions, canApply, demoVoicePlanSource as source,
  type Change, type DemoPlan, type Field, type Instruction, type Reading, type Weekday,
} from '../../../../lib/ai/showcase/voicePlan'
import { Chips, Note, Processing, Section, Select, Tag, useDay, useDemoState, useL, useLang, useList, useProcess } from '../kit'

const ID = 'coach.voice-to-plan' as const
const V = 'aiShowcase.voice'

/** Deterministic waveform from the transcript, so a sample always looks the same. */
function wave(text: string, n = 44) {
  return Array.from({ length: n }, (_, i) => 0.25 + 0.75 * Math.abs(Math.sin((text.charCodeAt(i % text.length) + i * 7) / 9)))
}

export function VoiceToPlan() {
  const { t } = useTranslation()
  const L = useL()
  const lang = useLang()
  const day = useDay()
  const clients = source.clients()
  const samples = source.samples()
  const [clientId, setClientId] = useDemoState(ID, 'client', clients[0].id)
  const [sampleId, setSampleId] = useDemoState(ID, 'sample', samples[0].id)
  const [transcript, setTranscript] = useDemoState<string | null>(ID, 'transcript', null)
  const [reading, setReading] = useDemoState<Reading | null>(ID, 'reading', null)
  const [edits, setEdits] = useDemoState<Instruction[]>(ID, 'edits', [])
  const [plans, setPlans] = useDemoState<Record<string, DemoPlan>>(ID, 'plans', () => Object.fromEntries(clients.map(c => [c.id, c.plan])))
  const [applied, setApplied] = useDemoState<Change[] | null>(ID, 'applied', null)
  const { busy, run } = useProcess(800)
  const client = clients.find(c => c.id === clientId)!
  const sample = samples.find(s => s.id === sampleId)!
  const ready = edits.filter(canApply)
  const named = reading?.clientId ? clients.find(c => c.id === reading.clientId) : null

  function transcribe() {
    setApplied(null)
    run(t(`${V}.transcribing`), () => {
      // The note is "spoken" in the app's language.
      const text = sample.transcript[lang]
      setTranscript(text)
      const r = source.read(text)
      setReading(r); setEdits(r.instructions)
    })
  }
  function reread() {
    if (transcript === null) return
    run(t(`${V}.reading`), () => { const r = source.read(transcript); setReading(r); setEdits(r.instructions); setApplied(null) })
  }
  function patch(k: number, p: Partial<Instruction>) {
    setEdits(list => list.map((x, j) => (j === k ? ({ ...x, ...p } as Instruction) : x)))
  }
  function apply() {
    const { plan, changes } = applyInstructions(plans[clientId], ready)
    setPlans(p => ({ ...p, [clientId]: plan }))
    setApplied(changes)
  }
  const describe = (c: Change): string => {
    switch (c.kind) {
      case 'added': return t(c.weightKg !== null ? `${V}.changeAddedKg` : `${V}.changeAdded`, { day: day(c.day, true), name: c.name, sets: c.sets, kg: c.weightKg })
      case 'swapped': return t(`${V}.changeSwapped`, { day: day(c.day, true), from: c.from, to: c.to })
      case 'not-found': return t(`${V}.changeNotFound`, { day: day(c.day, true), from: c.from })
      case 'nutrition': return t(`${V}.change.${c.target}`, { delta: `${c.delta > 0 ? '+' : '−'}${Math.abs(c.delta)}`, days: t(`${V}.days.${c.appliesTo}`) })
    }
  }

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${V}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${V}.moat`)}</p>
        </div>
        <Tag>{t(`${V}.demoMode`)}</Tag>
      </div>

      <Section title={t(`${V}.client`)} className="mt-5">
        <Chips label={t(`${V}.client`)} value={clientId} onChange={v => { setClientId(v as string); setApplied(null) }}
          options={clients.map(c => ({ value: c.id, label: L(c.name) }))} />
      </Section>

      <Section title={t(`${V}.voiceNote`)} aside={<Tag>{t(`${V}.plannedRecording`)}</Tag>}>
        <div className="rounded-card border p-3.5">
          <div className="flex items-center gap-3">
            <button type="button" disabled aria-label={t(`${V}.recordUnavailable`)}
              className="w-11 h-11 shrink-0 rounded-full bg-ink-100 text-ink-500 flex items-center justify-center cursor-not-allowed">
              <Mic size={20} />
            </button>
            <div className="flex-1 min-w-0">
              <p className="text-[14px] font-semibold text-ink-900 truncate">{L(sample.label)}</p>
              <p className="text-caption text-ink-500 tabular-nums">{t(`${V}.sampleLength`, { s: `0:${String(sample.seconds).padStart(2, '0')}` })}</p>
            </div>
            <Play size={18} className="text-ink-500 shrink-0 rtl-mirror" aria-hidden />
          </div>
          <div aria-hidden className="mt-3 flex items-center gap-[3px] h-8">
            {wave(sample.transcript.en).map((h, i) => (
              <span key={i} className="flex-1 rounded-full bg-border-brand" style={{ height: `${h * 100}%` }} />
            ))}
          </div>
        </div>
        <p className="text-caption text-ink-500 mt-3 mb-1.5">{t(`${V}.loadSample`)}</p>
        <Chips label={t(`${V}.samples`)} value={sampleId} onChange={v => { setSampleId(v as string); setTranscript(null); setReading(null); setEdits([]); setApplied(null) }}
          options={samples.map(s => ({ value: s.id, label: L(s.label) }))} />
        <div className="mt-3"><Button size="sm" disabled={!!busy} onClick={transcribe}>{t(`${V}.transcribe`)}</Button></div>
      </Section>

      {busy && <Processing label={busy} />}

      {!busy && transcript !== null && reading && (
        <>
          <Section title={t(`${V}.transcript`)} aside={<Tag>{t('aiShowcase.common.simulated')}</Tag>}>
            <textarea value={transcript} onChange={e => setTranscript(e.target.value)} rows={3} aria-label={t(`${V}.transcript`)} dir="auto"
              className="w-full rounded-input border bg-surface px-3 py-2.5 text-[15px] leading-6 text-ink-900 outline-none focus:border-border-brand" />
            <button type="button" onClick={reread} className="mt-1 text-sm font-semibold text-brand">{t(`${V}.readAgain`)}</button>
          </Section>

          <Section title={t(`${V}.understood`)}>
            {named && named.id !== clientId && (
              <p className="mb-3 flex gap-2 text-[13px] text-amber-800 bg-amber-50 rounded-input px-3 py-2">
                <AlertTriangle size={15} className="shrink-0 mt-0.5" aria-hidden />
                {t(`${V}.mismatch`, { named: L(named.first), selected: L(client.first) })}
              </p>
            )}
            {reading.notes.map(n => <p key={n} className="text-caption text-ink-500 mb-2">{t(`${V}.note.${n}`)}</p>)}
            <ol className="space-y-3">
              {edits.map((ins, k) => <InstructionCard key={k} ins={ins} onChange={p => patch(k, p)} />)}
            </ol>
            {edits.length > 0 && (
              <div className="mt-4">
                <Button size="sm" disabled={ready.length === 0} onClick={apply}>
                  {ready.length === 0 ? t(`${V}.fillMissing`) : t(`${V}.apply`, { n: ready.length, name: L(client.first) })}
                </Button>
                {ready.length < edits.length && ready.length > 0 && (
                  <p className="text-caption text-amber-700 mt-2">{t(`${V}.leftOut`, { n: edits.length - ready.length })}</p>
                )}
              </div>
            )}
          </Section>
        </>
      )}

      {applied && (
        <Section title={t(`${V}.planOf`, { name: L(client.first) })} className="mt-6">
          <p className="flex items-center gap-1.5 text-[14px] font-semibold text-success"><Check size={16} aria-hidden /> {t(`${V}.updated`)}</p>
          <ul className="mt-1 text-caption text-ink-700 list-disc ps-5">{applied.map((c, k) => <li key={k}>{describe(c)}</li>)}</ul>
          <PlanView plan={plans[clientId]} />
          <Note>{t(`${V}.demoNote`)}</Note>
        </Section>
      )}
    </div>
  )
}

function InstructionCard({ ins, onChange }: { ins: Instruction; onChange: (p: Partial<Instruction>) => void }) {
  const { t } = useTranslation()
  const day = useDay()
  const list = useList()
  const missing = new Set(ins.missing)
  const notSaid = (f: Field) => (missing.has(f) ? ` ${t(`${V}.notSaid`)}` : '')
  const num = (v: string) => (v.trim() === '' ? null : Number(v))
  const without = (f: Field) => ins.missing.filter(m => m !== f)
  const field = 'w-full h-10 rounded-input border bg-surface px-2.5 text-[15px] text-ink-900 outline-none focus:border-border-brand'
  const label = 'block text-caption text-ink-500 mb-1'
  const ok = canApply(ins)
  return (
    <li className={`rounded-card border p-3.5 ${ok ? '' : 'border-amber-200'}`}>
      <p className="text-overline uppercase text-ink-500">
        {ins.kind === 'nutrition' ? t(`${V}.kind.nutrition.${ins.target}`) : t(`${V}.kind.${ins.kind}`)}
        {!ok && <span className="normal-case tracking-normal text-amber-700"> · {t(`${V}.needsReview`)}</span>}
      </p>
      {ins.kind === 'nutrition' ? (
        <div className="grid grid-cols-2 gap-2 mt-2">
          <label><span className={label}>{t(`${V}.f.change`)}{notSaid('amount')}</span>
            <input className={field} inputMode="numeric" value={ins.change ?? ''} placeholder={t(ins.target === 'protein' ? `${V}.grams` : `${V}.kcal`)}
              onChange={e => onChange({ change: num(e.target.value), missing: without('amount') } as Partial<Instruction>)} />
          </label>
          <Select label={t(`${V}.f.direction`)} value={String(ins.direction)} onChange={v => onChange({ direction: Number(v) as 1 | -1 } as Partial<Instruction>)}
            options={[{ value: '-1', label: t(`${V}.reduce`) }, { value: '1', label: t(`${V}.increase`) }]} />
          <Select label={t(`${V}.f.days`) + notSaid('days')} value={ins.appliesTo ?? ''} className="col-span-2"
            onChange={v => onChange({ appliesTo: (v || null) as 'rest' | 'training' | 'all' | null, missing: without('days') } as Partial<Instruction>)}
            options={[{ value: '', label: t(`${V}.chooseDays`) }, { value: 'rest', label: t(`${V}.days.rest`) }, { value: 'training', label: t(`${V}.days.training`) }, { value: 'all', label: t(`${V}.days.all`) }]} />
        </div>
      ) : (
        <div className="grid grid-cols-2 gap-2 mt-2">
          {ins.kind === 'swap-exercise' ? (
            <>
              <label><span className={label}>{t(`${V}.f.replace`)}</span><input dir="auto" className={field} value={ins.from} onChange={e => onChange({ from: e.target.value } as Partial<Instruction>)} /></label>
              <label><span className={label}>{t(`${V}.f.with`)}</span><input dir="auto" className={field} value={ins.to} onChange={e => onChange({ to: e.target.value } as Partial<Instruction>)} /></label>
            </>
          ) : (
            <label className="col-span-2"><span className={label}>{t(`${V}.f.exercise`)}</span><input dir="auto" className={field} value={ins.exercise} onChange={e => onChange({ exercise: e.target.value } as Partial<Instruction>)} /></label>
          )}
          <label><span className={label}>{t(`${V}.f.sets`)}{notSaid('sets')}</span>
            <input className={field} inputMode="numeric" value={ins.sets ?? ''} onChange={e => onChange({ sets: num(e.target.value), missing: without('sets') } as Partial<Instruction>)} /></label>
          <label><span className={label}>{t(`${V}.f.reps`)}{notSaid('reps')}</span>
            <input className={field} value={ins.reps ?? ''} placeholder={t(`${V}.coachToSet`)} onChange={e => onChange({ reps: e.target.value || null, missing: without('reps') } as Partial<Instruction>)} /></label>
          <label><span className={label}>{t(`${V}.f.weight`)}{notSaid('weight')}</span>
            <input className={field} inputMode="decimal" value={ins.weightKg ?? ''} onChange={e => onChange({ weightKg: num(e.target.value), missing: without('weight') } as Partial<Instruction>)} /></label>
          <Select label={t(`${V}.f.day`) + notSaid('day')} value={ins.day ?? ''}
            onChange={v => onChange({ day: (v || null) as Weekday | null, missing: without('day') } as Partial<Instruction>)}
            options={[{ value: '', label: t(`${V}.chooseDay`) }, ...WEEKDAYS.map(d => ({ value: d, label: day(d, true) }))]} />
        </div>
      )}
      {ins.missing.length > 0 && (
        <p className="text-caption text-amber-700 mt-2">{t(`${V}.missingList`, { fields: list(ins.missing.map(f => t(`${V}.field.${f}`))) })}</p>
      )}
    </li>
  )
}

function PlanView({ plan }: { plan: DemoPlan }) {
  const { t } = useTranslation()
  const L = useL()
  const day = useDay()
  return (
    <div className="mt-3">
      {WEEKDAYS.filter(d => plan.days[d]).map(d => (
        <div key={d} className="py-2.5 border-b border-ink-100">
          <p className="text-[14px] font-semibold text-ink-900">{day(d, true)} <span className="text-ink-500 font-medium">· {L(plan.days[d]!.focus)}</span></p>
          <ul className="mt-1 space-y-0.5">
            {plan.days[d]!.exercises.map((e, k) => (
              <li key={k} className="flex justify-between gap-3 text-[13px]">
                <span className="text-ink-700">{L(e.name)}</span>
                <span className="text-ink-500 tabular-nums"><bdi>{e.sets} × {e.reps ? L(e.reps) : t(`${V}.coachToSet`)}</bdi>{e.weightKg !== null ? ` · ${t('aiShowcase.common.kg', { n: e.weightKg })}` : ''}</span>
              </li>
            ))}
          </ul>
        </div>
      ))}
      <div className="py-2.5 grid grid-cols-3 gap-2 text-[13px]">
        <p><span className="block text-num-m text-ink-900 tabular-nums">{plan.nutrition.trainingKcal}</span><span className="text-caption text-ink-500">{t(`${V}.kcalTraining`)}</span></p>
        <p><span className="block text-num-m text-ink-900 tabular-nums">{plan.nutrition.restKcal}</span><span className="text-caption text-ink-500">{t(`${V}.kcalRest`)}</span></p>
        <p><span className="block text-num-m text-ink-900 tabular-nums">{t(`${V}.proteinG`, { n: plan.nutrition.proteinG })}</span><span className="text-caption text-ink-500">{t(`${V}.protein`)}</span></p>
      </div>
    </div>
  )
}
