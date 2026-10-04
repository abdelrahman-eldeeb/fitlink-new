# FitLink design system (MASTER)

Source of truth for how FitLink looks. Rewritten 2026-10-03 for the premium redesign; it replaces the 2026-08-04 generated file (which named Inter and an orange palette that were never used). Page files in `pages/` override this only where they say so.

Identity: teal accent, deep navy type, white surfaces, muted blue-grey secondary text, photography carries the colour. Editorial on discovery screens, dense and calm on operational ones. One coherent app, not the references pasted together.

## 1. Typography

Families: **IBM Plex Sans** (Latin) and **IBM Plex Sans Arabic** (Arabic, `html[lang='ar']`), weights 400/500/600/700 only (`font-extrabold` is retired; Plex has no 800). Sentence case everywhere. Numbers that are data get `tabular-nums` and sit in `<bdi>`.

| Class | EN | AR (index.css override) | Use |
|---|---|---|---|
| `text-display` | 34 / 1.05 / 700, −0.01em | 30 / 1.25, no tracking | One per editorial screen: greeting, hero headline, name on a photo |
| `text-h1` | 28 / 1.15 / 700 | 26 / 1.3 | Screen titles on tab roots |
| `text-h2` | 20 / 1.25 / 700 | 19 / 1.4 | Section headings |
| `text-h3` | 16 / 1.3 / 600 | 16 / 1.45 | Row and card titles |
| `text-body` | 15 / 1.5 | 15 / 1.7 | Paragraphs (inputs stay 16px for iOS) |
| `text-caption` | 12 / 1.4 / 500 | 12 / 1.6 | Labels under numbers, metadata |
| `text-overline` + `uppercase` | 11 / 1.3 / 700, 0.08em | 12 / 1.5, no uppercase, no tracking | `SectionLabel` only |
| `text-num-xl` | 48 / 1.0 / 700 | same | The one hero number per screen (56px on Tokens) |
| `text-num-l` | 26 / 1.1 / 700 | same | Metric strip values, prices on cards |
| `text-num-m` | 18 / 1.2 / 600 | same | Amounts and times inside rows |

Hierarchy: level 1 (what is needed now) gets display/hero-number weight, level 2 h2/h3, level 3 caption or behind a tap. One hero item and one filled CTA per screen.

## 2. Colour roles (tokens in `src/index.css`, Tailwind names in `tailwind.config.js`)

| Role | Token | Light / dark |
|---|---|---|
| Primary (actions, active, selected) | `bg-brand-fill` + `text-on-fill`; `text-brand` | #007378 fill, white label · brand text #007378 / #26D5E4 |
| Secondary | `bg-surface-tint-1` + `text-brand`; outline `border-border-brand` | #E0FAFA / #0B3B3F |
| Background | `--color-page` | #F1F5F9 / #020617 |
| Surface | `bg-surface`, sunken `bg-ink-100`, photo panel `bg-hero-panel` | #FFF / #0F172A |
| Text | `text-ink-900`, body on tints `text-ink-700` | |
| Muted | `text-ink-500`; hairline `border-line` | |
| Success (confirmed, completed, paid only, always with a label or check) | `text-success`, `bg-success-tint`, `bg-success-fill` + white | #15803D / #4ADE80 |
| Error | `text-red-600`, `bg-red-50`, `bg-danger-fill` | |
| Warning | `text-amber-700`, `bg-amber-50` | |
| Rating, leaderboard #1 | `text-rating` | #F59E0B both |

Never: white text on teal-500/600, Tailwind opacity modifiers on `var()` colours, hex in components, coloured side stripes, decorative gradients (bottom photo scrims are structural and allowed), glass cards (only the BottomNav is glass), emoji.

## 3. Space, radius, elevation

4px base. Gutter `px-5` (20). Section gap `mt-10` on editorial screens, `mt-8` on operational ones; heading to content 12; rows `py-3.5` divided by `border-line`/`divide-ink-100`. Touch targets 44px minimum, logging inputs 48px.

Radius: chips and buttons `rounded-pill`; inputs and small boxes `rounded-input` (12); cards `rounded-card` (16); feature panels `rounded-panel` (20); sheets and heroes `rounded-sheet` (24).

Elevation: one tier, `shadow-card` (light: soft shadow; dark: hairline ring), for discovery cards, floating bars and sheets only. Operational lists use hairlines.

## 4. Components (where they live)

- `Button` (primary / outline / ghost / danger; `size="sm"`), `Fields`, `Segmented` (2 to 3 options), `StatusTabs` (underline with counts), `TopHeader`, `BottomNav` (glass, unchanged).
- `components/CoachUI.tsx` kit: `Sheet`, `SheetAction`, `Switch`, `Stepper`, `StatusTabs`, `Initials`, `StatusDot`, `RevenueDonut`, `SectionLabel`, `NavRow`, `LockedState`, `TodayStat`, `StatTile`, plus `MetricStrip`, `HeroNumber`, `SectionHeader`, `ActivityRow`, `PhotoHero`.
- Domain pieces: `VenueCard` (coach/gym discovery cards), `PhotoCard` (photo-led owned items), `BookingSummary` (who/what/when/where/cost), `SetTable` (sets/reps/kg/rest columns), balance and package heroes on Tokens/Credit/Packages.
- States: `EmptyState`, `ErrorBanner`, `Skeleton*`, `Toast`, `ConfirmModal`.

## 5. Photography

One treatment: 16:9 list cards, 4:5 rail cards, full-bleed profile heroes. Overlays sit on a bottom `from-black/70` scrim; no tints or filters. Fallback is `VenueImage` initials on a tint. The bundled `/img/*.jpg` are placeholders to be swapped without code changes.

## 6. Motion

Action, then response, then confirmation. `fl-sheet-up` 260ms, `fl-fade-in` 180ms, `fl-view-in` 220ms, `fl-pop` 200ms, `fl-confirm` (check draws once), press `active:scale-[0.98]`. Nothing loops, nothing on scroll, `prefers-reduced-motion` cuts everything.

## 7. Mood per area

Home editorial and personal · Discover exploratory and visual · Coach human and premium · Booking focused and reassuring · Workout functional · Progress analytical and motivating · Community (leaderboards) energetic · Profile personal and calm · Coach/gym dashboards analytical and dense.

## 8. Pre-delivery checklist

Both themes, EN and AR (RTL mirrored, numbers isolated, no Arabic letter-spacing), 375px with no overflow, text 4.5:1 and icons 3:1, 44px targets, one CTA, one hero item, no invented data, `npm run call-surface` unchanged.
