import { useEffect, useRef, useState } from 'react'
import { useTranslation } from 'react-i18next'
import { Check, Pause, Play } from 'lucide-react'
import { Button } from '../../../Button'
import {
  composeFeedback, depthAt, demoFormAuditSource as source, formatTime, type SampleClip,
} from '../../../../lib/ai/showcase/formAudit'
import { Chips, Note, Processing, Section, Tag, useDemoState, useL, useProcess } from '../kit'

const ID = 'coach.form-auditor' as const
const F = 'aiShowcase.video'

export function VideoFormReview() {
  const { t } = useTranslation()
  const L = useL()
  const clients = source.clients()
  const [clientId, setClientId] = useDemoState(ID, 'client', clients[0].id)
  const client = clients.find(c => c.id === clientId)!
  const [clipId, setClipId] = useDemoState(ID, 'clip', client.clips[0])
  const clip = source.clip(client.clips.includes(clipId) ? clipId : client.clips[0])
  const [loadedFor, setLoadedFor] = useDemoState<string | null>(ID, 'loaded', null)
  const [active, setActive] = useDemoState<string | null>(ID, 'active', null)
  const [perNote, setPerNote] = useDemoState<Record<string, string>>(ID, 'perNote', {})
  const [summary, setSummary] = useDemoState(ID, 'summary', '')
  const [approved, setApproved] = useDemoState(ID, 'approved', false)
  const [time, setTime] = useState(0)
  const [playing, setPlaying] = useState(false)
  const { busy, run } = useProcess(900)
  const loaded = loadedFor === `${clientId}:${clip.id}`

  // Playback: advance the clock while playing, stop at the end.
  const last = useRef<number | null>(null)
  useEffect(() => {
    if (!playing) { last.current = null; return }
    let raf = 0
    const tick = (now: number) => {
      if (last.current !== null) {
        setTime(x => {
          const next = x + (now - last.current!) / 1000
          if (next >= clip.seconds) { setPlaying(false); return clip.seconds }
          return next
        })
      }
      last.current = now
      raf = requestAnimationFrame(tick)
    }
    raf = requestAnimationFrame(tick)
    return () => cancelAnimationFrame(raf)
  }, [playing, clip.seconds])

  function choose(c: string, clipKey: string) {
    setClientId(c); setClipId(clipKey); setTime(0); setPlaying(false); setActive(null); setPerNote({}); setSummary(''); setApproved(false)
  }
  function seek(x: number) { setPlaying(false); setTime(Math.max(0, Math.min(clip.seconds, x))) }
  const preview = composeFeedback(clip, perNote, summary)

  return (
    <div>
      <div className="flex items-start justify-between gap-3">
        <div>
          <h3 className="text-h2 text-ink-900">{t(`${F}.title`)}</h3>
          <p className="text-caption text-ink-500 mt-1">{t(`${F}.hint`)}</p>
        </div>
        <Tag>{t(`${F}.simulated`)}</Tag>
      </div>

      <Section title={t(`${F}.clientExercise`)} className="mt-5">
        <Chips label={t(`${F}.client`)} value={clientId} onChange={v => { const c = clients.find(x => x.id === v)!; choose(c.id, c.clips[0]) }}
          options={clients.map(c => ({ value: c.id, label: L(c.name) }))} />
        <div className="mt-2">
          <Chips label={t(`${F}.exercise`)} value={clip.id} onChange={v => choose(clientId, v as string)}
            options={client.clips.map(k => ({ value: k, label: L(source.clip(k).exercise) }))} />
        </div>
      </Section>

      <Section title={L(clip.exercise)} aside={<Tag>{t(`${F}.sampleClip`)}</Tag>}>
        <div className="rounded-card overflow-hidden bg-hero-panel">
          <Figure clip={clip} t={time} />
        </div>
        <div dir="ltr" className="mt-2 flex items-center gap-3">
          <button type="button" onClick={() => { if (time >= clip.seconds) setTime(0); setPlaying(p => !p) }}
            aria-label={playing ? t(`${F}.pause`) : t(`${F}.play`)}
            className="w-10 h-10 shrink-0 rounded-full bg-brand-fill text-on-fill flex items-center justify-center focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand focus-visible:ring-offset-2">
            {playing ? <Pause size={18} /> : <Play size={18} />}
          </button>
          <div className="relative flex-1">
            <input type="range" min={0} max={clip.seconds} step={0.1} value={time} onChange={e => seek(Number(e.target.value))}
              aria-label={t(`${F}.seek`)} data-seek className="w-full accent-[var(--color-brand-fill)]" />
            {loaded && clip.notes.map(n => (
              <button key={n.id} type="button" onClick={() => { seek(n.at); setActive(n.id) }} aria-label={t(`${F}.jumpTo`, { time: formatTime(n.at) })}
                className={`absolute -top-1.5 w-2.5 h-2.5 rounded-full -translate-x-1/2 ${active === n.id ? 'bg-amber-500' : 'bg-brand-fill'}`}
                style={{ left: `${(n.at / clip.seconds) * 100}%` }} />
            ))}
          </div>
          <span className="text-caption text-ink-500 tabular-nums w-20 text-end">{formatTime(time)} / {formatTime(clip.seconds)}</span>
        </div>
      </Section>

      {!loaded && !busy && (
        <div className="mt-4">
          <Button size="sm" onClick={() => run(t(`${F}.preparing`), () => setLoadedFor(`${clientId}:${clip.id}`))}>{t(`${F}.loadReview`)}</Button>
          <Note>{t(`${F}.loadNote`)}</Note>
        </div>
      )}
      {busy && <Processing label={busy} />}

      {loaded && (
        <>
          <Section title={t(`${F}.notes`)} aside={<span className="text-caption text-ink-500">{t(`${F}.toCheck`, { n: clip.notes.length })}</span>}>
            <ol className="divide-y divide-ink-100 border-y border-ink-100">
              {clip.notes.map(n => (
                <li key={n.id} className={active === n.id ? 'bg-surface-tint-1 -mx-4 px-4' : ''}>
                  <button type="button" onClick={() => { seek(n.at); setActive(n.id) }} data-note={n.id}
                    className="w-full text-start py-3 flex gap-3 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-border-brand rounded-input">
                    <span className="text-num-m text-brand tabular-nums shrink-0 w-14">{formatTime(n.at)}</span>
                    <span className="min-w-0">
                      <span className="block text-[14px] font-semibold text-ink-900">{L(n.title)}</span>
                      <span className="block text-caption text-ink-500 mt-0.5">{t(`${F}.area.${n.area}`)} · {L(n.detail)}</span>
                      {perNote[n.id]?.trim() && <span className="block text-caption text-success mt-1">{t(`${F}.noteAdded`)}</span>}
                    </span>
                  </button>
                  {active === n.id && (
                    <label className="block pb-3">
                      <span className="block text-caption text-ink-500 mb-1">{t(`${F}.yourNote`, { time: formatTime(n.at) })}</span>
                      <textarea rows={2} value={perNote[n.id] ?? ''} disabled={approved} dir="auto"
                        onChange={e => setPerNote(p => ({ ...p, [n.id]: e.target.value }))}
                        placeholder={t(`${F}.notePlaceholder`)}
                        className="w-full rounded-input border bg-surface px-3 py-2 text-[15px] text-ink-900 outline-none focus:border-border-brand" />
                    </label>
                  )}
                </li>
              ))}
            </ol>
            <Note>{t(`${F}.promptsNote`)}</Note>
          </Section>

          <Section title={t(`${F}.feedback`)}>
            <label className="block">
              <span className="block text-caption text-ink-500 mb-1">{t(`${F}.overall`)}</span>
              <textarea rows={3} value={summary} disabled={approved} onChange={e => setSummary(e.target.value)} dir="auto"
                placeholder={t(`${F}.overallPlaceholder`)}
                className="w-full rounded-input border bg-surface px-3 py-2.5 text-[15px] text-ink-900 outline-none focus:border-border-brand" />
            </label>
            <p className="text-caption text-ink-500 mt-4 mb-1.5">{t(`${F}.clientSees`, { name: L(client.name).split(' ')[0] })}</p>
            {preview ? (
              <div dir="auto" className="rounded-card rounded-ss-[6px] bg-[var(--color-page)] px-3.5 py-2.5 text-[14px] text-ink-900 whitespace-pre-wrap" data-preview>{preview}</div>
            ) : <p className="text-[14px] text-ink-500">{t(`${F}.addSomething`)}</p>}
            <div className="mt-3">
              {approved
                ? <p className="inline-flex items-center gap-1.5 text-sm font-semibold text-success"><Check size={16} aria-hidden /> {t(`${F}.approved`)}</p>
                : <Button size="sm" disabled={!preview} onClick={() => setApproved(true)}>{t(`${F}.approve`)}</Button>}
            </div>
          </Section>
        </>
      )}
    </div>
  )
}

/** A drawn lifter whose position follows the clip time: the stand-in for real footage. */
function Figure({ clip, t }: { clip: SampleClip; t: number }) {
  const { t: tr } = useTranslation()
  const L = useL()
  const d = depthAt(clip, t)
  const ankle = { x: 150, y: 196 }
  let knee, hip, shoulder, head, hand, elbow
  const rad = (deg: number) => (deg * Math.PI) / 180
  if (clip.kind === 'hinge') {
    knee = { x: 154 + 6 * d, y: 158 }
    hip = { x: 150 - 22 * d, y: 120 + 6 * d }
    const th = rad(72 * d)
    shoulder = { x: hip.x + 56 * Math.sin(th), y: hip.y - 56 * Math.cos(th) }
    head = { x: shoulder.x + 14 * Math.sin(th), y: shoulder.y - 14 * Math.cos(th) }
    hand = { x: shoulder.x, y: shoulder.y + 50 }
    elbow = { x: shoulder.x, y: shoulder.y + 25 }
  } else if (clip.kind === 'squat') {
    hip = { x: 150 - 30 * d, y: 120 + 44 * d }
    knee = { x: 154 + 20 * d, y: 158 - 2 * d }
    const th = rad(8 + 34 * d)
    shoulder = { x: hip.x + 56 * Math.sin(th), y: hip.y - 56 * Math.cos(th) }
    head = { x: shoulder.x + 14 * Math.sin(th), y: shoulder.y - 14 * Math.cos(th) }
    hand = { x: shoulder.x - 6, y: shoulder.y + 2 }
    elbow = { x: shoulder.x - 16, y: shoulder.y + 18 }
  } else {
    hip = { x: 150, y: 120 }
    knee = { x: 151, y: 158 }
    shoulder = { x: 150, y: 64 }
    head = { x: 152, y: 50 }
    hand = { x: 160 - 8 * d, y: 66 - 52 * d }
    elbow = { x: 170 - 12 * d, y: 82 - 40 * d }
  }
  const limb = (a: { x: number; y: number }, b: { x: number; y: number }) =>
    <line x1={a.x} y1={a.y} x2={b.x} y2={b.y} stroke="#E2E8F0" strokeWidth={7} strokeLinecap="round" />
  const rep = Math.min(clip.reps, Math.floor(t / (clip.seconds / clip.reps)) + 1)
  return (
    <svg viewBox="0 0 300 210" className="w-full h-auto block" role="img" direction="ltr"
      aria-label={tr(`${F}.clipLabel`, { exercise: L(clip.exercise), time: formatTime(t) })}>
      <line x1={20} x2={280} y1={198} y2={198} stroke="#475569" strokeWidth={2} />
      {limb(ankle, knee)}{limb(knee, hip)}{limb(hip, shoulder)}{limb(shoulder, elbow)}{limb(elbow, hand)}
      <line x1={ankle.x} y1={ankle.y} x2={ankle.x + 16} y2={ankle.y} stroke="#E2E8F0" strokeWidth={7} strokeLinecap="round" />
      <circle cx={head.x} cy={head.y} r={11} fill="#E2E8F0" />
      <circle cx={hand.x} cy={hand.y} r={15} fill="none" stroke="#00C4CC" strokeWidth={5} />
      <text x={14} y={20} fontSize="11" fill="#94A3B8">{formatTime(t)}</text>
      <text x={286} y={20} fontSize="11" fill="#94A3B8" textAnchor="end">{tr(`${F}.rep`, { n: rep, total: clip.reps })}</text>
    </svg>
  )
}
