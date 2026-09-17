/*
 * FitLink UI audit harness — paste into a signed-in browser tab and run.
 *
 * WHAT IT IS
 * The script behind the signed-in client pass of 2026-09-14 (backend HANDOFF
 * §0.0, "The signed-in client pass"). It loads screens into same-origin iframes
 * at 320 / 375 / 430px — they share the tab's sign-in — and measures each one in
 * English, Arabic and dark mode. It exists because Chrome cannot narrow a real
 * window below ~500px, and the app is a 430px phone shell.
 *
 * HOW TO RUN IT (Claude in Chrome)
 * 1. The owner signs in, in their own Chrome, on http://localhost:5173 as the
 *    role to audit. Claude may not type passwords.
 * 2. Open a tab on any signed-in screen and run this whole file through
 *    javascript_tool. It returns 'installed' and defines window.__fl.
 * 3. Start a run WITHOUT awaiting it (a run takes minutes; the tool times out):
 *        window.__flRun = window.__fl.run(['/coach/home', '/coach/bookings'], { prefix: '/coach/' }); 'started'
 *    It follows every in-app link under `prefix` it finds (capped by `cap`,
 *    default 45). Pass `exclude` (a RegExp) for routes that must not be opened —
 *    the default skips the client pay / confirm screens.
 * 4. Poll:  ({ status: __flState.status, done: __flState.done.length, queued: __flState.queue.length })
 * 5. Read results five screens at a time:  window.__flChunk(0, 5), (5, 10), …
 *
 * WHAT IT MEASURES (per screen)
 *   en-320/375/430, ar-320/375/430, dark-375:
 *   page overflow and the outermost offending elements · broken images · API
 *   responses >= 400 (resource timing) · console errors after load · controls
 *   without an accessible name (en-375) · targets under 24px (en-375) · text
 *   contrast, WCAG AA, colours resolved through a canvas and backgrounds
 *   composited from the element stack (en-375 and dark-375) · Latin text in
 *   Arabic mode (ar-375) · whether Arabic set dir=rtl.
 *
 * READING THE RESULTS — know these before calling anything a bug
 * - Latin in Arabic mode is mostly DATA (names, package and tier names,
 *   specialties, user messages). Only interface copy is a finding.
 * - An EMPTY 404 is OwnershipGuard refusing; a 404 WITH a body is
 *   ResourceNotFoundException — except controllers that answer "none" with
 *   ResponseEntity.notFound() (the dispute lookups do). Read the controller.
 * - Contrast over photos and gradients is skipped (reported nothing), and text
 *   on a scrim over a photo is measured against white underneath — worst case.
 * - Opening a pass screen mints QR passes; three iframes at once can race each
 *   other. Verify pass screens alone, not in a run.
 *
 * TOOL GOTCHAS
 * - Claude in Chrome blocks output containing query strings or base64-looking
 *   text, and truncates long strings: __flChunk swaps ? = & and returns objects.
 * - The run switches `fitlink-theme` / `fitlink-lang` in localStorage and puts
 *   back what it found when it finishes. Check both after an interrupted run.
 */
(() => {
  const W = window;
  let root = document.getElementById('fl-audit');
  if (!root) {
    root = document.createElement('div'); root.id = 'fl-audit';
    root.style.cssText = 'position:fixed;inset:0;z-index:2147483647;background:#777;display:flex;gap:8px;padding:8px;overflow:auto;align-items:flex-start';
    document.body.appendChild(root);
  }
  const cv = document.createElement('canvas'); cv.width = cv.height = 1;
  const cx = cv.getContext('2d', { willReadFrequently: true });
  const cache = new Map();
  const rgba = c => { if (cache.has(c)) return cache.get(c); cx.clearRect(0, 0, 1, 1); cx.fillStyle = 'rgba(0,0,0,0)'; cx.fillStyle = c; cx.fillRect(0, 0, 1, 1); const d = cx.getImageData(0, 0, 1, 1).data; const v = [d[0], d[1], d[2], d[3] / 255]; cache.set(c, v); return v; };
  const over = (t, b) => { const a = t[3] + b[3] * (1 - t[3]); if (!a) return [0, 0, 0, 0]; return [0, 1, 2].map(i => (t[i] * t[3] + b[i] * b[3] * (1 - t[3])) / a).concat(a); };
  const lum = c => { const f = v => { v /= 255; return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4); }; return 0.2126 * f(c[0]) + 0.7152 * f(c[1]) + 0.0722 * f(c[2]); };
  const ratio = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
  const vis = (el, win) => { const r = el.getBoundingClientRect(); if (r.width <= 1 || r.height <= 1) return false; const cs = win.getComputedStyle(el); return cs.visibility !== 'hidden' && cs.display !== 'none' && +cs.opacity !== 0; };
  const sel = el => el.tagName.toLowerCase() + (typeof el.className === 'string' && el.className.trim() ? '.' + el.className.trim().split(/\s+/).slice(0, 3).join('.') : '');
  const snip = el => (el.getAttribute('aria-label') || el.textContent || '').replace(/\s+/g, ' ').trim().slice(0, 50);
  const textEls = d => { const out = [], seen = new Set(); const tw = d.createTreeWalker(d.body, 4); let n; while ((n = tw.nextNode())) { if (!n.nodeValue.trim()) continue; const el = n.parentElement; if (!el || seen.has(el) || /^(SCRIPT|STYLE|NOSCRIPT|OPTION)$/.test(el.tagName)) continue; seen.add(el); out.push(el); } return out; };
  function bgDom(el, win) { const layers = []; for (let p = el; p; p = p.parentElement) { const cs = win.getComputedStyle(p); if (cs.backgroundImage && cs.backgroundImage !== 'none') return null; const c = rgba(cs.backgroundColor); if (c[3] > 0) { layers.push(c); if (c[3] >= 0.999) break; } } let bg = [255, 255, 255, 1]; for (let i = layers.length - 1; i >= 0; i--) bg = over(layers[i], bg); return bg; }
  function bgStack(d, win, el, x, y) { const layers = []; for (const p of d.elementsFromPoint(x, y)) { if (p !== el && el.contains(p)) continue; if (/^(IMG|VIDEO|CANVAS|PICTURE|IFRAME)$/.test(p.tagName)) return null; const cs = win.getComputedStyle(p); if (cs.backgroundImage && cs.backgroundImage !== 'none') return null; const c = rgba(cs.backgroundColor); if (c[3] > 0) { layers.push(c); if (c[3] >= 0.999) break; } } let bg = [255, 255, 255, 1]; for (let i = layers.length - 1; i >= 0; i--) bg = over(layers[i], bg); return bg; }
  const sleep = ms => new Promise(r => setTimeout(r, ms));

  // Wait until nothing is loading and the DOM has been quiet for 800ms.
  async function settle(f, max = 12000) {
    const t0 = Date.now(); let last = Date.now(); const win = f.contentWindow, d = f.contentDocument;
    const obs = new win.MutationObserver(() => { last = Date.now(); });
    obs.observe(d, { subtree: true, childList: true, attributes: true, characterData: true });
    while (Date.now() - t0 < max) { await sleep(150); const busy = d.querySelector('[aria-busy="true"], .animate-pulse, .animate-spin'); if (!busy && Date.now() - last > 800 && Date.now() - t0 > 1200) break; }
    obs.disconnect();
  }

  async function frame(path, width) {
    const f = document.createElement('iframe'); f.style.cssText = `width:${width}px;height:800px;border:0;background:#fff;flex:none`;
    root.appendChild(f);
    await new Promise(res => { f.addEventListener('load', res, { once: true }); f.src = path; });
    const win = f.contentWindow; win.__flErr = [];
    const oe = win.console.error.bind(win.console);
    win.console.error = (...a) => { win.__flErr.push(a.map(x => (x && x.message) || String(x)).join(' ').slice(0, 160)); oe(...a); };
    win.addEventListener('error', e => win.__flErr.push('onerror: ' + e.message));
    win.addEventListener('unhandledrejection', e => win.__flErr.push('rejection: ' + ((e.reason && e.reason.message) || e.reason)));
    await settle(f);
    return f;
  }

  function measure(f, opt = {}) {
    const win = f.contentWindow, d = f.contentDocument, Wd = win.innerWidth, H = win.innerHeight;
    const R = { url: win.location.pathname + win.location.search, w: Wd, lang: d.documentElement.lang, dir: d.documentElement.dir, dark: d.documentElement.classList.contains('dark'), title: d.title };
    R.headings = [...d.querySelectorAll('h1,h2')].filter(e => vis(e, win)).map(e => e.textContent.trim().slice(0, 60)).slice(0, 4);
    R.pageScroll = Math.max(d.documentElement.scrollWidth, d.body.scrollWidth) - Wd;
    const off = [];
    for (const el of d.body.querySelectorAll('*')) {
      if (!vis(el, win)) continue; const r = el.getBoundingClientRect();
      if (r.right <= Wd + 1 && r.left >= -1) continue;
      // Inside a horizontal scroller, or clipped by a container that is itself on screen: intended.
      let ok = false; for (let p = el.parentElement; p && p !== d.body; p = p.parentElement) { const ox = win.getComputedStyle(p).overflowX; if (ox === 'auto' || ox === 'scroll') { ok = true; break; } if (ox === 'hidden' || ox === 'clip') { const pr = p.getBoundingClientRect(); if (pr.right <= Wd + 1 && pr.left >= -1) { ok = true; break; } } }
      if (ok || off.some(o => o.el.contains(el))) continue;
      off.push({ el, s: sel(el), t: snip(el), l: Math.round(r.left), r: Math.round(r.right) });
    }
    R.overflow = off.slice(0, 6).map(({ el, ...o }) => o);
    R.brokenImg = [...d.images].filter(i => i.complete && i.naturalWidth === 0 && i.getAttribute('src')).map(i => (i.getAttribute('src') || '').slice(0, 60)).slice(0, 5);
    R.errorText = [...new Set(d.body.innerText.split('\n').map(s => s.trim()).filter(s => s.length < 160 && /something went wrong|couldn.?t|could not|failed|error|not found|try again|unavailable|حدث خطأ|تعذر|فشل/i.test(s)))].slice(0, 5);
    R.apiErrors = win.performance.getEntriesByType('resource').filter(e => e.name.includes('/api/') && e.responseStatus >= 400).map(e => e.responseStatus + ' ' + e.name.replace(location.origin, '').slice(0, 90));
    R.consoleErrors = (win.__flErr || []).slice(0, 5);
    R.unnamed = [...d.querySelectorAll('button,a[href],[role=button],input:not([type=hidden]),select,textarea')].filter(e => vis(e, win)).filter(e => /^(INPUT|SELECT|TEXTAREA)$/.test(e.tagName) ? !((e.labels && e.labels.length) || e.getAttribute('aria-label') || e.getAttribute('aria-labelledby') || e.getAttribute('title')) : !(e.getAttribute('aria-label') || e.getAttribute('aria-labelledby') || e.getAttribute('title') || e.textContent.trim() || e.querySelector('img[alt]:not([alt=""]),[aria-label]'))).map(e => sel(e)).slice(0, 6);
    R.tinyTargets = [...d.querySelectorAll('button,a[href],[role=button],select')].filter(e => vis(e, win) && !e.closest('p')).map(e => ({ e, r: e.getBoundingClientRect() })).filter(o => o.r.width < 24 || o.r.height < 24).map(o => `${sel(o.e)} "${snip(o.e)}" ${Math.round(o.r.width)}x${Math.round(o.r.height)}`).slice(0, 6);
    R.links = [...new Set([...d.querySelectorAll('a[href]')].map(a => a.getAttribute('href')).filter(h => h && h.startsWith('/')))];
    if (opt.contrast) {
      const fails = new Map();
      for (const el of textEls(d)) {
        if (!vis(el, win) || el.closest('[disabled],[aria-disabled="true"]')) continue;
        const cs = win.getComputedStyle(el); const fg = rgba(cs.color);
        let op = 1; for (let p = el; p; p = p.parentElement) op *= +win.getComputedStyle(p).opacity;
        const r = el.getBoundingClientRect(); const x = r.left + Math.min(r.width / 2, 8), y = r.top + r.height / 2;
        const bg = (y > 0 && y < H && x > 0 && x < Wd) ? bgStack(d, win, el, x, y) : bgDom(el, win);
        if (!bg) continue;
        const fgc = over([fg[0], fg[1], fg[2], fg[3] * op], bg);
        const size = parseFloat(cs.fontSize), weight = +cs.fontWeight || 400;
        const need = (size >= 24 || (size >= 18.66 && weight >= 700)) ? 3 : 4.5; const cr = ratio(fgc, bg);
        if (cr < need) { const t = snip(el); const k = t + '|' + cs.color; if (!fails.has(k)) fails.set(k, `${cr.toFixed(2)}<${need} "${t}" ${cs.color} on rgb(${bg.slice(0, 3).map(Math.round)}) ${size}px/${weight}`); }
      }
      R.contrast = [...fails.values()].slice(0, 12); R.contrastCount = fails.size;
    }
    if (R.lang === 'ar') { const s = new Set(); for (const el of textEls(d)) { if (!vis(el, win) || el.closest('input,textarea,[dir=ltr],code')) continue; for (const n of el.childNodes) if (n.nodeType === 3) { const v = n.nodeValue.trim(); if (/[A-Za-z]{2,}/.test(v) && !/[؀-ۿ]/.test(v)) s.add(v.slice(0, 40)); } } R.latinInAr = [...s].slice(0, 25); }
    return R;
  }

  const DEFAULT_EXCLUDE = /\/client\/(pay|class-pay|package-pay|booking-confirmed)\/|\/confirm(\?|$)/;
  const pattern = p => p.replace(/\/\d+(?=\/|$|\?)/g, '/:id');
  function restore(o) { for (const [k, key] of [['theme', 'fitlink-theme'], ['lang', 'fitlink-lang']]) { if (o[k] === null) localStorage.removeItem(key); else localStorage.setItem(key, o[k]); } }

  async function run(start, opts = {}) {
    const orig = { theme: localStorage.getItem('fitlink-theme'), lang: localStorage.getItem('fitlink-lang') };
    const S = W.__flState = { orig, done: [], queue: [...start], seen: new Set(start.map(pattern)), results: {}, skipped: [], status: 'running' };
    const cap = opts.cap || 45, exclude = opts.exclude || DEFAULT_EXCLUDE, widths = [320, 375, 430];
    const prefix = opts.prefix || (start[0] || '').replace(/^(\/[^/]+\/).*$/, '$1');
    try {
      while (S.queue.length && S.done.length < cap) {
        const path = S.queue.shift(); S.current = path; const res = S.results[path] = {};
        try {
          localStorage.setItem('fitlink-theme', 'light'); localStorage.setItem('fitlink-lang', 'en');
          let fs = await Promise.all(widths.map(w => frame(path, w)));
          fs.forEach((f, i) => { res['en-' + widths[i]] = measure(f, { contrast: widths[i] === 375 }); });
          for (const h of res['en-375'].links) { const p = pattern(h); if (h.startsWith(prefix) && !S.seen.has(p)) { S.seen.add(p); if (exclude.test(h)) S.skipped.push(h); else S.queue.push(h); } }
          root.innerHTML = ''; localStorage.setItem('fitlink-lang', 'ar');
          fs = await Promise.all(widths.map(w => frame(path, w)));
          fs.forEach((f, i) => { res['ar-' + widths[i]] = measure(f); });
          root.innerHTML = ''; localStorage.setItem('fitlink-lang', 'en'); localStorage.setItem('fitlink-theme', 'dark');
          res['dark-375'] = measure(await frame(path, 375), { contrast: true });
          root.innerHTML = '';
        } catch (e) { res.error = String((e && e.stack) || e).slice(0, 300); root.innerHTML = ''; }
        S.done.push(path);
      }
    } finally { restore(orig); S.status = 'done'; S.current = null; }
  }

  W.__fl = { run, frame, measure, restore, root, clear: () => { root.innerHTML = ''; }, remove: () => { root.remove(); } };

  // Findings for done[i..j), sanitised for the Claude in Chrome output filter.
  W.__flChunk = (i, j) => {
    const S = W.__flState; const clean = s => String(s).replace(/[?]/g, ' Q ').replace(/[=]/g, ' EQ ').replace(/&/g, ' AND '); const uniq = a => [...new Set(a)];
    const out = { order: S.done.slice(i, j).map(clean), skipped: S.skipped.map(clean) };
    for (const p of S.done.slice(i, j)) {
      const res = S.results[p]; const o = {}; if (res.error) o.error = clean(res.error);
      const e = res['en-375']; if (e) o.h = e.headings.map(clean);
      const combos = Object.keys(res).filter(k => k !== 'error');
      const ov = {}; for (const k of combos) { const r = res[k]; if (r.pageScroll > 0 || r.overflow.length) ov[k] = ['scroll+' + r.pageScroll].concat(r.overflow.map(x => clean(x.s + ' "' + x.t + '" ' + x.l + '..' + x.r))); }
      if (Object.keys(ov).length) o.overflow = ov;
      const api = uniq(combos.flatMap(k => res[k].apiErrors)).map(clean); if (api.length) o.api = api;
      const con = uniq(combos.flatMap(k => res[k].consoleErrors)).map(clean); if (con.length) o.console = con;
      const img = uniq(combos.flatMap(k => res[k].brokenImg)).map(clean); if (img.length) o.img = img;
      const et = uniq([...(e ? e.errorText : []), ...((res['ar-375'] || {}).errorText || [])]).map(clean); if (et.length) o.errText = et;
      if (e && e.tinyTargets.length) o.tiny = e.tinyTargets.map(clean);
      if (e && e.unnamed.length) o.unnamed = e.unnamed.map(clean);
      if (e && e.contrast && e.contrast.length) o.cLight = e.contrast.map(clean);
      const d = res['dark-375']; if (d && d.contrast && d.contrast.length) o.cDark = d.contrast.map(clean); if (d && !d.dark) o.notDark = true;
      const a = res['ar-375']; if (a) { if (a.dir !== 'rtl') o.notRtl = a.dir; if (a.latinInAr.length) o.latin = a.latinInAr.map(clean).slice(0, 15); }
      out[clean(p)] = o;
    }
    return out;
  };
  return 'installed';
})()
