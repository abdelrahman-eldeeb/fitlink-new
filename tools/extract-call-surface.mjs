// Derives the app's authenticated call surface from its own source, so the
// backend can check every call against the role that makes it.
//
//   node tools/extract-call-surface.mjs <out.json>
//
// Copy the result to the backend's src/test/resources/frontend-call-surface.json;
// FrontendCallSurfaceTest resolves each row through the real RolePolicy and
// fails on any call RoleGuard would refuse. Regenerate it whenever a screen, a
// route or an src/api/ function changes — the test's floors will catch a file
// that has gone badly stale, but not one that is merely a few screens behind.
//
// How a row is built:
//   router/index.tsx   which role's ProtectedRoute reaches each screen
//   import closure      which modules that screen can call into
//   src/api/*.ts        the method and path each api function issues
//
// The one deliberate imprecision is the middle step. Reachability says a screen
// *can* call a module, not that it does — so a shared component's client-only
// call is attributed to every role that renders it. That over-approximates in
// the safe direction (a false alarm costs a triage; a missed call ships a 403),
// and the handful of genuinely role-conditional calls are listed in CONDITIONAL
// below with the reason each was checked off.
//
// Unresolvable calls are reported on stderr rather than dropped: a path built
// somewhere other than src/api/ has to be noticed, not silently omitted.

import fs from 'node:fs'
import path from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', 'src')
const OUT = process.argv[2] ?? 'call-surface.json'

// ---------- file walk ----------
// Sorted, because readdir order is the filesystem's and differs between a Mac
// and CI's Linux. Everything downstream inherits this order — which module a
// triple is first seen through, and so which screen ends up named as its
// example — so without the sort the same source produces two different files
// and the CI drift check cries wolf.
function walk(dir, out = []) {
  const entries = fs.readdirSync(dir, { withFileTypes: true })
    .sort((a, b) => (a.name < b.name ? -1 : a.name > b.name ? 1 : 0))
  for (const e of entries) {
    const p = path.join(dir, e.name)
    if (e.isDirectory()) walk(p, out)
    else if (/\.tsx?$/.test(e.name)) out.push(p)
  }
  return out
}
const FILES = walk(ROOT)
const SRC = new Map(FILES.map(f => [f, fs.readFileSync(f, 'utf8')]))

// ---------- relative import graph ----------
function resolve(from, spec) {
  if (!spec.startsWith('.')) return null
  const base = path.resolve(path.dirname(from), spec)
  for (const c of [base + '.ts', base + '.tsx', path.join(base, 'index.ts'), path.join(base, 'index.tsx')]) {
    if (SRC.has(c)) return c
  }
  return null
}
const IMPORTS = new Map()
for (const [f, src] of SRC) {
  const set = new Set()
  for (const m of src.matchAll(/(?:from|import)\s*['"]([^'"]+)['"]/g)) {
    const r = resolve(f, m[1])
    if (r) set.add(r)
  }
  IMPORTS.set(f, set)
}

// ---------- template literal -> concrete path ----------
// Substitutions become "1"; the path is truncated at the first '?' (query
// string), including a '?' that only appears inside a conditional suffix such
// as  ${fromDate ? `?fromDate=${fromDate}` : ''}.
function literalToPath(tpl, queryVars = new Set()) {
  let out = ''
  let i = 0
  while (i < tpl.length) {
    const c = tpl[i]
    if (c === '\\') { out += tpl[i + 1] ?? ''; i += 2; continue }
    if (c === '$' && tpl[i + 1] === '{') {
      let depth = 1, j = i + 2
      while (j < tpl.length && depth > 0) {
        if (tpl[j] === '{') depth++
        else if (tpl[j] === '}') depth--
        if (depth === 0) break
        j++
      }
      const expr = tpl.slice(i + 2, j)
      if (/[?]/.test(expr) && /['"`]\s*\?/.test(expr.replace(/\s/g, m => m))) return out // query suffix
      if (expr.includes('?')) return out                                                  // ternary building a query
      if (queryVars.has(expr.trim())) return out                                          // local holding a query string
      out += '1'
      i = j + 1
      continue
    }
    if (c === '?') return out
    out += c
    i++
  }
  return out
}

// ---------- api modules: xxxApi.method -> endpoints ----------
// blob is an authenticated GET that returns a file (api.blob, requestBlob).
const VERB = { get: 'GET', post: 'POST', postIdempotent: 'POST', patch: 'PATCH', put: 'PUT', delete: 'DELETE', blob: 'GET' }
// endpointsByFn: "objectName::fnName" -> [{method, path, href}]
const endpointsByFn = new Map()

// Every string/template literal in `text` whose value begins with a /api path,
// paired with the offset it started at. Handles nested ${...} in templates.
function apiLiterals(text) {
  const out = []
  for (let i = 0; i < text.length; i++) {
    const q = text[i]
    if (q !== '`' && q !== "'" && q !== '"') continue
    let j = i + 1, depth = 0
    while (j < text.length) {
      const ch = text[j]
      if (ch === '\\') { j += 2; continue }
      if (q === '`' && ch === '$' && text[j + 1] === '{') { depth++; j += 2; continue }
      if (q === '`' && ch === '}' && depth > 0) { depth--; j++; continue }
      if (ch === q && depth === 0) break
      if (ch === '\n' && q !== '`') break
      j++
    }
    const raw = text.slice(i + 1, j)
    if (/^(\$\{API_BASE_URL\})?\/api\//.test(raw)) {
      out.push({ at: i, raw: raw.replace(/^\$\{API_BASE_URL\}/, ''), href: raw.startsWith('${API_BASE_URL}') })
    }
    i = j
  }
  return out
}

const localEndpoints = new Map() // file -> Map("obj::fn" -> eps)
for (const f of FILES) {
  const src = SRC.get(f)
  // Every api-object literal in the file, and the region each spans.
  const objs = [...src.matchAll(/^(export )?const (\w+Api)\s*=\s*\{/gm)]
    .map(m => ({ name: m[2], at: m.index, exported: !!m[1] }))
  for (let o = 0; o < objs.length; o++) {
    const region = src.slice(objs[o].at, o + 1 < objs.length ? objs[o + 1].at : src.length)
    // Top-level properties of the object literal sit at exactly two spaces.
    const marks = [...region.matchAll(/^ {2}(\w+)\s*:/gm)].map(m => ({ name: m[1], at: m.index }))
    for (let k = 0; k < marks.length; k++) {
      const body = region.slice(marks[k].at, k + 1 < marks.length ? marks[k + 1].at : region.length)
      // A local whose value is a query string — `const qs = c ? `?category=${c}` : ''`
      // — makes `${qs}` a query start, not a path segment.
      const queryVars = new Set()
      for (const v of body.matchAll(/\b(?:const|let)\s+(\w+)\s*=([^\n]*)/g)) {
        if (/[`'"]\?/.test(v[2])) queryVars.add(v[1])
      }
      const verbs = [...body.matchAll(/\bapi\.(\w+)\s*(?:<|\()/g)]
        .map(m => ({ at: m.index, method: VERB[m[1]] }))
        .filter(v => v.method)
      const eps = []
      for (const lit of apiLiterals(body)) {
        // The verb governing this literal is the nearest api.<verb> before it;
        // an href builder (${API_BASE_URL}/...) has none and is a GET.
        let method = null
        for (const v of verbs) if (v.at < lit.at) method = v.method
        if (!method) { if (!lit.href) continue; method = 'GET' }
        eps.push({ method, path: literalToPath(lit.raw, queryVars), href: lit.href })
      }
      if (!eps.length) continue
      const key = `${objs[o].name}::${marks[k].name}`
      if (objs[o].exported) endpointsByFn.set(key, eps)
      else {
        if (!localEndpoints.has(f)) localEndpoints.set(f, new Map())
        localEndpoints.get(f).set(key, eps)
      }
    }
  }
}

// ---------- calls made inside a file ----------
function callsIn(file) {
  const src = SRC.get(file)
  const out = []
  for (const m of src.matchAll(/\b(\w+Api)\.(\w+)\s*\(/g)) {
    const key = `${m[1]}::${m[2]}`
    const eps = localEndpoints.get(file)?.get(key) ?? endpointsByFn.get(key)
    if (!eps) { out.push({ unresolved: `${m[1]}.${m[2]}` }); continue }
    for (const e of eps) out.push({ ...e, via: `${m[1]}.${m[2]}` })
  }
  return out
}
const CALLS = new Map(FILES.map(f => [f, callsIn(f)]))

// ---------- role-conditional calls ----------
// Reachability is an over-approximation: a module imported by a screen is not
// proof the screen ever runs every line of it. These are the places where a
// call is guarded by the caller's own role, so the endpoint is never reached
// with the role the import graph implies. Tagged rather than dropped, so the
// list stays visible and stays small — each entry is a claim someone checked.
const CONDITIONAL = [
  { definedIn: 'context/AuthContext.tsx', via: 'gymsApi.getByManagerId', roles: ['CLIENT', 'COACH'],
    why: "inside switch (user.role); only the GYM_MANAGER branch calls it" },
  { definedIn: 'context/AuthContext.tsx', via: 'coachesApi.getByUserId', roles: ['CLIENT', 'GYM_MANAGER'],
    why: "inside switch (user.role); only the COACH branch calls it" },
  { definedIn: 'context/AuthContext.tsx', via: 'usersApi.getClientProfile', roles: ['COACH', 'GYM_MANAGER'],
    why: "inside switch (user.role); only the CLIENT branch calls it" },
  { definedIn: 'pages/PenaltyPay.tsx', via: 'penaltyApi.payOffGym', roles: ['COACH'],
    why: "chosen by the payer prop; the router passes payer=\"COACH\" under /coach" },
  { definedIn: 'pages/PenaltyPay.tsx', via: 'penaltyApi.payOffCoach', roles: ['GYM_MANAGER'],
    why: "chosen by the payer prop; the router passes payer=\"GYM\" under /gym" },
]
// Calls that really are made with this role and really are refused — but not
// by a wrong role rule. Each is blocked by a second layer that refuses on
// purpose, or by a frontend screen calling an endpoint the backend never meant
// it to reach. Widening RolePolicy for these would turn a 403 into a 404 and
// fix nothing, so they are recorded as open defects instead of quietly allowed.
// See SECURITY_REVIEW.md, "the frontend call surface".
const KNOWN_BROKEN = []
function brokenReason(role, method, endpointPath) {
  for (const b of KNOWN_BROKEN) {
    if (b.role === role && b.path === endpointPath && b.methods.includes(method)) return b.why
  }
  return null
}

function conditionalReason(definedIn, via, role, endpointPath) {
  for (const c of CONDITIONAL) {
    if (c.definedIn !== definedIn || c.via !== via) continue
    if (!c.roles.includes(role)) continue
    if (c.paths && !c.paths.includes(endpointPath)) continue
    return c.why
  }
  return null
}

// ---------- screens and their roles, from the router ----------
const routerSrc = SRC.get(path.join(ROOT, 'router', 'index.tsx'))
const importedComponent = new Map() // component name -> file
for (const m of routerSrc.matchAll(/import\s*\{([^}]+)\}\s*from\s*['"]([^'"]+)['"]/g)) {
  const target = resolve(path.join(ROOT, 'router', 'index.tsx'), m[2])
  if (!target) continue
  for (const nm of m[1].split(',')) importedComponent.set(nm.trim(), target)
}
// role blocks: <ProtectedRoute role="X"> ... children ... until the next block
const rolesOfFile = new Map()
function addRole(file, role) {
  if (!file) return
  if (!rolesOfFile.has(file)) rolesOfFile.set(file, new Set())
  rolesOfFile.get(file).add(role)
}
// Split routes name their screen by module path instead of a static import:
//   lazy: () => import('../pages/x/Y').then(m => ({ Component: m.Y }))
//   lazy: () => import('../pages/x/Y').then(m => ({ element: <m.Y prop="…" /> }))
// Since route-level code splitting only the front-door screens and the layouts
// are imported statically, so without this nearly every screen went unseen and
// the snapshot silently shrank to a handful of rows. The file comes straight
// from the import() path; the name after `m.` is not needed to find it.
const ROUTER_FILE = path.join(ROOT, 'router', 'index.tsx')
const LAZY_ROUTE = /lazy:\s*\(\)\s*=>\s*import\(\s*['"]([^'"]+)['"]\s*\)/g
function addLazyRoles(chunk, role) {
  for (const m of chunk.matchAll(LAZY_ROUTE)) addRole(resolve(ROUTER_FILE, m[1]), role)
}

const blocks = [...routerSrc.matchAll(/role="(\w+)"/g)]
for (let k = 0; k < blocks.length; k++) {
  const from = blocks[k].index
  const to = k + 1 < blocks.length ? blocks[k + 1].index : routerSrc.length
  const chunk = routerSrc.slice(from, to)
  for (const m of chunk.matchAll(/element:\s*<(\w+)/g)) addRole(importedComponent.get(m[1]), blocks[k][1])
  addLazyRoles(chunk, blocks[k][1])
}
// Routes above the first ProtectedRoute are public / any-role.
const head = routerSrc.slice(routerSrc.indexOf('createBrowserRouter'), blocks.length ? blocks[0].index : routerSrc.length)
for (const m of head.matchAll(/element:\s*<(\w+)/g)) addRole(importedComponent.get(m[1]), 'PUBLIC')
addLazyRoles(head, 'PUBLIC')

// Two screens sit outside every ProtectedRoute but are reached *signed in*:
// the QR scan landing (a coach or a gym manager is holding the camera) and
// Welcome (the post-login dispatcher, which reads the session's own profile).
// PUBLIC on those would skip exactly the calls a role rule governs.
for (const [file, extra] of [
  ['pages/qr/VerifyScan.tsx', ['COACH', 'GYM_MANAGER']],
  ['pages/auth/Welcome.tsx', ['CLIENT', 'COACH', 'GYM_MANAGER']],
]) {
  for (const r of extra) addRole(path.join(ROOT, file), r)
}

// ---------- reachability from each screen ----------
function reachable(entry) {
  const seen = new Set([entry]), stack = [entry]
  while (stack.length) {
    for (const n of IMPORTS.get(stack.pop()) ?? []) if (!seen.has(n)) { seen.add(n); stack.push(n) }
  }
  return seen
}

const rows = []
const unresolved = new Set()
for (const [file, roles] of rolesOfFile) {
  const rel = path.relative(ROOT, file)
  for (const mod of reachable(file)) {
    for (const c of CALLS.get(mod) ?? []) {
      if (c.unresolved) { unresolved.add(`${path.relative(ROOT, mod)}: ${c.unresolved}`); continue }
      const definedIn = path.relative(ROOT, mod)
      for (const role of roles) {
        const why = conditionalReason(definedIn, c.via, role, c.path)
        const broken = why ? null : brokenReason(role, c.method, c.path)
        rows.push({
          role, method: c.method, path: c.path, href: !!c.href,
          screen: rel, definedIn, via: c.via,
          ...(why ? { conditional: why } : {}),
          ...(broken ? { knownBroken: broken } : {}),
        })
      }
    }
  }
}
// Deduplicate on (role, method, path); keep one example screen.
const seen = new Map()
for (const r of rows) {
  const k = `${r.role} ${r.method} ${r.path}`
  const prev = seen.get(k)
  // Prefer an example whose call site is the screen itself: when the same
  // endpoint is reachable both directly and through a shared module, the
  // direct one is the honest attribution.
  if (!prev) { seen.set(k, r); continue }
  // A triple that is unconditional somewhere must not be recorded as
  // conditional just because some other screen reaches it behind a role test.
  if (prev.conditional && !r.conditional) { seen.set(k, r); continue }
  if (!prev.conditional && r.conditional) continue
  if (prev.definedIn !== prev.screen && r.definedIn === r.screen) seen.set(k, r)
}
// A total order over plain codepoints: ties left to insertion order would
// reintroduce the platform dependence the sorted walk just removed, and
// localeCompare answers to the runner's locale rather than to the data.
const cmp = (a, b) => (a < b ? -1 : a > b ? 1 : 0)
const out = [...seen.values()].sort((a, b) =>
  cmp(a.role, b.role) || cmp(a.path, b.path) || cmp(a.method, b.method)
  || cmp(a.screen, b.screen) || cmp(a.definedIn, b.definedIn) || cmp(a.via, b.via))
fs.writeFileSync(OUT, JSON.stringify(out, null, 1))
console.error(`screens: ${rolesOfFile.size}  endpoints in api/: ${[...endpointsByFn.values()].flat().length}`
  + `  triples: ${out.length}`
  + `  (${out.filter(r => r.conditional).length} role-conditional,`
  + ` ${out.filter(r => r.knownBroken).length} known-broken)`)
if (unresolved.size) console.error('UNRESOLVED:\n  ' + [...unresolved].join('\n  '))
