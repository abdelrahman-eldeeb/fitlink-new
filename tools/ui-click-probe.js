/*
 * FitLink click probe — checklist 11–13 (broken buttons, success and error
 * messages). Backend HANDOFF §0.0, "Checklist 11–13 … click-through". The
 * client and coach runs used this probe written inline; this is it on disk.
 * Companion to ui-audit-harness.js, which measures layout instead.
 *
 * HOW TO RUN IT (Claude in Chrome, owner signed in on http://localhost:5173)
 *   Load:  (0, eval)((await import('/tools/ui-click-probe.js' + '?raw')).default); typeof window.__flc
 *   Run, without awaiting:
 *     window.__flcRun = window.__flc.run(['/gym/home'], { prefix: '/gym/', exclude: /tour|penalty-pay/ }); 'started'
 *   Poll:  window.__flc.state()      Read:  window.__flc.chunk(0, 3), (3, 6), …
 *
 * WHAT IT DOES, per screen, in a fresh 430px same-origin iframe
 * - Before the app's scripts run, wraps fetch and XHR: every non-GET /api call
 *   is refused and recorded, unless "METHOD /api/path" matches opts.allow — the
 *   owner-approved write cases. A view-only run passes no allow.
 * - Presses every visible button and tab, except disabled ones, write verbs,
 *   submits, file pickers, and anything inside a language or theme control
 *   (skipped by what it is, not only its words — the 2026-09-14 incident).
 *   Controls revealed by a press are pressed in a later round.
 * - Records per press: URL change, dialog opened (then Escape: did it close,
 *   where did focus go), aria-expanded / selected change, any DOM change, new
 *   toasts or alerts, console errors, refused writes.
 * - Snapshots localStorage and sessionStorage around every press and puts back
 *   anything that moved (language, theme, the shared sign-in token).
 * - Clicks every in-app link once, from the first screen that shows it, and
 *   queues screens under `prefix` it has not seen (by :id pattern).
 *
 * Output avoids ? = & (Claude in Chrome's filter): chunk() swaps them out.
 */
(() => {
  const W = window;
  // Every wait is MessageChannel turns, never setTimeout: Chrome clamps timers
  // in a hidden tab to once a second, then once a minute, and the owner's tab is
  // usually hidden while a run goes (2026-09-16).
  const tick = () => new Promise(r => { const ch = new MessageChannel(); ch.port1.onmessage = r; ch.port2.postMessage(0); });
  const sleep = async ms => { const end = Date.now() + ms; while (Date.now() < end) await tick(); };
  const SKIP_WORDS = /\b(save|create|add|delete|remove|deactivate|reactivate|activate|cancel|confirm|reject|approve|accept|decline|send|submit|pay|redeem|appeal|invite|apply|close|post|publish|upload|assign|mark|verify|scan|sign ?out|log ?out|clear|update|book|buy|purchase|withdraw|suspend|unsuspend|block|unblock|rate|dispute|reschedule|generate|revoke|hire|end|terminate|dismiss|respond|record|check ?in|settle|refund|release|renew|join|leave|enable|disable|connect|disconnect|reset|received|not received|new code|photo|image|file|choose|copy|share|call)\b/i;
  const SKIP_CONTAINER = '[aria-label*="anguage" i], [aria-label*="theme" i], [data-audit-skip]';
  const SKIP_LABEL = /^(en|english|ar|العربية|dark|light|system|dark mode|light mode|theme)$/i;

  let root = document.getElementById('flc-audit');
  if (!root) {
    root = document.createElement('div'); root.id = 'flc-audit';
    root.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#777;padding:8px;overflow:auto';
    document.body.appendChild(root);
  }

  const S = W.__flcState = W.__flcState || { status: 'idle' };
  const vis = (el, win) => { const r = el.getBoundingClientRect(); if (r.width <= 1 || r.height <= 1) return false; const cs = win.getComputedStyle(el); return cs.visibility !== 'hidden' && cs.display !== 'none' && +cs.opacity !== 0; };
  const label = el => (el.getAttribute('aria-label') || el.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 60);
  const pattern = p => p.split('?')[0].replace(/\/\d+(?=\/|$)/g, '/:id');
  const dialogs = (d, win) => [...d.querySelectorAll('[role=dialog],[role=alertdialog],dialog[open]')].filter(e => vis(e, win));
  const messages = (d, win) => [...d.querySelectorAll('[role=status],[role=alert],[aria-live]')].filter(e => vis(e, win)).map(e => label(e)).filter(Boolean);
  const store = win => { const o = {}; for (const s of ['localStorage', 'sessionStorage']) { o[s] = {}; const st = win[s]; for (let i = 0; i < st.length; i++) { const k = st.key(i); o[s][k] = st.getItem(k); } } return o; };
  function restore(win, snap) {
    const moved = [];
    for (const s of ['localStorage', 'sessionStorage']) {
      const st = win[s], was = snap[s];
      for (let i = st.length - 1; i >= 0; i--) { const k = st.key(i); if (!(k in was)) { st.removeItem(k); moved.push(s + ':' + k + ' added'); } }
      for (const k of Object.keys(was)) if (st.getItem(k) !== was[k]) { st.setItem(k, was[k]); moved.push(s + ':' + k); }
    }
    return moved;
  }

  function guard(win) {
    const rec = S.cur;
    const origFetch = win.fetch.bind(win);
    win.fetch = (input, init) => {
      const method = ((init && init.method) || (input instanceof win.Request ? input.method : 'GET')).toUpperCase();
      const path = new URL(typeof input === 'string' ? input : input.url, win.location.href).pathname;
      const key = method + ' ' + path;
      const during = rec.pressing || 'mount';
      if (method !== 'GET' && path.startsWith('/api/')) {
        if (!(S.allow && S.allow.test(key))) { rec.blocked.push({ key, during }); return Promise.reject(new TypeError('audit guard refused ' + key)); }
        rec.allowed.push({ key, during });
        return origFetch(input, init).then(r => { r.clone().text().then(t => rec.responses.push(r.status + ' ' + key + ' ' + t.slice(0, 220))); return r; });
      }
      return origFetch(input, init).then(r => { if (r.status >= 400 && path.startsWith('/api/')) rec.httpErrors.push(r.status + ' ' + key + ' (' + during + ')'); return r; });
    };
    const open = win.XMLHttpRequest.prototype.open;
    win.XMLHttpRequest.prototype.open = function (m, u, ...a) { const p = new URL(u, win.location.href).pathname; if (String(m).toUpperCase() !== 'GET' && p.startsWith('/api/') && !(S.allow && S.allow.test(m + ' ' + p))) { rec.blocked.push({ key: 'XHR ' + m + ' ' + p, during: rec.pressing || 'mount' }); u = 'about:blank'; } return open.call(this, m, u, ...a); };
    win.open = () => null;
    const ce = win.console.error.bind(win.console);
    win.console.error = (...a) => { rec.consoleErrors.push((rec.pressing || 'mount') + ': ' + a.map(x => (x && x.message) || String(x)).join(' ').slice(0, 140)); ce(...a); };
    win.addEventListener('error', e => rec.consoleErrors.push('onerror: ' + e.message));
    win.addEventListener('unhandledrejection', e => { const m = String((e.reason && e.reason.message) || e.reason); if (!m.startsWith('audit guard')) rec.consoleErrors.push('rejection: ' + m.slice(0, 140)); });
  }

  async function settle(win, d, max = 8000, min = 500) {
    const t0 = Date.now(); let last = Date.now(), muts = 0;
    const obs = new win.MutationObserver(l => { muts += l.length; last = Date.now(); });
    obs.observe(d, { subtree: true, childList: true, attributes: true, characterData: true });
    while (Date.now() - t0 < max) { await sleep(100); const busy = d.querySelector('[aria-busy="true"], .animate-pulse, .animate-spin'); if (!busy && Date.now() - last > 700 && Date.now() - t0 > min) break; }
    obs.disconnect();
    return muts;
  }

  async function load(path) {
    root.innerHTML = '';
    const f = document.createElement('iframe');
    f.style.cssText = 'width:430px;height:900px;border:0;background:#fff';
    root.appendChild(f);
    f.src = path;
    const t0 = Date.now();
    while (Date.now() - t0 < 15000) {
      const d = f.contentDocument;
      if (d && d.URL !== 'about:blank') { S.cur.guardState = S.cur.guardState || d.readyState; guard(f.contentWindow); break; }
      // A MessageChannel turn, not setTimeout: a background or occluded tab
      // clamps timers to 1s, and the 2026-09-16 gym run installed the guard
      // only once the document was already complete.
      await tick();
    }
    await new Promise(r => { if (f.contentDocument.readyState === 'complete') r(); else f.addEventListener('load', r, { once: true }); });
    await settle(f.contentWindow, f.contentDocument, 12000, 1200);
    return f;
  }

  const here = win => win.location.pathname + win.location.search;
  function candidates(d, win) {
    const seen = {};
    return [...d.querySelectorAll('button, [role=tab], [role=button]')].filter(e => vis(e, win)).map(e => {
      const l = label(e); seen[l] = (seen[l] || 0) + 1;
      const skip = e.disabled || e.getAttribute('aria-disabled') === 'true' ? 'disabled'
        : e.closest(SKIP_CONTAINER) || SKIP_LABEL.test(l) ? 'language/theme'
        : e.type === 'submit' && e.tagName === 'BUTTON' && e.form ? 'submit'
        : SKIP_WORDS.test(l) ? 'write verb' : null;
      return { e, key: l + ' #' + seen[l], skip };
    });
  }

  async function probeScreen(path) {
    S.cur = { path, guardState: null, blocked: [], allowed: [], responses: [], httpErrors: [], consoleErrors: [], presses: [], skipped: {}, links: [], storageMoved: [] };
    let f = await load(path);
    S.cur.loadMessages = messages(f.contentDocument, f.contentWindow);
    S.cur.headings = [...f.contentDocument.querySelectorAll('h1,h2')].map(h => label(h)).slice(0, 3);
    const pressed = new Set();
    for (let round = 0; round < 3; round++) {
      let fresh = 0;
      for (const c0 of candidates(f.contentDocument, f.contentWindow)) {
        if (pressed.has(c0.key)) continue;
        if (c0.skip) { (S.cur.skipped[c0.skip] = S.cur.skipped[c0.skip] || new Set()).add(c0.key); continue; }
        const win = f.contentWindow, d = f.contentDocument;
        const c = candidates(d, win).find(x => x.key === c0.key);
        pressed.add(c0.key); fresh++;
        if (!c) { S.cur.presses.push({ key: c0.key, result: 'gone' }); continue; }
        const snap = store(win), url0 = here(win), dlg0 = dialogs(d, win).length, msg0 = messages(d, win).join('|');
        const exp0 = c.e.getAttribute('aria-expanded'), sel0 = c.e.getAttribute('aria-selected') || c.e.getAttribute('aria-pressed');
        S.cur.pressing = c0.key;
        // Focus first, as a tap would: a dialog returns focus to what was
        // focused when it opened, and a bare click() focuses nothing.
        c.e.focus();
        c.e.click();
        const muts = await settle(win, d, 6000, 400);
        const r = { key: c0.key };
        if (f.contentWindow !== win || here(win) !== url0) r.navigated = here(f.contentWindow);
        const dl = dialogs(d, win);
        if (dl.length > dlg0) {
          // One flat string: Claude in Chrome truncates nesting this deep.
          const box = dl[dl.length - 1];
          const name = box.getAttribute('aria-label') || (box.getAttribute('aria-labelledby') && d.getElementById(box.getAttribute('aria-labelledby'))?.textContent.trim()) || 'UNNAMED';
          const inside = box.contains(d.activeElement), focusOn = label(d.activeElement || d.body).slice(0, 30) || d.activeElement?.tagName;
          (d.activeElement || d.body).dispatchEvent(new win.KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', bubbles: true }));
          await sleep(500);
          const closed = dialogs(d, win).length <= dlg0;
          r.dialogClosed = closed;
          r.dialog = `"${name.slice(0, 40)}" modal:${box.getAttribute('aria-modal')} focus:${inside ? 'inside' : 'OUTSIDE'} on "${focusOn}" · Escape ${closed ? 'closed it' : 'DID NOT close it'} · focus ${d.activeElement === c.e ? 'returned' : 'NOT returned'}`;
        }
        if (c.e.isConnected && c.e.getAttribute('aria-expanded') !== exp0) r.expanded = c.e.getAttribute('aria-expanded');
        if (c.e.isConnected && (c.e.getAttribute('aria-selected') || c.e.getAttribute('aria-pressed')) !== sel0) r.selected = true;
        const msg = messages(d, win).join('|'); if (msg && msg !== msg0) r.message = msg.slice(0, 120);
        if (!r.navigated && !r.dialog && !muts) r.noEffect = true;
        const moved = restore(f.contentWindow, snap); if (moved.length) { r.storageMoved = moved; S.cur.storageMoved.push(...moved); }
        S.cur.pressing = null;
        S.cur.presses.push(r);
        if (r.navigated || (r.dialog && !r.dialogClosed)) f = await load(path);
      }
      if (!fresh) break;
    }
    // Links, each once across the whole run.
    const hrefs = [...new Set([...f.contentDocument.querySelectorAll('a[href]')].filter(a => vis(a, f.contentWindow)).map(a => a.getAttribute('href')))];
    for (const h of hrefs) {
      if (!h.startsWith('/')) { S.cur.links.push({ href: h, result: 'not in-app, not clicked' }); continue; }
      const p = pattern(h);
      if (S.prefix && h.startsWith(S.prefix) && !S.seen.has(p)) { S.seen.add(p); if (S.exclude.test(h)) S.skippedScreens.push(h); else S.queue.push(h); }
      if (S.clickedLinks.has(h)) continue;
      S.clickedLinks.add(h);
      f = await load(path);
      const win = f.contentWindow, d = f.contentDocument;
      const a = [...d.querySelectorAll('a[href]')].find(x => x.getAttribute('href') === h && vis(x, win));
      if (!a) { S.cur.links.push({ href: h, result: 'gone after reload' }); continue; }
      const snap = store(win);
      S.cur.pressing = 'link ' + h;
      a.click();
      await settle(f.contentWindow, f.contentWindow.document, 8000, 600);
      const d2 = f.contentWindow.document;
      S.cur.links.push({ href: h, landed: here(f.contentWindow), heading: label(d2.querySelector('h1') || d2.body).slice(0, 40), notFound: /page not found|404/i.test(d2.body.innerText.slice(0, 400)) });
      const moved = restore(f.contentWindow, snap); if (moved.length) S.cur.storageMoved.push(...moved);
      S.cur.pressing = null;
    }
    for (const k of Object.keys(S.cur.skipped)) S.cur.skipped[k] = [...S.cur.skipped[k]];
    return S.cur;
  }

  async function run(start, opts = {}) {
    Object.assign(S, { status: 'running', queue: [...start], done: [], results: [], seen: new Set(start.map(pattern)), skippedScreens: [], clickedLinks: new Set(),
      prefix: opts.prefix || null, exclude: opts.exclude || /(?!)/, allow: opts.allow || null, cap: opts.cap || 40, error: null });
    try {
      while (S.queue.length && S.done.length < S.cap) {
        const p = S.queue.shift();
        S.current = p;
        S.results.push(await probeScreen(p));
        S.done.push(p);
      }
      S.status = 'done';
    } catch (e) { S.status = 'error'; S.error = String(e && e.stack || e).slice(0, 400); }
    S.current = null;
    root.innerHTML = '';
    return S.status;
  }

  // ── Scripted write cases ────────────────────────────────────────────────
  // One frame, one allow-list: open(path, /^PUT \/api\/gyms\/7$/), then fill
  // fields by label and press controls by text. Each press reports only what
  // happened during it.
  const F = () => ({ d: S.frame.contentDocument, win: S.frame.contentWindow });
  const names = e => [e.getAttribute('aria-label'), e.getAttribute('placeholder'), e.name, ...(e.labels ? [...e.labels].map(l => l.textContent) : [])]
    .filter(Boolean).map(x => x.replace(/\s+/g, ' ').trim().toLowerCase());
  function control(text, nth = 0) {
    const { d, win } = F(), want = text.toLowerCase();
    return [...d.querySelectorAll('input,select,textarea')].filter(e => vis(e, win) || /checkbox|radio/.test(e.type)).filter(e => names(e).some(n => n.includes(want)))[nth];
  }
  function clickable(text, nth = 0) {
    const { d, win } = F(), want = text.toLowerCase();
    const els = [...d.querySelectorAll('button,[role=tab],[role=button],a[href],label')].filter(e => vis(e, win));
    return els.filter(e => label(e).toLowerCase() === want)[nth] || els.filter(e => label(e).toLowerCase().includes(want))[nth];
  }
  function report() {
    const { d, win } = F();
    const lines = d.body.innerText.split('\n').map(x => x.trim()).filter(x => x.length < 200 && /could not|couldn.t|failed|must|required|invalid|error|not found|at least|at most|more than|greater|saved|created|updated|deactivated|posted|closed|already|please|enter|choose|give/i.test(x));
    return {
      url: here(win), messages: messages(d, win), textHits: [...new Set(lines)].slice(0, 8),
      invalid: [...d.querySelectorAll('input,select,textarea')].filter(e => vis(e, win) && e.willValidate && !e.validity.valid).map(e => (names(e)[0] || e.type).slice(0, 40) + ': ' + e.validationMessage),
      dialogs: dialogs(d, win).map(x => label(x).slice(0, 100)),
      blocked: S.cur.blocked.map(b => b.key + ' during ' + b.during), responses: S.cur.responses, httpErrors: S.cur.httpErrors, console: S.cur.consoleErrors,
    };
  }
  const resetCase = () => Object.assign(S.cur, { blocked: [], allowed: [], responses: [], httpErrors: [], consoleErrors: [] });
  async function open(path, allow) {
    S.allow = allow || null;
    S.cur = { path, guardState: null, blocked: [], allowed: [], responses: [], httpErrors: [], consoleErrors: [], presses: [], skipped: {}, links: [], storageMoved: [] };
    S.frame = await load(path);
    return clean({ guard: S.cur.guardState, ...report() });
  }
  async function fill(text, value, nth = 0) {
    const e = control(text, nth); if (!e) return 'NO FIELD: ' + text;
    const { win } = F();
    if (/checkbox|radio/.test(e.type)) { if (e.checked !== !!value) e.click(); await sleep(200); return text + ' checked ' + e.checked; }
    const proto = e.tagName === 'SELECT' ? win.HTMLSelectElement.prototype : e.tagName === 'TEXTAREA' ? win.HTMLTextAreaElement.prototype : win.HTMLInputElement.prototype;
    Object.getOwnPropertyDescriptor(proto, 'value').set.call(e, String(value));
    e.dispatchEvent(new win.Event('input', { bubbles: true })); e.dispatchEvent(new win.Event('change', { bubbles: true }));
    await sleep(150);
    return text + ' = ' + e.value;
  }
  async function press(text, nth = 0) {
    const e = clickable(text, nth); if (!e) return clean({ error: 'NO CONTROL: ' + text, visible: controls() });
    const { d, win } = F(); resetCase();
    const snap = store(win);
    S.cur.pressing = text; e.focus(); e.click();
    await settle(win, d, 8000, 700);
    S.cur.pressing = null;
    const moved = restore(S.frame.contentWindow, snap);
    return clean({ pressed: label(e), disabled: !!e.disabled, storageMoved: moved, ...report() });
  }
  async function expand(text) {
    const e = [...F().d.querySelectorAll('button[aria-expanded]')].find(b => label(b).toLowerCase().includes(text.toLowerCase()));
    if (!e) return 'NO SECTION: ' + text;
    if (e.getAttribute('aria-expanded') === 'false') { e.click(); await settle(F().win, F().d, 4000, 300); }
    return text + ' open';
  }
  const controls = () => { const { d, win } = F(); return [...d.querySelectorAll('button,[role=tab],input,select,textarea')].filter(e => vis(e, win)).map(e => (e.tagName === 'BUTTON' || e.getAttribute('role') ? label(e) + (e.disabled ? ' [disabled]' : '') + (e.getAttribute('aria-expanded') ? ' [' + e.getAttribute('aria-expanded') + ']' : '') : '<' + e.tagName.toLowerCase() + ' ' + (names(e)[0] || e.type) + ' = ' + (e.type === 'checkbox' ? e.checked : e.value).toString().slice(0, 30) + '>')).filter(Boolean); };

  const clean = v => JSON.parse(JSON.stringify(v, (k, x) => typeof x === 'string' ? x.replace(/\?/g, ' Q ').replace(/=/g, ' EQ ').replace(/&/g, ' AND ') : x instanceof Set ? [...x] : x));
  W.__flc = {
    run,
    state: () => clean({ status: S.status, done: (S.done || []).length, queued: (S.queue || []).length, current: S.current, error: S.error }),
    chunk: (i, j) => clean({ screens: (S.results || []).slice(i, j).map(r => ({ ...r, pressing: undefined, noEffect: r.presses.filter(p => p.noEffect).map(p => p.key), presses: r.presses.filter(p => !p.noEffect) })), skippedScreens: S.skippedScreens }),
    open, fill, press, expand, report: () => clean(report()), controls: () => clean(controls()),
    remove: () => root.remove(),
  };
})();
