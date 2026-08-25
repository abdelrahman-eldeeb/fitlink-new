#!/usr/bin/env node
/**
 * Keeps the two translation files honest about each other.
 *
 * Reports:
 *   1. keys present in en/ but missing from ar/  (these render English)
 *   2. keys present in ar/ but missing from en/  (usually a typo — nothing reads them)
 *   3. placeholders used in ar/ that en/ never supplies — those render literally
 *      as "{{whatever}}" on screen. The reverse (ar dropping a placeholder en
 *      has) is fine and often correct: an Arabic singular form usually reads
 *      better as "نقطة ولاء واحدة" than as "١ نقطة ولاء".
 *
 * It deliberately does NOT compare the values: en and ar are independent by
 * design, and editing one must never be treated as a reason to touch the other.
 *
 *   node scripts/check-i18n.mjs
 */
import { readFileSync } from 'node:fs'
import { fileURLToPath } from 'node:url'
import { dirname, join } from 'node:path'

const root = join(dirname(fileURLToPath(import.meta.url)), '..')
const load = (lng) =>
  JSON.parse(readFileSync(join(root, 'src/locales', lng, 'translation.json'), 'utf8'))

/** Arabic needs up to six plural forms where English needs two, so a key that
 *  differs only by a plural suffix is not a mismatch. */
const PLURAL_SUFFIX = /_(zero|one|two|few|many|other)$/

function flatten(node, prefix = '', out = new Map()) {
  for (const [k, v] of Object.entries(node)) {
    const path = prefix ? `${prefix}.${k}` : k
    if (v && typeof v === 'object' && !Array.isArray(v)) flatten(v, path, out)
    else out.set(path, String(v))
  }
  return out
}

const base = (key) => key.replace(PLURAL_SUFFIX, '')
const placeholders = (value) => new Set([...value.matchAll(/\{\{(\w+)/g)].map((m) => m[1]))

const en = flatten(load('en'))
const ar = flatten(load('ar'))
const arBases = new Set([...ar.keys()].map(base))
const enBases = new Set([...en.keys()].map(base))

const missingInAr = [...en.keys()].filter((k) => !arBases.has(base(k)))
const orphanInAr = [...ar.keys()].filter((k) => !enBases.has(base(k)))
// Only ar-side placeholders with no en counterpart matter: those are variables
// no call site passes, so they reach the screen as raw {{braces}}.
const unknownPlaceholder = [...ar.keys()].flatMap((k) => {
  const enValue = en.get(k) ?? en.get(base(k)) ?? en.get(base(k) + '_other')
  if (enValue === undefined) return []
  const known = placeholders(enValue)
  const extra = [...placeholders(ar.get(k))].filter((v) => !known.has(v) && v !== 'count')
  return extra.length ? [`${k}  →  {{${extra.join('}}, {{')}}}`] : []
})

const report = (label, keys) => {
  if (!keys.length) return 0
  console.log(`\n${label} (${keys.length}):`)
  for (const k of keys) console.log(`  ${k}`)
  return keys.length
}

console.log(`en: ${en.size} keys   ar: ${ar.size} keys`)
let problems = 0
problems += report('Missing from ar/ — these will render English', missingInAr)
problems += report('Present in ar/ but not en/ — nothing reads these', orphanInAr)
problems += report('Placeholder in ar/ that en/ never supplies', unknownPlaceholder)

if (!problems) console.log('\nBoth files cover the same keys.')
process.exit(problems ? 1 : 0)
