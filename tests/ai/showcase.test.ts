/**
 * FitLink AI showcase: the 14 previews' registry, store and simulation rules.
 * Everything here is deterministic and local; nothing may touch the network.
 *
 *   npm test
 */
import { test, describe } from 'node:test'
import assert from 'node:assert/strict'

import { AI_CAPABILITIES, isOperational } from '../../src/lib/ai/capabilities.ts'
import { SHOWCASE_FEATURES, categoriesFor, featuresIn, neighbours } from '../../src/lib/ai/showcase/registry.ts'
import { showcase } from '../../src/lib/ai/showcase/store.ts'
import * as swap from '../../src/lib/ai/showcase/equipmentSwap.ts'
import * as rest from '../../src/lib/ai/showcase/restDay.ts'
import * as vault from '../../src/lib/ai/showcase/vault.ts'
import * as vibe from '../../src/lib/ai/showcase/vibeMatch.ts'
import * as pass from '../../src/lib/ai/showcase/crossPass.ts'
import * as social from '../../src/lib/ai/showcase/social.ts'
import * as voice from '../../src/lib/ai/showcase/voicePlan.ts'
import * as churn from '../../src/lib/ai/showcase/churn.ts'
import * as form from '../../src/lib/ai/showcase/formAudit.ts'
import * as style from '../../src/lib/ai/showcase/styleClone.ts'
import * as demand from '../../src/lib/ai/showcase/demand.ts'
import * as care from '../../src/lib/ai/showcase/maintenance.ts'
import * as pricing from '../../src/lib/ai/showcase/pricing.ts'
import * as traffic from '../../src/lib/ai/showcase/traffic.ts'
import { latinDigits } from '../../src/lib/ai/showcase/text.ts'

describe('registry', () => {
  test('one preview per planned capability, same ids and categories, none made operational', () => {
    assert.equal(SHOWCASE_FEATURES.length, 14)
    assert.deepEqual(SHOWCASE_FEATURES.map(f => f.id).sort(), AI_CAPABILITIES.map(c => c.id).sort())
    for (const f of SHOWCASE_FEATURES) assert.equal(AI_CAPABILITIES.find(c => c.id === f.id)!.entity, f.category)
    assert.ok(AI_CAPABILITIES.every(c => c.status === 'planned' && !isOperational(c)))
  })

  test('the viewer\'s own category comes first, all three always reachable', () => {
    assert.deepEqual(categoriesFor('gym'), ['gym', 'client', 'coach'])
    assert.deepEqual(categoriesFor('client'), ['client', 'coach', 'gym'])
    assert.equal(featuresIn('client').length + featuresIn('coach').length + featuresIn('gym').length, 14)
  })

  test('presentation order runs client, coach, gym without wrapping', () => {
    assert.deepEqual(neighbours('client.equipment-swap'), { prev: null, next: 'client.rest-day-concierge', index: 0, total: 14 })
    assert.equal(neighbours('client.social-stacking').next, 'coach.voice-to-plan')
    assert.equal(neighbours('gym.traffic-analytics').next, null)
  })
})

describe('store', () => {
  test('preview state survives navigation, resets per feature, and is dropped for another account', () => {
    showcase.useOwner('1:client')
    showcase.write('client.vibe-match', 'prefs', ['quiet'])
    showcase.write('gym.pricing-radar', 'price', 1000)
    showcase.go({ screen: 'directory', category: 'gym' })
    showcase.go({ screen: 'feature', id: 'client.vibe-match' })
    assert.deepEqual(showcase.read('client.vibe-match', 'prefs'), ['quiet'])
    showcase.reset('client.vibe-match')
    assert.equal(showcase.read('client.vibe-match', 'prefs'), undefined)
    assert.equal(showcase.read('gym.pricing-radar', 'price'), 1000)
    assert.equal(showcase.get().versions['client.vibe-match'], 1)
    showcase.startPresentation()
    assert.equal(showcase.get().presenting, true)
    showcase.exitPresentation()
    assert.deepEqual(showcase.get().view, { screen: 'chat' })
    showcase.useOwner('2:gym')
    assert.equal(showcase.read('gym.pricing-radar', 'price'), undefined)
  })
})

describe('equipment swap', () => {
  const src = swap.demoEquipmentSwapSource
  test('starts with the leg press busy and only that slot blocked', () => {
    const w = src.workout()
    assert.deepEqual(swap.blockedSlots(w, src.initialStatus()), ['leg-press'])
  })
  test('alternatives keep the movement pattern, use available equipment, and rank by shared muscles', () => {
    const w = src.workout()
    const alts = src.alternatives(w.items[0].exercise, src.initialStatus(), w.items.map(i => i.exercise.id))
    assert.ok(alts.length >= 3)
    assert.ok(alts.every(a => a.exercise.pattern === 'squat' && !a.exercise.equipment.includes('leg-press')))
    for (let i = 1; i < alts.length; i++) assert.ok(alts[i - 1].shared.length >= alts[i].shared.length)
    // The calf press needs the leg press: never offered for calves while it is busy.
    const calves = src.alternatives(w.items[3].exercise, src.initialStatus(), [])
    assert.ok(!calves.some(a => a.exercise.id === 'press-calf'))
  })
  test('confirm, undo and the equipment list follow the swap', () => {
    const w = src.workout()
    const st = src.initialStatus()
    const alt = src.alternatives(w.items[0].exercise, st, [])[0]
    const swapped = swap.applySwap(w, 'leg-press', alt.exercise)
    assert.equal(swapped.items[0].exercise.id, alt.exercise.id)
    assert.equal(swapped.items[0].original!.id, 'leg-press')
    assert.ok(!swap.requiredEquipment(swapped).includes('leg-press'))
    assert.deepEqual(swap.blockedSlots(swapped, st), [])
    const undone = swap.undoSwap(swapped, 'leg-press')
    assert.deepEqual(undone, w)
  })
  test('nothing usable gives an empty list, not a crash', () => {
    const st = Object.fromEntries(Object.keys(src.equipmentNames()).map(k => [k, 'occupied'])) as Record<swap.EquipmentId, swap.EquipmentStatus>
    assert.deepEqual(src.alternatives(src.workout().items[0].exercise, st, []), [])
  })
})

describe('rest day', () => {
  const base = rest.demoRestDaySource.initialInputs()
  test('rain or heat removes outdoor options; low recovery puts the lightest first', () => {
    const wet = rest.recommend({ ...base, weather: 'rain' })!
    assert.ok(wet.notPossible.some(x => x.activity.id === 'walking'))
    assert.ok([wet.pick, ...wet.alternatives].every(x => x.activity.id !== 'walking'))
    const low = rest.recommend({ ...base, recovery: 'low', preferred: [] })!
    assert.ok(['rest', 'mobility'].includes(low.pick.activity.id))
  })
  test('deterministic, and "suggest another" walks the ranking', () => {
    assert.deepEqual(rest.recommend(base, 0), rest.recommend(base, 0))
    assert.notEqual(rest.recommend(base, 0)!.pick.activity.id, rest.recommend(base, 1)!.pick.activity.id)
  })
  test('plan blocks add up to the session length', () => {
    const r = rest.recommend({ ...base, minutes: 45 })!
    if (r.pick.activity.id !== 'rest') assert.equal(rest.planFor(r.pick).reduce((s, b) => s + b.minutes, 0), r.pick.minutes)
  })
})

describe('progress vault', () => {
  const [a, b] = vault.VAULT_RECORDS
  test('free weights compare directly across gyms', () => {
    const sq = vault.VAULT_RECORDS.filter(r => r.exercise.en === 'Back squat')
    const r = vault.compareRecords(sq[0], sq[sq.length - 1])
    assert.equal(r.status, 'direct')
    assert.notEqual(sq[0].gymId, sq[sq.length - 1].gymId)
    assert.ok(a && b)
  })
  test('different machines are never treated as the same load', () => {
    const lp = vault.VAULT_RECORDS.filter(r => r.group === 'leg-press')
    const plate = lp.find(r => r.equipment.kind === 'plate-loaded')!
    const stack = lp.find(r => r.equipment.kind === 'selectorized')!
    const r = vault.compareRecords(plate, stack)
    assert.equal(r.status, 'limited')
    assert.ok(r.illustrativeFactor !== null)
    assert.ok(vault.VAULT_RECORDS.every(x => x.normalizedKg === null))
  })
  test('different movements are not comparable', () => {
    const bench = vault.VAULT_RECORDS.find(r => r.group === 'bench')!
    const row = vault.VAULT_RECORDS.find(r => r.group === 'row')!
    assert.equal(vault.compareRecords(bench, row).status, 'not-comparable')
  })
  test('PRs only between comparable records', () => {
    const prs = vault.personalRecords(vault.VAULT_RECORDS)
    const bestSquat = vault.VAULT_RECORDS.filter(r => r.exercise.en === 'Back squat').sort((x, y) => vault.estimatedMax(y) - vault.estimatedMax(x))[0]
    assert.ok(prs.has(bestSquat.id))
    // Each leg press machine keeps its own best.
    const lpPrs = vault.VAULT_RECORDS.filter(r => r.group === 'leg-press' && prs.has(r.id))
    assert.equal(lpPrs.length, 3)
  })
  test('filters combine', () => {
    const f = vault.filterRecords(vault.VAULT_RECORDS, { gym: 'pulse', group: 'all', brand: 'all', range: '30d', category: 'all' })
    assert.ok(f.length > 0 && f.every(r => r.gymId === 'pulse' && r.date >= '2026-09-13'))
  })
})

describe('vibe match', () => {
  test('ranking follows the picked preferences; score is the mean rating as a percentage', () => {
    const quiet = vibe.matchGyms(vibe.VIBE_GYMS, ['quiet'])
    assert.equal(quiet[0].gym.id, 'still')
    assert.equal(quiet[0].score, 100)
    const loud = vibe.matchGyms(vibe.VIBE_GYMS, ['energy', 'classes'])
    assert.equal(loud[0].gym.id, 'pulse')
    const mixed = vibe.matchGyms(vibe.VIBE_GYMS, ['quiet', 'strength'])
    const forge = mixed.find(m => m.gym.id === 'forge')!
    assert.equal(forge.score, 60)
    assert.ok(vibe.matchGyms(vibe.VIBE_GYMS, []).every(m => m.score === null))
  })
})

describe('cross-pass planner', () => {
  test('the demo week: correct per-gym costs and an honest saving', () => {
    const r = pass.planMonth(pass.demoCrossPassSource.initialInputs())
    assert.equal(r.visits, 16)
    assert.equal(r.individualTotal, 2500)
    assert.equal(r.pass.credits, 20)
    assert.equal(r.pass.tier!.price, 2400)
    assert.equal(r.passSaving, 100)
    assert.equal(r.lines.reduce((s, l) => s + l.cost, 0), r.individualTotal)
  })
  test('a pass that costs more is reported as costing more', () => {
    const r = pass.planMonth({ sessions: [{ day: 'Sat', activity: 'open-gym' }, { day: 'Mon', activity: 'open-gym' }], budget: 3000, maxKm: 7, preferredArea: 'any' })
    assert.equal(r.individualTotal, 800)
    assert.ok(r.passSaving! < 0)
    assert.equal(r.cheapest, 'individual')
  })
  test('closed days and distance limits are respected', () => {
    const r = pass.planMonth({ sessions: [{ day: 'Fri', activity: 'pilates' }], budget: 3000, maxKm: 7, preferredArea: 'any' })
    assert.deepEqual(r.unavailable, ['pilates'])
    const near = pass.planMonth({ sessions: [{ day: 'Mon', activity: 'boxing' }], budget: 3000, maxKm: 3, preferredArea: 'any' })
    assert.equal(near.assignment.boxing!.id, 'pulse')
  })
  test('the cheapest payment method per gym is chosen', () => {
    const forge = pass.FACILITIES.find(f => f.id === 'forge')!
    assert.equal(pass.facilityCost(forge, new Map([['open-gym', 12]])).method, 'membership')
    assert.equal(pass.facilityCost(forge, new Map([['open-gym', 4]])).cost, 400)
  })
})

describe('workout partners', () => {
  test('scores add up and change with the filters', () => {
    const f = social.demoSocialSource.initialFilters()
    const m = social.matchPartners(social.PARTNERS, f)
    assert.ok(m.every(x => x.score === x.parts.reduce((s, p) => s + p.points, 0)))
    assert.equal(m[0].profile.id, 'p1')
    assert.equal(m[0].sameArea, true)
    const boxing = social.matchPartners(social.PARTNERS, { ...f, activities: ['boxing'] })
    assert.deepEqual(boxing.map(x => x.profile.id), ['p3'])
    const yoga = social.matchPartners(social.PARTNERS, { ...f, activities: ['yoga'], slots: ['weekday-mornings'] })[0]
    assert.deepEqual(yoga.sharedTimes.map(x => x.en), ['Mon, Wed 7:30 am'])
    assert.equal(social.matchPartners(social.PARTNERS, { ...f, area: 'any' })[0].sameArea, false)
  })
})

describe('voice to plan', () => {
  test('reads what is said and flags what is not', () => {
    const r = voice.readTranscript(voice.SAMPLE_NOTES[0].transcript.en)
    assert.equal(r.clientId, 'sarah')
    const [ex, nut] = r.instructions
    assert.equal(ex.kind, 'add-exercise')
    if (ex.kind === 'add-exercise') {
      assert.equal(ex.exercise, 'Romanian deadlift'); assert.equal(ex.sets, 4); assert.equal(ex.weightKg, 60)
      assert.equal(ex.reps, null); assert.deepEqual(ex.missing, ['reps', 'day'])
    }
    assert.deepEqual(nut, { kind: 'nutrition', target: 'calories', change: 100, direction: -1, appliesTo: 'rest', missing: [] })
  })
  test('vague notes invent nothing', () => {
    const r = voice.readTranscript(voice.SAMPLE_NOTES[2].transcript.en)
    assert.ok(r.instructions.every(i => i.missing.length > 0 && !voice.canApply(i)))
    assert.ok(r.notes.length > 0)
  })
  test('applying changes only a copy, and only ready instructions', () => {
    const sarah = voice.VOICE_CLIENTS[0]
    const before = JSON.stringify(sarah.plan)
    const r = voice.readTranscript(voice.SAMPLE_NOTES[0].transcript.en)
    const ready = r.instructions.map(i => (i.kind === 'add-exercise' ? { ...i, day: 'Sunday' as const } : i))
    const out = voice.applyInstructions(sarah.plan, ready)
    assert.equal(out.plan.nutrition.restKcal, 1700)
    assert.equal(out.plan.nutrition.trainingKcal, 2000)
    assert.equal(out.plan.days.Sunday!.exercises.at(-1)!.name.en, 'Romanian deadlift')
    assert.deepEqual(out.changes[1], { kind: 'nutrition', target: 'calories', delta: -100, appliesTo: 'rest' })
    assert.equal(JSON.stringify(sarah.plan), before)
  })
})

describe('client engagement', () => {
  test('labels follow the stated rules', () => {
    const by = Object.fromEntries(churn.ENGAGEMENT_CLIENTS.map(c => [c.id, churn.assess(c)]))
    assert.equal(by.c1.level, 'elevated')
    assert.equal(by.c2.level, 'steady')
    // A paused client's pause is not counted as disengagement.
    assert.equal(by.c6.level, 'steady')
    assert.ok(by.c1.signals.filter(s => s.fired).length >= 3)
  })
  test('filters and ordering', () => {
    const all = churn.filterClients(churn.ENGAGEMENT_CLIENTS, { risk: 'all', consistency: 'all', recent: 'all', status: 'all' })
    assert.equal(all[0].client.id, 'c1')
    assert.ok(churn.filterClients(churn.ENGAGEMENT_CLIENTS, { risk: 'all', consistency: 'all', recent: 'older', status: 'all' })
      .every(x => x.client.lastSessionDaysAgo > 7))
  })
})

describe('video form review', () => {
  test('notes sit inside the clip and feedback is in timestamp order', () => {
    for (const c of form.CLIPS) assert.ok(c.notes.every(n => n.at >= 0 && n.at <= c.seconds))
    const clip = form.CLIPS[0]
    assert.equal(form.composeFeedback(clip, { n3: 'Slow the last rep', n1: 'Brace first' }, 'Good set.'),
      'Good set.\n00:04: Brace first\n00:12: Slow the last rep')
    assert.equal(form.depthAt(clip, 0), 0)
  })
})

describe('style drafts', () => {
  const p = style.demoStyleSource.initialProfile('en')
  test('changing a trait changes the draft; same settings give the same draft', () => {
    const a = style.composeDraft(p, 'missed', 0)
    assert.deepEqual(a, style.composeDraft(p, 'missed', 0))
    assert.notEqual(a.text, style.composeDraft({ ...p, tone: 'direct' }, 'missed', 0).text)
    assert.notEqual(a.text, style.composeDraft({ ...p, philosophy: 'habits' }, 'missed', 0).text)
    assert.ok(style.composeDraft({ ...p, length: 'short' }, 'missed', 0).text.length < a.text.length)
    assert.notEqual(a.text, style.composeDraft(p, 'missed', 1).text)
  })
  test('avoided phrases are removed and reported', () => {
    const d = style.composeDraft({ ...p, avoid: ['completely normal'] }, 'missed', 0)
    assert.ok(!/completely normal/i.test(d.text))
    assert.deepEqual(d.removed, ['completely normal'])
  })
})

describe('demand forecast', () => {
  test('scenario totals match the stated multipliers', () => {
    const normal = demand.forecast(demand.SCENARIOS[0])
    assert.equal(normal.scenarioTotal, normal.baselineTotal)
    assert.equal(normal.baselineTotal, 470)
    const high = demand.forecast(demand.SCENARIOS.find(s => s.id === 'high')!)
    assert.equal(high.scenarioTotal, high.hours.reduce((s, h) => s + Math.round(h.baseline * 1.3), 0))
    assert.ok(high.changePct > 25)
    for (const h of high.hours) assert.equal(h.staff, Math.max(1, Math.ceil(h.scenario / demand.STAFF_PER_CHECKINS)))
  })
  test('the match evening drops while the late hours rise', () => {
    const f = demand.forecast(demand.SCENARIOS.find(s => s.id === 'event')!)
    const at = (h: number) => f.hours.find(x => x.hour === h)!
    assert.ok(at(19).scenario < at(19).baseline)
    assert.ok(at(21).scenario > at(21).baseline)
    assert.equal(f.week.find(d => d.day === 'Sat')!.scenario, f.scenarioTotal)
  })
})

describe('equipment care', () => {
  const by = (id: string) => care.MACHINES.find(m => m.id === id)!
  test('statuses follow the rules', () => {
    assert.equal(care.evaluate(by('LP-01')).status, 'review')   // past its interval
    assert.equal(care.evaluate(by('SM-01')).status, 'review')   // open safety issue
    assert.equal(care.evaluate(by('TR-01')).status, 'monitor')  // 82% of interval, usage up
    assert.equal(care.evaluate(by('CB-02')).status, 'monitor')  // two open minor issues
    assert.equal(care.evaluate(by('TR-02')).status, 'normal')
  })
  test('usage, issues, service and a manual status move it', () => {
    let m = by('TR-02')
    m = care.addUsage(m, 250)
    assert.equal(care.evaluate(m).status, 'monitor')
    m = care.reportIssue(m, 'Display flickers', 'safety', '2026-10-13')
    assert.equal(m.issues[0].text.ar, 'Display flickers')
    assert.equal(care.evaluate(m).status, 'review')
    m = care.markServiced(m, '2026-10-13')
    assert.equal(m.hoursSinceService, 0)
    assert.ok(m.issues.every(i => !i.open))
    // Serviced, but the usage spike still trips the trend rule.
    assert.equal(care.evaluate(m).status, 'monitor')
    assert.ok(care.evaluate(m).reasons.some(r => r.code === 'usage-up'))
    const quiet = care.markServiced(by('TR-01'), '2026-10-13')
    assert.equal(care.evaluate({ ...quiet, weeklyHours: [30, 30, 30, 30, 30, 30, 30, 30] }).status, 'normal')
    assert.equal(care.evaluate({ ...m, manualStatus: 'normal' }).status, 'normal')
    assert.equal(care.evaluate({ ...m, manualStatus: 'normal' }).byRule, 'monitor')
  })
})

describe('pricing radar', () => {
  const forge = pricing.COMPETITORS.find(c => c.id === 'forge')!
  test('revenue arithmetic', () => {
    const s = pricing.scenario(1000, 400, forge)
    assert.equal(s.currentRevenue, 378_000)
    assert.equal(s.scenarioRevenue, 400_000)
    assert.equal(s.difference, 22_000)
    assert.equal(s.breakEvenMembers, 378)
    assert.deepEqual(s.vsBenchmark, { amount: 200, pct: 25 })
    assert.equal(pricing.median([600, 800, 1100, 1800, 1000]), 1000)
  })
  test('promotions follow the goal and segment', () => {
    assert.deepEqual(pricing.promotions(900, 420, 'grow', 'everyone'), [{ id: 'half-first', first: 450, price: 900, cost: 450 }])
    const off = pricing.promotions(900, 420, 'off-peak', 'students')
    assert.deepEqual(off.map(p => p.id), ['off-peak', 'student'])
    assert.deepEqual(off[0], { id: 'off-peak', off: 625, switchers: 42, loss: 11550, cover: 19 })
  })
})

describe('floor analytics', () => {
  test('occupancy follows period, day and range, capped at 100%', () => {
    const free = traffic.ZONES[0]
    assert.ok(traffic.occupancy(free, 'evening', 'Mon', 'this-week') > traffic.occupancy(free, 'morning', 'Mon', 'this-week'))
    assert.ok(traffic.occupancy(free, 'evening', 'Fri', 'this-week') < traffic.occupancy(free, 'evening', 'Mon', 'this-week'))
    assert.ok(traffic.ZONES.every(z => traffic.PERIODS.every(p => traffic.DAYS.every(d => traffic.occupancy(z, p.id, d, 'this-week') <= 1))))
  })
  test('summary reflects the selection', () => {
    const eve = traffic.readFloor('evening', 'Mon', 'this-week', 'all')
    assert.ok(eve.constrained.some(z => z.zone.id === 'free'))
    assert.equal(eve.recommendations[0].id, 'move-benches')
    const morn = traffic.readFloor('morning', 'Fri', 'this-week', 'all')
    assert.equal(morn.constrained.length, 0)
    const cables = traffic.readFloor('evening', 'Mon', 'this-week', 'cables')
    assert.ok(cables.zones.every(z => z.equipment.every(e => e.category === 'cables')))
  })
})

describe('arabic', () => {
  /** Every { en, ar } object reachable from the demo data. */
  function texts(x: unknown, out: { en: string; ar: string }[] = [], seen = new Set<unknown>()): { en: string; ar: string }[] {
    if (!x || typeof x !== 'object' || seen.has(x)) return out
    seen.add(x)
    const o = x as Record<string, unknown>
    if (typeof o.en === 'string' && typeof o.ar === 'string' && Object.keys(o).length === 2) { out.push(o as { en: string; ar: string }); return out }
    for (const v of Object.values(o)) texts(v, out, seen)
    return out
  }

  test('all demo content has English and Arabic', () => {
    const all = texts([
      swap.demoEquipmentSwapSource.workout(), swap.demoEquipmentSwapSource.equipmentNames(), swap.MUSCLE,
      rest.ACTIVITIES, rest.PLACE, rest.recommend(rest.demoRestDaySource.initialInputs()),
      vault.VAULT_GYMS, vault.VAULT_RECORDS, vault.GROUP_LABEL, vault.KIND, vibe.VIBE_GYMS, pass.FACILITIES, social.PARTNERS,
      voice.VOICE_CLIENTS, voice.SAMPLE_NOTES, churn.ENGAGEMENT_CLIENTS, churn.ENGAGEMENT_CLIENTS.map(churn.assess), form.CLIPS, form.FORM_CLIENTS,
      style.QUESTIONS, demand.SCENARIOS, demand.CLASSES, care.MACHINES, pricing.COMPETITORS, traffic.ZONES,
    ])
    assert.ok(all.length > 300, `found ${all.length}`)
    const arabic = /[؀-ۿ]/
    // Kept as written in both languages: numeric reps like "10".
    for (const x of all) {
      assert.ok(x.en.trim() && x.ar.trim(), JSON.stringify(x))
      if (/[a-z]{3,}/i.test(x.en)) assert.ok(arabic.test(x.ar), `${x.en} → ${x.ar}`)
    }
  })

  test('the Arabic voice notes read the same as the English ones', () => {
    const strip = (r: ReturnType<typeof voice.readTranscript>) =>
      r.instructions.map(i => ({ ...i, exercise: undefined, from: undefined, to: undefined }))
    for (const n of voice.SAMPLE_NOTES) {
      const en = voice.readTranscript(n.transcript.en), ar = voice.readTranscript(n.transcript.ar)
      assert.equal(ar.clientId, en.clientId, n.id)
      assert.deepEqual(ar.notes, en.notes, n.id)
      assert.deepEqual(strip(ar), strip(en), n.id)
    }
    const r = voice.readTranscript(voice.SAMPLE_NOTES[1].transcript.ar)
    const out = voice.applyInstructions(voice.VOICE_CLIENTS[2].plan, r.instructions)
    assert.equal(out.changes[0].kind, 'swapped')
    assert.equal(out.plan.days.Thursday!.exercises[0].name.ar, 'البلغاري سبليت سكوات')
  })

  test('Arabic digits and diacritics are understood', () => {
    assert.equal(latinDigits('٦٠ كيلو'), '60 كيلو')
    const r = voice.readTranscript('أعطِ سارة ٣ مجموعات سكوات بوزن ٨٠ كيلو يوم الأحد، وزِد البروتين بمقدار ٢٠ في أيام التمرين.')
    assert.equal(r.clientId, 'sarah')
    const [add, nut] = r.instructions
    assert.deepEqual({ ...add, missing: undefined }, { kind: 'add-exercise', exercise: 'سكوات', sets: 3, reps: null, weightKg: 80, day: 'Sunday', missing: undefined })
    assert.deepEqual(nut, { kind: 'nutrition', target: 'protein', change: 20, direction: 1, appliesTo: 'training', missing: [] })
  })

  test('Arabic drafts follow the same settings', () => {
    const p = style.demoStyleSource.initialProfile('ar')
    const a = style.composeDraft(p, 'missed', 0, 'ar')
    assert.match(a.text, /[؀-ۿ]/)
    assert.notEqual(a.text, style.composeDraft({ ...p, tone: 'direct' }, 'missed', 0, 'ar').text)
    assert.ok(style.composeDraft({ ...p, length: 'short' }, 'missed', 0, 'ar').text.length < a.text.length)
    const d = style.composeDraft({ ...p, avoid: ['طبيعي تماماً'] }, 'missed', 0, 'ar')
    assert.ok(!d.text.includes('طبيعي تماماً'))
    assert.deepEqual(d.removed, ['طبيعي تماماً'])
  })
})
