# FitLink UI "vibe-code tells" audit and plan (Phase 1)

Date: 2026-10-03. Scope: `/Users/deeebb/fitlink--frontend` (branch `frontend`, clean). Audit only; no file was edited.
Method: `anthropic-skills:ui-ux-pro-max` (pro-rules, typography DB) and `design-superpowers:design-review` (visual quality, UX critic, WCAG 2.1 AA, DS compliance, motion). Maturity level **L2** (a token system and a shared kit exist: `index.css` tokens, `tailwind.config.js`, `components/CoachUI.tsx`, `Button`, `Card`, `Badge`, `EmptyState`).

Hard constraint for Phase 2: only classNames/CSS/tokens, static markup, fonts, icons, locale copy and literal UI strings change. No API calls, handlers, state, effects, routing, validation, conditions or data mapping. `FrontendCallSurfaceTest` must stay green.

---

## 0. Phase 2 status (2026-10-03, uncommitted in `fitlink--frontend`)

Owner decisions applied: IBM Plex Sans + IBM Plex Sans Arabic; client Home trio → divider rows; B5 everywhere; copy only for client/coach/gym + both locales (admin copy untouched, B6b skipped).

| # | Criterion | Done | What changed |
|---|---|---|---|
| 1 | Purple-to-blue gradient | **Done** | Welcome's 4 gradients → `var(--color-hero-panel)` (#0B2A2E) |
| 2 | Gradient hero text | n/a | absent |
| 3 | Emojis | **Done** | 🌐/🏋️ empty states → lucide `Globe`/`Dumbbell` (gym/Tour, client/GymTour, admin/GymTours ×2); waving hand removed; icons removed from Waitlist ×2 and the Explore filter headings |
| 4 | Inter | **Done** | `index.html` links + `index.css:5` @import removed; Plex Sans / Plex Sans Arabic at 400/500/600/700; `tailwind fontFamily.sans`; prices gained `tabular-nums` (26 sites) |
| 5 | Coloured-border cards | **Done** | 14 side stripes removed (amber → `bg-amber-50` tinted note, brand note → `bg-ink-100`, nested indents → neutral `border-ink-100`); matching borders dropped from tinted boxes in 30 files incl. `ErrorBanner`; Explore cards keep shadow only |
| 6 | Glass cards | **Done** | 8 blurred photo chips → solid `bg-black/65`; glass BottomNav kept |
| 7 | Dark-mode contrast | **Done** | dark tint-1 #0B3B3F; `--color-border` as `borderColor.DEFAULT` (+ `border-line`/`bg-line`); `--shadow-card(-md)` with dark hairline ring; nav idle icon `var(--ink-500)`; Icons.tsx hex defaults → tokens; chevrons/placeholder ink-300 → ink-500; disabled button labels readable |
| 8 | Icon trio | **Done** | client Home "What are you looking for?" → 3 divider rows, same links |
| 9 | Badge above headline | n/a | absent |
| 10 | Lucide everywhere | **Done** | `LucideProvider strokeWidth={1.75}` in `main.tsx`; active nav icons soft-filled (fillOpacity 0.16, Home redrawn as closed outline); decorative icons cut |
| 11–14 | shadcn / scroll fade / beam / hover fade | n/a | absent (row press opacity kept) |
| 15 | Spacing | **Done** | radius tokens `input 12 / card 16 / panel 20 / sheet 24` (34 arbitrary radii mapped; `rounded-input` now defined); 248 undefined ink utilities remapped in 94 files; `rtl:tracking-normal` on 27 lines; Home section rhythm |
| 16 | Em dashes | **Done** | en 98 → 0, ar 95 → 0; 9 non-admin code literals; 7 placeholders → en dash `–`. Admin literals untouched (B6b skipped) |
| 17 | Buzzword copy | **Done** | the 15 rewrites in EN + AR; three headings sentence-cased (Today's overview, Next up, Scan client QR) |
| 18–20 | serif / Grotesk / grain | n/a | absent |

Verification: `tsc --noEmit` clean; `npm run build` ok; `npm test` 69/69; `npm run call-surface` regenerated with **no diff**; visual pass at 375px on 5175 (Welcome, client Home, Explore, coach Home, gym Home in EN light + AR dark); harness deleted, server stopped.

---

## 1. The 20 criteria

| # | Criterion | Present? | Evidence (file:line) | Planned change | Batch |
|---|---|---|---|---|---|
| 1 | Purple-to-blue gradient | **No (variant present)** | No purple/violet/indigo anywhere. The same tell in brand colours: 4 decorative navy-to-teal `linear-gradient`s, used as the fallback when no admin hero photo is uploaded: `pages/auth/Welcome.tsx:42,47,52,57` | Replace the 4 gradients with one flat dark fill (`#0B2A2E`, the same panel colour client Home's hero uses), declared once as a CSS token `--color-hero-panel`. The photo scrim at `Welcome.tsx:220` stays | B4 |
| 2 | Gradient hero text | No | None. Welcome/Home headlines colour one word `text-teal-300` (`Welcome.tsx:251-255`, `client/Home.tsx:437-439`). That is a flat colour, not a gradient, and it sits on a dark photo (9.4:1) | None | - |
| 3 | Emojis in headings | **Yes (minor)** | Emoji used as empty-state icons: `pages/gym/Tour.tsx:60` (🌐), `pages/client/GymTour.tsx:87` (🌐), `pages/admin/GymTours.tsx:82` (🏋️), `:198` (🌐). Emoji used as a greeting mark: lucide `Hand` (a 👋 stand-in) after "Hey, name" at `client/Home.tsx:152`. The `RouteFallback.tsx` emoji are in a code comment, so out of scope. `★` in rating filters (`Explore.tsx:879`, `gym/BrowseCoaches.tsx:175`, en locale `gymSubtitle "4.5+ ★"`) is a typographic glyph, not emoji | Emoji → lucide `Globe` / `Dumbbell` passed as the `icon` node. Remove the `Hand` icon. Keep ★ | B4 |
| 4 | Inter everywhere | **Yes** | `index.html:27` (Google Fonts link), `src/index.css:5` (a **second**, duplicate `@import` of Inter), `index.css:156` body, `:258` Arabic fallback, `tailwind.config.js:67` `fontFamily.sans` | Swap the family (options in section 3). Remove the duplicate `@import` | B1 |
| 5 | Coloured-border cards | **Yes** | (a) **Side-stripe callouts**: amber `border-s-[3px] border-amber-500` at `coach/Home.tsx:171,279`, `gym/Home.tsx:120,302`, `gym/Classes.tsx:517,525`; brand `border-s-2 border-border-brand(-subtle)` at `coach/Availability.tsx:384`, `coach/Packages.tsx:194,284`, `coach/Invitations.tsx:93`, `gym/Positions.tsx:268,314`, `gym/Classes.tsx:534,637`. (b) **Tinted box plus a matching coloured border** (`bg-red-50 border border-red-100`, `bg-amber-50 border border-amber-100/200`, `bg-surface-tint-1 border border-border-brand-subtle`): about 60 sites in about 35 files, including the shared `ErrorBanner` (`components/Spinner.tsx:130`). (c) `Explore.tsx:616`: a card with both a border and a shadow | (a) Remove the stripe. Warnings get a leading 16px `AlertTriangle`/`Clock` in `text-amber-700` beside the text. Brand notes get a leading `Info` in `text-brand`. Nested-detail indents keep a **neutral** `border-ink-100` guide. (b) Keep the tint, drop the matching border. (c) Keep the shadow or the border, not both. Selected-state borders on chips and inputs are state, not decoration, and stay | B3 |
| 6 | Glassmorphism cards | **Partly** | The owner's glass BottomNav (`BottomNav.tsx:123,173`) **stays**. Blurred chips on photos: `VenueCard.tsx:127,167,179`, `Explore.tsx:628,636,713`, `Welcome.tsx:477` (Back pill), `gym/Profile.tsx:274` | Drop `backdrop-blur-sm` on the 8 chips and use a solid `bg-black/65` scrim. The owner already counts scrims as structural | B2/B4 |
| 7 | Low-contrast dark mode | **Mostly fine, with 4 real defects** | Measurements are in section 2. Text tokens pass. Failures: (i) `ink-500` on dark `surface-tint-1` is **3.36:1** (fails AA). (ii) 89 `border-ink-200` plus every colourless `border` render Tailwind's preflight default `#E5E7EB` in **both** themes, which glares as bright lines on dark. (iii) Cards have **no edge in dark mode**: `surface` = `bg` = `#0F172A`, and `shadow-card` is `rgba(0,0,0,.07)`. 46 uses, including `StatTile`. (iv) Nav idle icon is hard-coded `#94A3B8` (`Icons.tsx:17`): 2.56:1 on white in **light** mode (needs 3:1). Also: chevrons use `text-ink-300` (2.36 dark, 1.48 light) | Token fixes (section 2): dark `--color-surface-tint-1` to `#0B3B3F`. New `--color-border` token as Tailwind's `borderColor.DEFAULT`. Card shadow becomes a token with a 1px hairline ring in dark. `IDLE` becomes `var(--ink-500)`. Chevrons become `ink-500` | B1/B2 |
| 8 | Three icon boxes in a row | **Yes (1 clear instance)** | `client/Home.tsx:196-219`: "What are you looking for?" is 3 round icon tiles in `grid-cols-3`. Not counted: coach/gym "Today" `grid-cols-3` (`coach/Home.tsx:210`, `gym/Home.tsx:150`), which are typographic stat columns with no icons and are good. `EditProfile.tsx:375` is data-driven goal tiles of variable count. `coach/Packages.tsx:288` is a 3-option picker control. StatTiles are pairs, and the owner likes them | **Owner decision** (section 5). It came from an owner draft | - |
| 9 | Badge above the headline | No | No eyebrow pill above any `h1`/`h2`. `SectionLabel` is a group label over rows, not a hero eyebrow. The gym Home status badge sits *under* the name | None | - |
| 10 | Lucide icons everywhere | **Yes** | `lucide-react` 1.25.0, imported in 134 files (110 distinct icons). Stroke widths are mixed: lucide default 2, the custom `Icons.tsx` 1.75, and ad-hoc 1, 1.25, 1.75, 2 and 3 overrides. Decorative icons sit beside headings and greetings. Nav icons are custom (`Icons.tsx`) and only recolour on active | Keep lucide (no new dependency). Set one global stroke width, fill the active nav icons, prune decorative icons. Options in section 3 | B1/B2/B4 |
| 11 | Untouched shadcn UI | No | No `components/ui`, no shadcn, no Radix. All components are custom | None | - |
| 12 | Fade-in on scroll | No | No IntersectionObserver or scroll reveal. `fl-fade-in` (33 uses) runs on mount or expand at 180ms, and `prefers-reduced-motion` zeroes it (`index.css:294-299`) | None. (Optional: drop the purely decorative fade on the coach photo `coach/Home.tsx:166`) | - |
| 13 | Cursor-following beam | No | No mousemove or pointer-tracking effects. Pointer handlers exist only for swipe (nav, Welcome) | None | - |
| 14 | Buttons fade on hover | No (by the strict reading) | No `hover:opacity`. Primary uses `hover:brightness-95`. Rows use `active:opacity-70/80/90` (28 uses) as *press* feedback, which is valid on touch | Optional polish: kit rows (`NavRow`, `SheetAction`) use `active:bg-ink-100` (a native-style press highlight) instead of the opacity dip | B2 |
| 15 | Inconsistent spacing | **Yes** | 9 radius values (`rounded-xl/2xl/card/[14px]/[18px]/[20px]/[22px]/[24px]/[28px]`). `rounded-input` is used but **undefined** (`admin/Finance.tsx:156,180,184`). Home section gaps mix `mt-5/6/7/8`. 230 uses of **undefined** `ink-400/600/200` text (the text inherits `ink-900`, so hierarchy collapses: muted text renders full-strength). 13 undefined `bg-ink-50` render as no fill. 20 `tracking-wide/[0.08em]` and 15 `tracking-tight` with no `rtl:tracking-normal` (owner rule: no letter-spacing on Arabic) | Radius scale tokens. A vertical rhythm rule on the high-traffic screens. Mechanical remap of undefined ink shades. `rtl:tracking-normal` on the 35 sites | B1/B2/B4/B5 |
| 16 | Em dashes everywhere | **Yes** | en locale **98**, ar locale **95**. Code literals outside comments: about 16 user-facing non-admin strings, 16 `'—'` empty-value placeholders, and about 75 admin literal lines (English only) | Rewrite rule and samples in section 4 | B6 |
| 17 | Generic buzzword copy | **Mild** | Concentrated in onboarding/marketing lines and a few subtitles: "Discover a great new coach", "Meet your new favorite gym", "Track your journey and stay consistent.", "Your training starts here", "Booking Confirmed!". Most of the app's copy is concrete and good | Rewrite about 15 strings (section 4) | B6 |
| 18 | Serif italic accents | No | No `italic`, no serif family | None | - |
| 19 | Space Grotesk + Instrument Serif | No | Not loaded anywhere | None | - |
| 20 | Grain over a gradient | No | No feTurbulence or noise overlay | None | - |

**Summary:** present and to fix: 3, 4, 5, 7 (targeted), 10, 15, 16, 17. Partly present: 1 (brand-colour variant), 6 (photo chips only; the nav glass stays by owner decision). One owner decision: 8. Absent: 2, 9, 11, 12, 13, 14, 18, 19, 20.

---

## 2. Contrast measurements (WCAG 2.1 relative luminance, from `src/index.css`)

| Pair | Dark | Light | Verdict |
|---|---|---|---|
| ink-900 on surface | 16.30 | 17.85 | pass |
| ink-700 on surface | 12.02 | 10.35 | pass |
| ink-500 on surface | 6.96 | 4.76 | pass |
| ink-500 on ink-100 | 5.71 | **4.34** | light fails AA. The rule "use ink-700 on ink-100" already exists (Badge) |
| **ink-500 on surface-tint-1** | **3.36** | 4.36 | **both fail AA**. About 31 candidate sites (muted text inside tint panels) |
| ink-500 on surface-tint-2 | 3.70 | - | fails if used |
| brand on surface | 9.96 | 5.64 | pass |
| brand on tint-1 / tint-2 | 4.80 / 5.30 | 5.16 / 4.55 | pass |
| white on brand-fill `#007378` | 5.64 | 5.64 | pass |
| brand-fill vs surface (UI, 3:1) | 3.17 | - | pass |
| red-600 on surface / red-700 on red-100 | 9.41 / 7.88 | - | pass |
| amber-700 on amber-50 / amber-100 | 11.21 / 9.57 | - | pass |
| ink-300 used as text/icon (chevrons, disabled outline label) | **2.36** | **1.48** | fail. Chevrons are aria-hidden, but they are the row affordance |
| Nav idle icon `#94A3B8` (hard-coded) | 6.96 | **2.56** | light fails the 3:1 UI minimum |
| ink-100 divider vs surface | 1.22 | 1.10 | faint in both themes. Owner prefers rows with dividers, so the plan lifts the border token, not the ink-100 fill |
| Card edge (surface vs bg, `shadow-card`) | **1.00 + invisible shadow** | ok | cards disappear in dark |
| White on disabled primary (`bg-ink-300`) | 7.58 | 1.48 | disabled is exempt from WCAG, but the light label is unreadable. Optional: `disabled:text-ink-500` |
| `border-ink-200` (undefined, renders `#E5E7EB`) vs dark surface | about 14:1 | 1.26 | **glare in dark**, inconsistent with `border-ink-100` |

**Token-level fixes (both themes, in `index.css` + `tailwind.config.js`):**
1. Dark `--color-surface-tint-1: #005558` → `#0B3B3F`. Results: ink-500 on it 4.79, brand 6.85, brand-strong 7.63, ink-900 11.2. The icon tile stays visible against the surface (1.46). Light is unchanged. Also check the donut track and nav lens, which use this token. For light ink-500 on tint-1 (4.36), switch those secondary lines to `text-ink-700` at the sites (B5).
2. New `--color-border`: light `#E2E8F0` (visually what `#E5E7EB` shows today), dark `#334155` (1.72 vs surface). Wire it as `theme.extend.borderColor.DEFAULT`, so every colourless `border` and every undefined `border-ink-200` becomes theme-aware **with no file edits**. Then remap `border-ink-200` → `border` mechanically in B5, for clarity.
3. `boxShadow.card` / `card-md` → `var(--shadow-card)` / `var(--shadow-card-md)`. Light keeps today's values. Dark becomes `0 0 0 1px rgba(255,255,255,0.06), 0 2px 12px rgba(0,0,0,0.4)`, so cards get an edge.
4. `Icons.tsx:17` `IDLE = '#94A3B8'` → `'var(--ink-500)'` (4.76 light, 6.96 dark).

---

## 3. Options with cost

### Criterion 4: replace Inter

| Option | Latin | Arabic | Files | Dependency | Notes |
|---|---|---|---|---|---|
| **A (recommended) IBM Plex Sans + IBM Plex Sans Arabic** | Plex Sans 400–700 | Plex Sans Arabic 400–700, designed as one family with the Latin | `index.html` (swap the 2 font links), `index.css` (delete the `:5` @import; `:156`, `:258`), `tailwind.config.js:67` | None (Google Fonts, already preconnected) | A matched Latin/Arabic design, so the two languages share rhythm and weight. Good tabular figures for prices. Distinctive without being decorative. Slightly wider than Inter, so check the 430px truncations (nav labels, `TodayStat`) |
| B: native system stack (`-apple-system, BlinkMacSystemFont, 'SF Pro Text', Roboto, 'Noto Sans Arabic', sans-serif`) | SF Pro on iOS, Roboto on Android | SF Arabic / Geeza Pro on iOS | same 3 files, then delete both font links | None, and **zero network** | Best native feel for the Capacitor iOS app, works offline, and costs nothing to load. Risk: generic on web, and different per platform |
| C: Readex Pro (one family covering Latin + Arabic) | yes | yes | same 3 files | None | Geometric, sporty. Less mature hinting at 11px |
| Self-hosting (applies to A or C) | | | add `public/fonts/*.woff2` + `@font-face` in `index.css` | **None** (no npm package) | Recommended for the iOS build: fonts then load offline and with no Google request. It is not `@fontsource` (that would be a new dependency) |

Arabic note: whatever wins, `html[lang='ar']` keeps its own family declaration (`index.css:257-259`). With A it becomes `'IBM Plex Sans Arabic', 'IBM Plex Sans', system-ui`.

### Criterion 10: lucide everywhere

| Option | What | Files | Dependency | Verdict |
|---|---|---|---|---|
| **A (recommended) keep lucide, make it deliberate** | (1) `<LucideProvider strokeWidth={1.75}>` wrapping `<App/>` in `src/main.tsx`. This is a presentation-only context in lucide-react 1.25.0 (`dist/esm/context.mjs`), and explicit `strokeWidth` props still win. Every lucide icon then matches the custom `Icons.tsx` set at 1.75. (2) Active nav icons get a soft fill: in `Icons.tsx` `base(active)`, add `fill: var(--color-brand)` + `fillOpacity: 0.16`, and check per icon (Home, Calendar, Wallet, Chat, Profile, Users, Grid, Building, Clock, Briefcase). (3) `IDLE` becomes a token (section 2). (4) Prune decorative icons by one rule: *an icon must identify a row, an action, or a status. Never beside a heading, a greeting, or a self-explanatory text button.* First pass: `client/Home.tsx:152` (Hand), heading-adjacent icons on the high-traffic screens, and the emoji empty states. (5) Normalise the ad-hoc `strokeWidth` overrides (1 / 1.25 / 3) to 1.5 for large fallbacks and 2.5 for check marks | `main.tsx`, `Icons.tsx`, plus about 10 screen files for pruning | **None** | Cheapest, lowest risk, keeps RTL `rtl-mirror` handling, and the result reads as one consistent family |
| B: replace with Phosphor (`@phosphor-icons/react`) | Distinct look, real fill/duotone weights | all 134 files + a 110-name mapping | **New dependency** | Large diff for a style change. Not justified |
| C: replace with Tabler / Heroicons | Visually close to lucide | 134 files | New dependency | Changes little that users would notice. Rejected |

---

## 4. Copy rules (criteria 16 and 17)

**Em-dash rule (en and ar locales, and non-admin literal UI strings):**
- Two statements joined by a dash → **period**, as two sentences. Example: "Submitted {{date}}. Awaiting admin review."
- Elaboration or consequence → **colon** or **comma**. Example: "Closed: less than {{hours}}h before the start".
- Label plus value in a title or button ("Plan for X — date", "Register — EGP 200", "Visa — Online payment") → **" · "** (middle dot, already the app's separator).
- A parenthetical pair (— x —) → commas, or parentheses.
- Ranges → "to", or an unspaced en dash `9–12`.
- **Empty-value placeholders** (`'—'` in `coach/Home.tsx:216`, `gym/Home.tsx:156`, `client/Health.tsx:342`, `PackageUsagePanel.tsx:33,63`, `<option value="">—</option>` in `DietFoodEditor.tsx:93`, `GroceryItemEditor.tsx:95`, plus admin) → an en dash `–` (U+2013). It is the standard tabular "no value" mark, and it reads as a short rule rather than as prose punctuation. Only the literal changes, never the condition around it.
- **Arabic**: the same rule with Arabic punctuation: `،` for a comma, `:` and `.` as in Arabic, and ` · ` allowed. Never a Latin comma in Arabic text.
- Fragments that start with a dash and are concatenated in JSX must be rewritten as whole fragments, with the caller checked: `penalty.creditedBack` (" — {{amount}} credited back" → ", {{amount}} credited back", used in `PenaltyChargesList.tsx:126`), `password.needs` ("— needs: {{list}}" → "· needs {{list}}", `PasswordField.tsx:104`), `coach.plan.planLocked` (follows `sessionCompleted` with a space, `BookingWorkoutPlan.tsx:163` → "(the plan is locked)."). Also the code literals `{' — '}` (`BookingWorkoutPlan.tsx:153`), `` ` — ${...}` `` (`gym/Payout.tsx:97`, `client/ConfirmBooking.tsx:332`), `{name} — {name}` in `gym/PendingAssignments.tsx:227`, and `.join(' — ')` in the `BannerCard.tsx:82` aria-label → " · ".
- Code comments are out of scope.

**Worst 15 strings, with proposed rewrites (en; the ar file gets equivalent rewrites by a translator pass using the same keys):**

| # | Key | Now | Proposed |
|---|---|---|---|
| 1 | `welcome.slide.coach.headline` (+`.tab`) | Discover a great new <1>coach</1> | Book a <1>coach</1> near you |
| 2 | `welcome.slide.gym.headline` | Meet your new favorite <1>gym</1> | Compare <1>gyms</1> by price and rating |
| 3 | `welcome.slide.clientBase.headline` | Grow your <1>client base</1> | Get booked by new <1>clients</1> |
| 4 | `welcome.slide.growGym.headline` | Pack your classes, Grow your <1>gym</1> | Fill your classes, sell <1>memberships</1> |
| 5 | `client.home.weekSubtitle` | Stay consistent. Here’s what’s next. | Your booked sessions and classes. |
| 6 | `trainee.progress.sub` | Track your journey and stay consistent. | Weight, height and workouts over time. |
| 7 | `trainee.log.sub` | A quick way to keep track of your journey. | Saved to your progress history. |
| 8 | `trainee.workouts.emptyTitle` | Your training starts here | No workouts logged yet |
| 9 | `client.bookingConfirmed.title` / `.subtitle` | Booking Confirmed! / You're all set. See you at your session. | Booking confirmed / Show your QR code at the session to check in. |
| 10 | `coach.home.todayLine` | Here's what's happening today. | Today's sessions, clients and earnings. |
| 11 | `client.coachDetail.packagePurchased` | Package purchased! View it under My Packages. | Package purchased. Find it in My Packages. |
| 12 | `…submittedAwaiting` (l.193) | Submitted {{date}} — awaiting admin review. | Submitted {{date}}. Awaiting admin review. |
| 13 | `…priceNotSet` (l.758) | Price not set by coach — confirm directly. | The coach hasn't set a price. Confirm it with them. |
| 14 | `…registerFor` (l.806) / `…visaOnline` (l.1317) | Register — {{amount}} / Visa — Online payment | Register · {{amount}} / Visa · Online payment |
| 15 | `…cancelClosed` (l.1725) / `…save_zero` (l.3372) | Closed — within {{hours}}h of the start time / Save — no goals | Closed: less than {{hours}}h before the start / Save with no goals |

The remaining en em dashes (about 80) follow the rule mechanically. Each is one locale value, with no key changes.

---

## 5. Planned changes, by implementation batch

Each batch is one commit. Verify each batch with `tsc --noEmit`, `vite build`, and a light/dark × EN/AR screenshot pass on `frontend-verify` (5175, restarted) via a `zz-*` harness. Keep `FrontendCallSurfaceTest` green: no API-call lines are touched.

**B1: Tokens and type (global, CSS/config only)**
- `index.html`: swap the font links (section 3, A or B).
- `src/index.css`: remove the duplicate Inter `@import` (l.5). New body/Arabic families (l.156, l.258). Dark `--color-surface-tint-1` to `#0B3B3F`. New `--color-border` (light `#E2E8F0`, dark `#334155`). New `--shadow-card`, `--shadow-card-md` (both themes). New `--color-hero-panel: #0B2A2E` (the same in both themes, because it sits behind photos).
- `tailwind.config.js`: `fontFamily.sans`. `borderColor.DEFAULT: 'var(--color-border)'`. `boxShadow.card/card-md` → vars. `borderRadius` gets `input: '12px'` (fixes undefined `rounded-input`), `panel: '20px'`, `sheet: '24px'`. The `ink` scale is unchanged.
- `src/main.tsx`: `LucideProvider strokeWidth={1.75}` wrapper (presentation only).

**B2: Shared kit**
- `components/Icons.tsx`: `IDLE` → `var(--ink-500)`. Active fill (`fillOpacity 0.16`).
- `components/CoachUI.tsx`: `NavRow` chevron `text-ink-400` → `text-ink-500`. `NavRow`/`SheetAction` press `active:bg-ink-100` (optional, criterion 14). `Sheet` radius → `rounded-t-sheet`.
- `components/Spinner.tsx` (`ErrorBanner` l.130): drop `border border-red-100`.
- `components/VenueCard.tsx` (l.127,141,167,179): drop `backdrop-blur-sm`, chips `bg-black/65`, `rtl:tracking-normal` at l.141.
- `components/BannerCard.tsx` (l.70 `rtl:tracking-normal`, l.82 aria join " · "). Its `text-[#0F172A]` CTA label sits on a white pill in both themes, so it keeps a fixed dark colour. That colour moves into a token `--color-on-light` instead of a raw hex; it does not become `ink-900`, which inverts in dark mode.
- `components/Button.tsx`: `disabled:text-white` → `disabled:text-ink-500` on primary (optional; disabled legibility).
- `components/EmptyState.tsx`: no change. The emoji branch stays; emoji just stop being passed.

**B3: Coloured borders (criterion 5)**
- Side stripes → icon + text: `pages/coach/Home.tsx` (171, 279), `pages/gym/Home.tsx` (120, 302), `pages/gym/Classes.tsx` (517, 525, 534, 637), `pages/coach/Availability.tsx` (384), `pages/coach/Packages.tsx` (194, 284), `pages/coach/Invitations.tsx` (93), `pages/gym/Positions.tsx` (268, 314). Nested-detail indents → `border-ink-100`.
- Tinted box loses its matching border: `components/` PenaltyChargesList, PromoCodeField, SuspensionAppeal, ExternalBooking, RejectionModal, PackageRequestActions, RescheduleWidget. `pages/auth/` SuspendedGymPackageSessions, SuspendedStaffHome, RegisterClient, RegisterCoach. `pages/coach/` GroceryLists, MyBookings (172, 321-322), MyClasses, ClientDetail, DietPlans. `pages/gym/Revenue.tsx`. `pages/client/` Tokens, ClassPay, Health (788), Wallet (74), Perks, CoachDetail (285, 321, 635), Waitlist, Profile (107), MyBookings (461-462, 606-607, 702, 729), MyPasses, GymDetail. These are className-only changes inside existing ternaries; the condition stays as is.
- `pages/client/Explore.tsx:616`: drop `border border-ink-100` (keep the shadow, which is now theme-aware).
- Kept: `ScanClientQr.tsx:241-244` (the scanner frame corners are functional), and selected-state borders on chips and inputs.

**B4: High-traffic screens (criteria 1, 3, 6, 10, 15)**
- `pages/auth/Welcome.tsx`: the 4 `gradient` strings → `'var(--color-hero-panel)'` (the same object field, a static value). Back pill (l.477) without blur. `rtl:tracking-normal` on l.251.
- `pages/client/Home.tsx`: remove `Hand` (l.152). `#0B2A2E` → `var(--color-hero-panel)` (l.427, 433-434). `bg-teal-300 text-[#0F172A]` CTA kept, but via tokens. `rtl:tracking-normal` on l.155, 437. Section rhythm `mt-7`/`mt-6` → one value (`mt-8`). The LookingFor trio waits on the owner decision.
- `pages/client/Explore.tsx` (628, 636, 713 blur; 310, 804 tracking).
- `pages/coach/Home.tsx`, `pages/gym/Home.tsx`: chevrons `text-ink-300` → `text-ink-500` (coach 330, 350, 470; gym 264, 318), `rtl:tracking-normal` (coach 162, 255, 263, 418; gym 173, 181, 386), `rounded-[20px]` → `rounded-panel`.
- `pages/gym/Profile.tsx:274` (blur). `pages/gym/Tour.tsx:60`, `pages/client/GymTour.tsx:87`, `pages/admin/GymTours.tsx:82,198` (emoji → `<Globe/>` / `<Dumbbell/>`).
- `pages/client/MyBookings.tsx`, `pages/auth/Login.tsx`: radius/rhythm only. Login l.237 `text-ink-500` on tint-1 → `text-ink-700`.
- Remaining non-admin `tracking-*` without an RTL reset: `components/DietFoodEditor.tsx:146`, `GroceryItemEditor.tsx:154`, `FitAvatar.tsx:218`, `VenueImage.tsx:60`, `pages/auth/RegisterGym.tsx:122,133,142,165`, `pages/client/Health.tsx:325,398,454`, `pages/client/EditProfile.tsx:356,441,503,561`.

**B5: Mechanical token hygiene (criteria 7 and 15; large but rote)**
- `text-ink-400` → `text-ink-500` (81), `text-ink-600` → `text-ink-700` (64), `text-ink-200` → `text-ink-300` (1), `border-ink-200` → `border` (89), `bg-ink-50` → `bg-ink-100` (13), `bg-ink-200` → `bg-ink-100` (1). About 61 non-admin + 15 admin files. **This visibly lightens about 145 text elements that render near-black today.** This restores the intended hierarchy; see section 6.
- Muted text on tinted panels (`text-ink-500` inside `bg-surface-tint-1/2`, about 31 candidates such as `client/Referrals.tsx:131`): check each, and use `text-ink-700` where it fails.

**B6: Copy (criteria 16 and 17)**
- `src/locales/en/translation.json`: 98 em dashes + the 15 rewrites in section 4.
- `src/locales/ar/translation.json`: 95 em dashes (Arabic punctuation) + equivalents of the rewrites.
- Non-admin code literals: `components/RescheduleWidget.tsx:118,131`, `hooks/useGymClassPrompt.ts:84`, `hooks/usePostSessionPrompt.ts:383`, `lib/tour.ts:37`, `pages/coach/BookingWorkoutPlan.tsx:153`, `pages/gym/Payout.tsx:97`, `pages/gym/PendingAssignments.tsx:227`, `pages/client/ConfirmBooking.tsx:332`, `components/BannerCard.tsx:82`, and the 7 non-admin `'—'` placeholders.
- **B6b (optional, admin, English only):** about 75 admin literal lines in `pages/admin/*` (AdminPayoutsPanel, Bookings, Banners, Finance, Dashboard, Documents, Disputes, PenaltyAppeals, Tokens, TopPerformers, QrCodes, Coaches).

---

## 6. Needs owner decision

Only genuine conflicts with standing owner decisions are listed here.

1. **Client Home "What are you looking for?" icon trio (criterion 8)** at `client/Home.tsx:196-219`. It is exactly the "three icon boxes in a row" tell, but it came from the owner's 2026-10-01 Home draft. The owner also likes draft-style icon tiles. Options: (a) keep it; (b) turn it into three `NavRow`-style rows with dividers (icon, label, hint, chevron), which matches the owner's "open rows with dividers" preference and keeps the same links; (c) a horizontal segmented chooser with text only. Recommendation: (b).
2. **Remapping the undefined `ink-400/600` (B5).** No standing decision forbids it, but it changes how about 145 already-approved elements look (they render near-black today). Confirm before B5 runs, or limit it to the kit and the high-traffic screens.

Not a conflict, but the owner must pick: **the font** (section 3, A Plex or B system stack).

## 7. Out of scope / not changed

- The glass BottomNav (`BottomNav.tsx`, owner request), black photo scrims, modal backdrops, the 430px shell, dark mode, brand `#00C4CC` and `--color-brand-fill`.
- `StatTile`, `NavRow tile`, and the gym StatTile pairs (owner likes them). Typographic "Today" stat columns. Data-driven goal tiles (`EditProfile.tsx:375`).
- Mount animations (`fl-*`), which are short and reduced-motion-safe. The scanner frame corners. Selected-state borders. The password strength meter colours.
- Code comments (including the `RouteFallback.tsx` emoji and em dashes in comments).
- **Noticed, not fixed here (logic/i18n, separate task):** hard-coded English user-facing strings that bypass i18n: `components/RescheduleWidget.tsx:118,131`, `hooks/useGymClassPrompt.ts:84`, `hooks/usePostSessionPrompt.ts:383`, `lib/tour.ts:37`. B6 only swaps their dashes; localising them needs `t()` calls, which is a code change.
- Admin screens beyond B6b and the B5 remap (English only, internal).
