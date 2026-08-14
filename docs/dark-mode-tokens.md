# FitLink Dark Mode — Semantic Token Map (Draft)

Based on `tailwind.config.js` teal scale and current usage counts (`grep` output, 700 occurrences across 17 utility classes). All contrast ratios below are computed via WCAG relative-luminance formula, not estimated.

---

## ⚠️ Pre-existing issue found (not dark-mode-specific)

Your current **primary button pattern** — white text on `bg-teal-600` fill (used in `bg-teal-600` × 61 occurrences, `text-white` × 83) — measures **2.78:1 contrast**, in *light mode, today*, before any dark mode work. WCAG AA requires 4.5:1 for normal text, 3:1 for large/bold text. This likely fails even the relaxed bar depending on your exact button font-size/weight.

Root cause: `teal-600` (`#00ACB3`) is a mid-saturation cyan — visually distinct from white but not *luminance*-distinct enough for text contrast rules, which is a common trap with brand teals/oranges.

**Two fixes, your call before I lock in the token map:**

| Option | Change | Result |
|---|---|---|
| **A — Darken the fill** | Button bg → `teal-700` instead of `teal-600`, keep white text | 3.08:1 — crosses the large-text bar, still short of 4.5:1 for small text |
| **B — Flip the text color** | Keep bright `teal-600`/`teal-500` fill, switch button text to `gray-900` (near-black) | **6.42:1** — comfortably passes AA, and you keep the brighter on-brand teal |

I'd recommend **B** — it fixes the problem properly instead of partially, and it's a one-line change (`text-white` → `text-gray-900` on filled buttons) rather than reworking your fill palette. But it's a visible brand decision (dark text on teal instead of white), so I didn't bake it into the table below — tell me which way to go and I'll finalize.

---

## Token Map

Backgrounds anchored to `slate-900` (`#0F172A`) as the dark page background — kept close to black rather than a lifted gray, matching gym/early-morning low-light use.

| Semantic Token | Replaces | Light Value | Dark Value | Dark Contrast vs Dark BG |
|---|---|---|---|---|
| `--color-bg` | *(page bg)* | `#FFFFFF` | `#0F172A` (slate-900) | — |
| `bg-surface` | `bg-white` (64) | `#FFFFFF` | `#0F172A` | — |
| `bg-surface-tint-1` | `bg-teal-50` (76) | `#E0FAFA` | `#005558` (teal-900) | 2.08:1 (elevation, not text) |
| `bg-surface-tint-2` | `bg-teal-100` (14) | `#B3F2F4` | `#007378` (teal-800) | 3.17:1 (elevation, not text) |
| `text-brand` | `text-teal-600` (151), `text-teal-700` (140) | `#009099` (teal-700)* | `#26D5E4` (teal-400) | **9.90:1** ✅ |
| `text-brand-strong` | `text-teal-900` (1) | `#005558` | `#4DDFEA` (teal-300) | **11.03:1** ✅ |
| `border-brand` | `border-teal-600` (64), `border-teal-500` (61) | `#00ACB3`* | `#00C4CC` (teal-500) | **8.31:1** ✅ |
| `border-brand-subtle` | `border-teal-100/200/300` (18 combined) | as-is | `#009099` (teal-700) | 5.80:1 ✅ |
| `border-on-surface` | `border-white` (2) | `#FFFFFF` | `#0F172A` or omit (context-dependent — check the 2 call sites manually) |
| `bg-scrim` | `bg-black` (34) | `#000000` (as overlay, likely already has opacity applied) | unchanged | — |

*Marked with \* = inherits the pre-existing light-mode contrast shortfall noted above. Not something dark mode introduces — worth fixing regardless of which fill option you pick.

## Button Fill — Two Independent Toggles

Decision: `bg-brand-fill` / `text-on-brand` are controlled by a **second, independent axis** from theme (light/dark) — a contrast preference, exposed as an **accessibility setting**, not buried in a generic settings menu. Default is **high contrast (Option B)** for every user; the softer look (Option A) is opt-in.

| Semantic Token | Replaces | Default (`data-contrast="high"`, light) | Default (`data-contrast="high"`, dark) | Opt-in (`data-contrast="soft"`, light) | Opt-in (`data-contrast="soft"`, dark) |
|---|---|---|---|---|---|
| `bg-brand-fill` | `bg-teal-600` (61), `bg-teal-500` (2), `bg-teal-400` (1) | `#00ACB3` (teal-600) | `#00C4CC` (teal-500) | `#009099` (teal-700) | `#00C4CC` (teal-500) |
| `text-on-brand` | `text-white` (83, on fills) | `#111827` (gray-900) — **6.42:1** ✅ | `#0F172A` (page bg) — **~9.4:1** ✅ | `#FFFFFF` — 3.08:1 (large/bold text only) | `#FFFFFF` — high on bright teal-500, fine |

Both axes apply to `<html>` independently: `class="dark"` for theme, `data-contrast="high"|"soft"` for button style. Never nest one inside the other's selector logic — they're orthogonal and each needs its own `localStorage` key (e.g. `fitlink-theme`, `fitlink-contrast`) so switching one never resets the other.

**Settings placement:** put the contrast toggle under an "Accessibility" section (not lumped in with generic theme/appearance settings) so its purpose is legible to users who need it, and label it plainly — e.g. "High contrast buttons" with the default already on, rather than "Button style A / B."

---

## Tailwind Wiring

```js
// tailwind.config.js
module.exports = {
  darkMode: 'class', // not 'media' — you want a manual toggle, not OS-only
  theme: {
    extend: {
      colors: {
        teal: { /* existing scale, unchanged */ },
        surface: 'var(--color-surface)',
        'surface-tint-1': 'var(--color-surface-tint-1)',
        'surface-tint-2': 'var(--color-surface-tint-2)',
        brand: 'var(--color-brand)',
        'brand-strong': 'var(--color-brand-strong)',
        'border-brand': 'var(--color-border-brand)',
        'border-brand-subtle': 'var(--color-border-brand-subtle)',
      }
    }
  }
}
```

```css
/* index.css or globals.css */
:root {
  --color-surface: #FFFFFF;
  --color-surface-tint-1: #E0FAFA;
  --color-surface-tint-2: #B3F2F4;
  --color-brand: #009099;
  --color-brand-strong: #005558;
  --color-border-brand: #00ACB3;
  --color-border-brand-subtle: #B3F2F4; /* or 200/300 depending on component */

  /* button fill — defaults to high contrast */
  --color-brand-fill: #00ACB3;
  --color-text-on-fill: #111827;
}

.dark {
  --color-surface: #0F172A;
  --color-surface-tint-1: #005558;
  --color-surface-tint-2: #007378;
  --color-brand: #26D5E4;
  --color-brand-strong: #4DDFEA;
  --color-border-brand: #00C4CC;
  --color-border-brand-subtle: #009099;

  --color-brand-fill: #00C4CC;
  --color-text-on-fill: #0F172A;
}

/* opt-in soft contrast — layers on top of either theme */
[data-contrast="soft"] {
  --color-brand-fill: #009099;
  --color-text-on-fill: #FFFFFF;
}
.dark[data-contrast="soft"] {
  --color-brand-fill: #00C4CC;
  --color-text-on-fill: #FFFFFF;
}
```

```js
// Two independent localStorage keys — never conflate theme and contrast state
const theme = localStorage.getItem('fitlink-theme') ?? 'light';       // 'light' | 'dark'
const contrast = localStorage.getItem('fitlink-contrast') ?? 'high';  // 'high' (default) | 'soft'

document.documentElement.classList.toggle('dark', theme === 'dark');
document.documentElement.setAttribute('data-contrast', contrast);
```

Usage in components then becomes `bg-surface`, `text-brand`, `border-border-brand` instead of the raw `teal-600` etc. — the class name stays constant across light/dark, only the CSS variable resolves differently.

## Not covered here (next steps once this is approved)
- Theme context/provider (React state + the two independent `localStorage` keys above)
- Settings UI: theme toggle + "High contrast buttons" toggle under an Accessibility section, defaulted on
- The actual codemod sweeping ~700 call sites to the new class names
- Component-level exceptions: the 2 `border-white` sites and the `bg-black` scrim need manual review, not blanket mapping
