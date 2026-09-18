# FitLink UI/UX findings — Agent 4 (Senior UI/UX Engineer), 2026-09-18

Static audit of `/Users/deeebb/fitlink--frontend` @ `a6972fa` (clean tree apart from untracked `scripts/__pycache__/`).
Read-only; nothing edited. Working scripts and raw output: `scratchpad/ux/` (catches.py/.json, hardcoded.py,
jsxtext.py, keys.py, contrast.py/.txt, targets.py).

Baseline read first: HANDOFF §0.00, §0.0 (lines 213–1747), §0.2d item 6; memory notes brand / i18n / back_navigation /
list_filters; `design-system/fitlink/MASTER.md`; `UX_RULES.md`. Earlier fixes are not reported again unless source shows
they regressed or were incomplete.

## Tool runs (verified)
| Check | Result |
|---|---|
| `npx tsc --noEmit` | exit 0 |
| `npm test` | 28 pass / 0 fail (6 suites) |
| `node scripts/check-i18n.mjs` | en 2123 / ar 2242 keys, "Both files cover the same keys" |
| Own script: `t('…')` literal keys missing from en | 0 |
| Own script: ar values identical to en | 3 (email placeholder, two platform names; fine) |
| dist/ (not rebuilt) | entry `index-*.js` 598 KB (182 KB gzip); PanoramaViewer 669 KB (173 KB gz, lazy); jsQR 131 KB (lazy); CSS 36 KB (7.5 KB gz); public images 21 KB total |

## Severity counts
HIGH 2 · MEDIUM 14 · LOW 12 · INFO 1 (29 findings) · CRITICAL 0 · BLOCKER 0 — details in "Summary" at the end.

---

## A. Destructive actions, money buttons, double-submit

### UX-001 · Refusing cash / rejecting a cash purchase is one tap, with no confirmation
- Agent: 4 · Category: UX / money safety
- Description: "Unpaid" on a session/class cash payment cancels the booking, frees the place and charges the client a penalty (the component's own copy says so), yet it fires on first tap. The same one-tap pattern rejects cash package and membership purchases ("voids the purchase"). Neighbouring buttons are "Accept"/"Paid", so a mis-tap on a 36–40 px pill in a row of two produces an irreversible penalty on a client.
- Evidence: `src/components/PendingCashPayments.tsx:51-63` (`decide` → `cashPaymentsApi.reject`), button `:106-112` (`h-9`); copy `:78-80`. `src/pages/coach/Packages.tsx:56-67`, button `:187`. `src/pages/gym/Packages.tsx:49-60`, button `:97`. `src/pages/gym/Memberships.tsx:96-108`, button `:214`. None of these files renders `ConfirmModal`/`Dialog` for this path (grep).
- Affected: coach Home/Bookings (cash queue), coach Packages, gym Packages, gym Memberships · Feature: cash settlement
- Severity: HIGH · Priority: P1 · Launch: PRE-LAUNCH · Confidence: High
- Fix: route the negative decision through the existing `ConfirmModal destructive busy` (name client, amount and consequence: "cancels the booking and charges {name} {amount}"). Keep positive "Accept" one-tap. Raise the pair to h-11.
- Status: Open · Assigned: frontend · Verification: signed-in coach/gym, pending cash row, tap Unpaid → modal appears, Cancel leaves row. · Regression risk: Low

### UX-002 · Booking can proceed to payment with "EGP 0.00" when the price lookup fails
- Category: UX / payments · Description: `ConfirmBooking` swallows a pricing failure into `price = null`, shows "Price not set by coach — confirm directly", but the Card and Cash buttons stay enabled; the card path navigates to Pay with `displayPrice: promo?.finalAmount ?? price ?? 0`, so the card screen shows "Total due EGP 0.00" and "Pay EGP 0.00" while the server (which reprices since §6u) will record the real price. Requirement "Price visible before payment" is violated for exactly the case where something went wrong.
- Evidence: `src/pages/client/ConfirmBooking.tsx:93` (`.catch(() => setPrice(null))`), `:216`, `:233`, `:238` (`?? 0`), button `:474` disabled only on `loadingPrice || insufficientCredit || coachChoiceMissing`; `src/components/CardPaymentScreen.tsx:62-65,81`. Also `src/pages/client/Pay.tsx:68` swallows a booking-load failure and `:104-106` falls back to amount 0.
- Affected: client ConfirmBooking → Pay · Feature: single-session booking
- Severity: HIGH · Priority: P1 · Launch: PRE-LAUNCH · Confidence: Medium-High (frontend certain; what the server charges in the stub is backend's to confirm)
- Fix: disable VISA/CASH when `price === null` (show ErrorBanner with Try again instead of "confirm directly"); make Pay refuse to render a 0 amount for a paid method; better: have the server return the quote it will charge and display that.
- Status: Open · Verification: force pricing endpoint to 500 in devtools; Book button must be disabled. · Regression risk: Low

### UX-003 · Money endpoints outside the five purchase paths carry no idempotency key
- Category: reliability / double-submit · Description: Booking, class registration, package and membership purchase and `/api/payments` use `postIdempotent` + `useIdempotencyKey` (verified: `api/bookings.ts:37`, `schedules.ts:46`, `packages.ts:43`, `memberships.ts:26`, `payments.ts:5`; hooks in ClassPay, CoachDetail, PackagePay, ConfirmBooking, Pay, GymDetail). The other money writes use plain `api.post/patch` and rely only on React's `disabled`/`loading`, which does not cover a retry after a client-side timeout or a double tap landing before re-render: penalty pay-off (client `Pay.tsx:94`, coach/gym `pages/PenaltyPay.tsx:28-29`), credit cash-out (`client/Credit.tsx:60`, `coach/Profile.tsx:155`, `gym/Profile.tsx:183`), perk redemption (`client/Perks.tsx:69`, spends points), cash confirm/reject (`api/cashPayments` via `PendingCashPayments.tsx:54`), reschedule approve with a card top-up (`RescheduleWidget.tsx:73`).
- Buttons are disabled while in flight in all of these (verified: Button `loading`, `busyKey`, `busyId`) — good; the gap is server-side replay safety.
- Severity: MEDIUM · Priority: P2 · Launch: PRE-LAUNCH (penalty pay-off and perk redeem), POST-LAUNCH (rest) · Confidence: Medium (backend may already be naturally idempotent for some — e.g. pay-off of a zero balance; backend agent to confirm)
- Fix: `postIdempotent` for penalty pay, credit redeem, perk redeem, reschedule approve; backend honours `Idempotency-Key` on those routes.
- Regression risk: Low

### UX-004 · Reschedule: approving can charge a card on one tap; copy and amounts are English
- Evidence: `src/components/RescheduleWidget.tsx:69-82` (`approve(..., priceDifference > 0 ? 'VISA' : undefined)`), buttons `:129-134` (text-xs, no padding, ~16 px tall, no confirm); English at `:110-111`, `:118`, `:124-125` (`Costs EGP {n} more — approving takes card payment.`). Reject is also unconfirmed. Load failure of the pending request is swallowed (`:38`), so a failed load shows "Request reschedule" again.
- Affected: client + coach My Bookings · Severity: MEDIUM · Launch: PRE-LAUNCH (a charge with no confirmation and no Arabic) · Confidence: High
- Fix: ConfirmModal on approve when `priceDifference > 0` stating the amount via `fmt.egp`; i18n keys; h-11 buttons; surface load errors.

### UX-005 · Other destructive actions without confirmation or busy state
| Action | Evidence | Confirm | Busy/disabled |
|---|---|---|---|
| Coach deletes a certificate (can drop an approved nutrition cert → loses diet-package eligibility) | `pages/coach/Profile.tsx:291-300`, button `:657-662` | none | none (double tap → second DELETE errors) |
| Coach deletes a portfolio photo | `coach/Profile.tsx:362-370`, `:737` | none | none |
| Coach withdraws an open slot | `coach/Availability.tsx:129-141`, `:416` | none | yes |
| Gym removes a coach's slot | `gym/Sessions.tsx:132-142`, `:291` | none | yes |
| Disconnect Strava | `components/MyRuns.tsx:88-96`, `:127` | none | none |
| Gym accepts/rejects a coach application | `gym/Positions.tsx:274`, `:280` | n/a | none |
- Verified as confirmed already (not findings): client cancel booking (Dialog, `client/MyBookings.tsx:659-680`), coach cancel session (`coach/MyBookings.tsx:411-430`), gym class deactivate (`gym/Classes.tsx:535-541`), template delete (`coach/Templates.tsx` ConfirmModal), tier delete/deactivate (`gym/Memberships.tsx` ConfirmModal), package delete/deactivate (`coach/Packages.tsx`), close position (`gym/Positions.tsx`), remove coach (`gym/MyCoaches.tsx`), admin Send money (`admin/QrCodes.tsx:92-105` + `setSending`).
- Severity: MEDIUM (cert delete) / LOW (rest) · Launch: POST-LAUNCH · Confidence: High
- Fix: ConfirmModal for cert/photo delete and slot withdraw; `disabled` while in flight everywhere.

### UX-006 · Perk redemption spends points with no confirmation; success toast English
- Evidence: `src/pages/client/Perks.tsx:65-78` (redeem on tap), `:70` `showToast(\`Redeemed "${perk.name}"\`)`, `:127` "claimed", `:131` "pts". · Severity: LOW-MEDIUM · Launch: POST-LAUNCH · Fix: ConfirmModal "Spend {n} points on {perk}?"; keys.

---

## B. Network failure, timeouts, session expiry (API client)

### UX-007 · No request timeout, no offline handling, raw network errors reach the screen
- Description: `request()` is a bare `fetch` — no `AbortController`/timeout, no retry, no `navigator.onLine`/`offline` listener anywhere in `src` (grep: 0 hits). On a stalled mobile connection a `loading` button (booking, payment) spins forever and the user cannot tell whether they paid. A network failure throws a `TypeError` ("Failed to fetch" / Safari "Load failed"), not an `ApiError`; 23 non-admin handlers display `e?.message || t(...)`, so they print that English browser string (e.g. `coach/Availability.tsx:169,183`, `gym/Classes.tsx:84,132,147`, `client/Credit.tsx:64`). 401 and non-JSON fallbacks are hard-coded English (`api/client.ts:82`, `:113`, `:134`, `:137`).
- Evidence: `src/api/client.ts:64-118`, `:128-140`.
- Severity: MEDIUM · Priority: P2 · Launch: PRE-LAUNCH (mobile app on Egyptian mobile data; payment buttons) · Confidence: High
- Fix: wrap fetch with a timeout (e.g. 20–30 s via `AbortSignal.timeout`) mapped to an `ApiError(0, t('errors.timeout'))`; map `TypeError` to `ApiError(0, t('errors.offline'))`; a small offline banner in the layouts. For idempotent POSTs, the "timed out — check My Bookings before retrying" message matters most.

### UX-008 · Session expiry signs the user out silently and loses the destination
- Evidence: `context/AuthContext.tsx:221-224` clears state; `components/ProtectedRoute.tsx:14-15` `<Navigate to="/welcome" replace />` without `state.from`; Login has no return-to (no `location.state` use in `pages/auth/Login.tsx`). The thrown "Your session has ended" message is never shown because the screen unmounts. Any unsaved form is lost (the unsaved-changes guard is bypassed by design on sign-out).
- Severity: LOW-MEDIUM · Launch: POST-LAUNCH · Fix: pass `from` + a `reason=expired` flag; Login shows a one-line notice and returns there.

### UX-009 · Server error text is English in Arabic mode (systemic)
- 145 non-admin sites render `ApiError.message` straight from the backend (`grep -E "(err|e|error)\??\.message"`); backend validation messages are "plain English, in the backend" (owner decision 2026-09-14) and the API has no error codes (`lib/blockingErrors.ts:11-14`). So every refusal an Arabic user hits — slot taken, one-session-per-day, late-cancel rules — is English.
- Severity: MEDIUM · Launch: PRE-LAUNCH decision for the Product Owner (Alexandria market) · Confidence: High
- Fix: backend adds a stable `code` to `ErrorResponse`; frontend maps codes to `errors.*` keys, falling back to the message. Start with the ~15 booking/payment rule refusals.

---

## C. Swallowed errors (§0.2d item 6, re-counted)

### UX-010 · 146 catch sites neither surface nor rethrow; several hide money/booking state
- Count (script `ux/catches.py`, all of `src`): 359 catch sites — 213 surface (set an error, toast, rethrow), **106 empty** (`() => {}`, `() => []`, `() => null`, comment-only), **40 fall back to an empty/neutral value**. HANDOFF said 91 and UX_RULES said 77 "enrichment" sites; the number has grown and not all are enrichment.
- Load-bearing ones (a failure silently changes what the user can do or believes):
  | Site | Effect of silent failure |
  |---|---|
  | `client/ConfirmBooking.tsx:113` (usable packages), `:118` (credit balance) | Package / Credit payment options simply do not appear; user pays card for a session their package covers |
  | `client/ConfirmBooking.tsx:93` | see UX-002 |
  | `client/ClassPay.tsx:78` (covering membership) | membership-covered class shown as payable |
  | `client/Pay.tsx:68` | amount 0 on pay screen |
  | `components/PenaltyChargesList.tsx:46` (appeals per charge → `[]`) | an appealed charge shows as un-appealed; user may appeal again or think appeal lost |
  | `components/RescheduleWidget.tsx:38` | pending proposal hidden; "Request" offered again |
  | `components/NotificationBell.tsx:113` (dismiss one) | row stays, no message (already named in §0.2d) |
  | `coach/Earnings.tsx:68`, `gym/Revenue.tsx:67-69` | earnings sections silently blank/zero |
  | `gym/PendingAssignments.tsx:41-44`, `gym/Memberships.tsx:90-91` | queues look empty ("nothing waiting") on failure |
  | `components/PendingCashPayments.tsx:47` (`setItems([])`) | cash queue shows "Nothing waiting" on failure — coach may never confirm cash |
- Severity: MEDIUM · Launch: PRE-LAUNCH for the money/booking rows above; the rest POST-LAUNCH · Confidence: High (sites) / Medium (impact per site)
- Fix: promote the listed rows to `useSection` + `SectionBody` (error + retry) — the pattern UX_RULES rule 9 already defines. Add UX_RULES rule: "a queue or a payment option may not render its empty state from a failed load".

---

## D. Accessibility

Verified holding from the earlier audit (source): shared `Dialog` has role dialog/alertdialog, `aria-modal`, focus-in, Tab trap, Escape, focus return, and never auto-focuses a destructive first button (`components/Dialog.tsx:31-99`); `Button` sets `disabled` + `aria-busy` while loading (`Button.tsx:59-63`); `Fields.tsx` labels wrap inputs, `aria-invalid` + `aria-describedby` + `role="alert"` errors (`:19-35`, `:69-105`); `CollapsibleSection` has `aria-expanded`/`aria-controls`; read-only `StarRating` is one `role="img"`; `<html lang/dir>` switch in `context/LanguageContext.tsx:33-34` and pre-paint in `index.html:42-58`; `prefers-reduced-motion` honoured (`index.css:271-276`); visible `:focus-visible` ring in brand token; pinch-zoom not blocked (`index.html:10`); every `<img>` has alt (decorative `alt=""` on venue/hero images, `qrPass.alt` on the pass). Only ONE icon-only button lacks a name (UX-014) — the earlier label sweep held.

### UX-011 · Payment-method and choice "cards" expose no selected state to assistive tech
- Evidence: `client/ConfirmBooking.tsx:360-423` (VISA/CASH/PACKAGE/CREDIT/MEMBERSHIP buttons, selection shown only by border + tint + text colour; no `aria-pressed`, no radiogroup), package/membership pickers `:444-470`; the coach-choice dropdown `:283-313` has no `aria-expanded`/listbox semantics. Same idiom in ClassPay / GymDetail purchase sheets (not individually re-read). A screen-reader user on the core pay flow hears five identical-sounding buttons and cannot tell which method is chosen.
- Note: the signed-in contrast/label harness **excluded** Pay, ClassPay, PackagePay, ConfirmBooking and BookingConfirmed (HANDOFF §0.0 line ~667) — the money screens were never measured.
- Severity: MEDIUM · Launch: PRE-LAUNCH (inaccessible core flow) · Confidence: High
- Fix: `role="radiogroup"` + `role="radio" aria-checked` on the method cards (or `aria-pressed`), `aria-expanded` on the coach dropdown. Then run the harness on the five excluded screens with a stubbed state.

### UX-012 · Contrast failures in token pairs the audit did not measure
Computed from `src/index.css` tokens (`ux/contrast.py`, WCAG formula):
| Pair | Light | Dark | Where |
|---|---|---|---|
| `text-amber-600` on surface | **3.19** | 12.38 | 7 sites: `PenaltyChargesList.tsx:13` (PENDING appeal), `RescheduleWidget.tsx:109`, `coach/Profile.tsx:498` (strike count), `coach/MyBookings.tsx:345`, `client/CoachDetail.tsx:424`, `client/Waitlist.tsx:38` (30-min offer countdown), `:204`, `client/MyBookings.tsx:473` |
| `text-ink-500` on `bg-surface-tint-1` (selected card subtitle) | 4.36 | **3.36** | selected payment-method cards `ConfirmBooking.tsx:372-404` and similar selected states |
| input border `border-ink-300` vs surface (WCAG 1.4.11 needs 3:1) | **1.48** | **2.36** | every `Fields.tsx` input (`:55`) |
| `border-border-brand` selection outline vs surface | **2.78** | 8.30 | selected chips/cards — the only non-colour-of-text cue |
| `border-ink-200` (undefined → preflight #E5E7EB) vs surface | 1.24 | 14.4 (glare) | 114 sites, see UX-016 |
| All other token pairs (ink-900/700/500 on surface, brand on surface/tint-1/tint-2, on-fill/fill 5.64, danger 4.83, ErrorBanner, amber-700) | pass | pass | — |
- Severity: MEDIUM (amber-600 on the waitlist timer and penalty status is information users act on) / LOW (borders) · Launch: POST-LAUNCH · Confidence: High
- Fix: amber-600 → amber-700 (dark maps both to #FCD34D, same fix the client pass used for "Issue reported"); selected-card subtitle → `text-ink-700`; input border → a new `--ink-400`-class token ≥3:1 (e.g. #8A99AD light / #64748B dark) — add the token rather than reuse the undefined `ink-400` name silently.

### UX-013 · Touch targets: the audit's bar was 24 px, not 44 px
- The 2026-09-14 passes measured "every target ≥24px" (WCAG 2.5.8 AA minimum). Apple HIG / Material and this brief ask for 44/48 px. Heuristic scan (`ux/targets.py`) estimates ~128 non-admin `<button>`s below 24 px by class alone (text-xs links with no padding — the audit fixed many with `py-2 -my-2`, which the heuristic can't see, so treat as upper bound) and ~20 more at 24–43 px. Clear sub-44 examples on money/booking controls: cash Accept/Unpaid `h-9` 36 px (`PendingCashPayments.tsx:99-112`), cash package/membership Paid/Not paid `h-10` 40 px (`coach/Packages.tsx:182-191`, `gym/Packages.tsx:92-97`, `gym/Memberships.tsx:209-214`), reschedule Approve/Reject text-xs no padding (`RescheduleWidget.tsx:103,129,132`), penalty "Appeal" (`PenaltyChargesList.tsx:137-143`), promo clear ✕ (`PromoCodeField.tsx:63`), notification Clear all / Mark read / dismiss ✕ (`NotificationBell.tsx:81,87,113`), `Button` default `h-12` is fine.
- Severity: LOW-MEDIUM · Launch: POST-LAUNCH (PRE-LAUNCH for the adjacent destructive/confirm pairs in UX-001) · Confidence: Medium (live measurement needed)
- Fix: MASTER.md rule "interactive ≥44×44 px (hit area may extend with padding/negative margin)"; re-run the harness with the 44 threshold.

### UX-014 · Promo-code "clear" is an unlabelled 16 px icon button on the payment screens
- Evidence: `components/PromoCodeField.tsx:63-65` (`<button onClick={handleClear}><X/></button>` — no `aria-label`, no `type`, no padding); used on ConfirmBooking, ClassPay, GymDetail purchase (screens excluded from the harness). · Severity: LOW · Fix: `aria-label={t('common.remove')}`, `type="button"`, `p-3 -m-3`.

### UX-015 · Clickable `<div>`s
- `gym/Positions.tsx:228` (expand a position: `div onClick`, no role/tabIndex/key handler — keyboard and switch-access users cannot open applications); `admin/QrCodes.tsx:316` (admin). · Severity: LOW · Fix: make the header a `<button aria-expanded>`.

### UX-016 · 335 uses of colour classes that generate no CSS (hierarchy lost; dark-mode glare borders)
- `tailwind.config.js:26-32` defines only ink-900/700/500/300/100 (comment there admits it). Verified in `dist/assets/index-*.css`: `text-ink-400`, `text-ink-600`, `border-ink-200`, `bg-ink-50` are **not generated**. Uses: `text-ink-400` ×117, `border-ink-200` ×114, `text-ink-600` ×86, `bg-ink-50` ×17, `text-ink-200` ×1.
  - `text-ink-400/600` inherit body `--ink-900`, so timestamps, "Inactive", hints, `ConfirmModal` body (`ConfirmModal.tsx:46`) render as primary text — hierarchy lost, not a contrast failure. (HANDOFF §0.0 admin pass quotes `text-ink-400` at 2.56:1; that cannot be the class's own colour — the finding there was measured against something else.)
  - `border-ink-200` falls to Tailwind preflight `#E5E7EB` in **both** themes: near-invisible in light (1.24:1), a bright white-grey outline on the `#0F172A` dark surface (14.4:1) on dropdowns, search fields, promo input, choice cards (`DropdownSelect.tsx:36`, `ListFilters.tsx:38,124`, `PromoCodeField.tsx:77`, `ConfirmBooking.tsx:286,364,447,462`; 52 files).
  - `bg-ink-50` = transparent (e.g. `CardPaymentScreen.tsx:70`, the "Visa via Paymob" card).
- Severity: MEDIUM (dark-mode consistency across ~50 screens) · Launch: POST-LAUNCH · Confidence: High
- Fix: either define `ink-50/200/400/600` tokens in both themes (then re-measure contrast) or codemod to the defined five (`border-ink-200`→`border-ink-100/300`, `text-ink-400/600`→`text-ink-500/700`). Add a lint (grep in `npm test`) that fails on undefined ink shades.

### UX-017 · Toasts: errors vanish after 3 s and are announced politely
- `components/Toast.tsx:30` (`AUTO_DISMISS_MS = 3000` for all variants), `:55-56` single `role="status" aria-live="polite"` region. Backend refusal sentences (UX-009) are often 15+ words; 3 s is below reading time and WCAG 2.2.1 expects adjustable timing for important messages. · Severity: LOW · Fix: errors 8 s or until dismissed; errors in an `role="alert"` region.

### UX-018 · Small a11y copy/semantics gaps
- `Fields.tsx:27` sr-only " (required)" is hard-coded English (Arabic screen reader users hear English). `ConfirmModal`/`Dialog` name the dialog but do not `aria-describedby` the message (`Dialog.tsx:86-92`, `ConfirmModal.tsx:45-46`), so the consequence text is not announced with the alert. · Severity: LOW.

---

## E. i18n / RTL

Verified holding: key parity (script 0 missing), 0 `t()` keys missing from en; Arabic plural forms; **physical CSS is clean** — no `ml-/mr-/pl-/pr-/text-left/right/left-N/right-N/space-x` in non-admin classNames (only a centring `left-1/2 -translate-x-1/2` toast at `client/CoachDetail.tsx:303`, direction-neutral); chevrons use `rtl-mirror`/`ltr:rotate-180` (variants verified present in built CSS); `lang`/`dir` switch verified; Arabic digits policy (`ar-EG-u-nu-latn`) intact in `lib/format.ts`.

### UX-019 · ~45 hard-coded English strings still render on bilingual (client/coach/gym) screens
The harness's "Latin text in Arabic mode" check only saw what its accounts' data rendered; these are state-dependent (toasts, empty queues, pending states, error modals). Verified line by line:
| File:line | Text |
|---|---|
| `lib/blockingErrors.ts:22-27` | the whole "Unpaid cancellation fee" modal (title, message, "Pay the fee") — shown on ConfirmBooking, GymDetail, ClassPay |
| `components/PendingCashPayments.tsx:72-73, 78-80, 91` | cash-queue empty state, instructions, `EGP {amount}` |
| `components/RescheduleWidget.tsx:110-111, 118, 124-125` | proposal status, "New time proposed:", price-difference sentences |
| `hooks/usePostSessionPrompt.ts:227, 247, 292, 328, 376, 399, 410, 413, 425, 428` | 10 toasts ("Session completed", "Rating submitted", "Issue reported", "Could not submit issue.", …) |
| `hooks/useGymClassPrompt.ts:57, 73, 76`; `hooks/useMyRatings.ts:76` | toasts |
| `client/ConfirmBooking.tsx:333` | "Looking up price…" |
| `client/ClassPay.tsx:164` | `Covered by "{tier}"` |
| `client/CoachDetail.tsx:502` | `{n} year(s)` experience |
| `client/CoachDetail.tsx:650-651` | minimum-notice sentence |
| `client/CoachDetail.tsx:547` | "View →" |
| `client/MyMemberships.tsx:106-107` | cash-membership instruction |
| `client/MyBookings.tsx:422`, `:567` | "Loading…", "View gym profile →" |
| `client/Credit.tsx:126-127` | redeem explanation |
| `client/Perks.tsx:70, 127, 131` | toast, "claimed", "pts" |
| `client/GymDetail.tsx:403-408`, `client/GymTour.tsx:83`, `coach/GymDetail.tsx:88, 94`, `gym/Tour.tsx:73, 78` | 360° tour card / hints (feature blocked on R2, but the copy ships) |
| `client/Explore.tsx:265, 404`; `client/Health.tsx:604`; `gym/Packages.tsx:207` | placeholders "e.g. Alexandria", "e.g. Squats", "10-Session Strength Bundle" (the Job-board "e.g. Alexandria" was fixed on 09-14; these two in Explore were not) |
| `coach/Availability.tsx:149, 422`; `gym/Classes.tsx:169` | "Start time must be after…", "Cancellation closed — within Nh…" |
| `coach/Packages.tsx:160-161` | affiliated-coach notice |
| `coach/BookingWorkoutPlan.tsx:226`; `coach/Invitations.tsx:83` | "Create one →", "View gym profile →" |
| `gym/Memberships.tsx:194`; `gym/Packages.tsx:89`; `gym/PendingAssignments.tsx:99` | cash empty state; "· with … · in cash"; "Currently defaults to … sessions" |
| `components/CardPaymentScreen.tsx:64` | "EGP" literal on the pay screen total |
| `api/client.ts:82, 113, 134, 137` | 401 / generic failure messages |
| `components/Fields.tsx:27` | sr-only "(required)" |
- Severity: MEDIUM · Priority: P2 · Launch: PRE-LAUNCH for the money/booking rows (fee modal, cash queue, reschedule, pay total, price lookup); POST-LAUNCH for the rest · Confidence: High
- Fix: keys in en + ar; extend `check-i18n.mjs` with a JSX-text/`showToast('literal')` detector outside `pages/admin` (the regex in `ux/jsxtext.py` is a starting point, ~80 raw hits → ~45 real).

### UX-020 · Money formatted outside `fmt.egp` on 6 bilingual screens
- `client/MyPackages.tsx:25-26`, `client/MyMemberships.tsx:21-22`, `components/CoachBookingsList.tsx:14-15` (gym view of a coach's sessions), `components/CardPaymentScreen.tsx:64`, `components/RescheduleWidget.tsx:124-125`, `components/PendingCashPayments.tsx:91` build `EGP 250.00` by hand; in Arabic the same screen then shows both `EGP 250.00` and `250.00 ج.م` (CardPaymentScreen total vs its own Pay button `:81`). · Severity: LOW-MEDIUM · Fix: `fmt.egp`.

### UX-021 · Signed-out screens cannot be put into Arabic
- `i18n/index.ts:31-48`: detection order `['localStorage']` only (deliberate — "a phone set to Arabic still opens FitLink in English and the user opts in from their profile screen"); `LanguageToggle` is rendered only on client/coach/gym Profile (`client/Profile.tsx:218`, `coach/Profile.tsx:783`, `gym/Profile.tsx:573`). Welcome, Login, Forgot/Reset password and the three sign-up forms have no language control, so a new Arabic-only user must sign up in English.
- Severity: MEDIUM · Launch: PRE-LAUNCH — **Product Owner decision** (flag, not silently changed) · Confidence: High
- Fix: a compact `LanguageToggle` in the Welcome/auth header; optionally seed from `navigator.language` on first run only.

### UX-022 · Text arrows "→" not mirrored in RTL
- `client/CoachDetail.tsx:429, 547`, `coach/MyBookings.tsx:364, 382`, `coach/BookingWorkoutPlan.tsx:226`, `coach/Invitations.tsx:83`, `client/MyBookings.tsx:567` append a literal → outside `t()`, so it points backwards in Arabic (the locale files handle arrows correctly inside strings). · Severity: LOW · Fix: move into the keys or use `ChevronRight` with `rtl-mirror`.

---

## F. Light/dark and hard-coded colour

Verified: no `dark:` utilities anywhere (0) — dark mode is entirely token-driven, which is the intended design; red/amber scales are var-backed; hard-coded teal hex is gone from components. Non-token colours outside the undefined-ink problem (UX-016) are few:

### UX-023 · Non-token colours that do not follow the theme
- `pages/qr/ScanClientQr.tsx:51` VALID result `border-emerald-200 !bg-emerald-50 text-emerald-700` — a pale-green slab on the dark scanner screen (contrast 5.21:1, readable; visually off-theme). Admin `QrCodes.tsx:40,124,199,328` same (admin). `QrPassCard.tsx:105` `bg-white` behind the QR is deliberate (scanner needs dark-on-light) — not a defect. `bg-black/40–70` scrims are structural (owner). Other stray: `bg-teal-400`, `bg-teal-600`, `text-teal-300`, `text-teal-700/70` (1 each), `bg-red-400`, `bg-amber-400`, `border-red-400` (Fields error border).
- Severity: LOW · Launch: POST-LAUNCH · Fix: add `--color-success-*` tokens (both themes) next to red/amber and use them for VALID/ACTIVE.

---

## G. Performance (UI side)

### UX-024 · Entry bundle and fonts
- Entry chunk 598 KB / 182 KB gzip (HANDOFF recorded 566 KB on 09-12 — +32 KB since); both locale JSONs (en 114 KB + ar 150 KB raw) ship to every user (known, left by choice). Two render-blocking Google Fonts stylesheets in `index.html:27-35` — **Noto Sans Arabic is fetched for English users too** — plus a duplicate Inter `@import` after `@tailwind` in `src/index.css:5` (dropped in the build; dead code). No `preconnect` to `fonts.gstatic.com` with `crossorigin`. For the planned store build (Capacitor) the fonts come from the network on every cold start; self-host.
- Lists: no pagination anywhere (backend §0.2a item 11 still open) and no virtualisation; `Explore.tsx:195` pulls 200 upcoming classes to derive "has classes"; `GymDetail.tsx:127-141` fires ~9 parallel requests on open. Fine at current data volumes; will not be at launch scale.
- Severity: LOW · Launch: POST-LAUNCH · Fix: self-host fonts with `unicode-range`, load Arabic face only for `lang=ar`; lazy-load the inactive locale after first paint; paginate list endpoints.

---

## H. Journeys vs requirements baseline (screen level)

Screens present (router `src/router/index.tsx`, 89 screens + 4 redirects): client sign-up → Explore (coaches/gyms tabs, name search, city, rating, specialty, package-type, online-only filters, "Recommended" rail) → Coach/Gym detail → BookSlot → ConfirmBooking → Pay → Booking confirmed → My Passes (QR) → My Bookings (rate, report, reschedule, cancel) → Health / Diet / Grocery / My Runs / Steps → Perks / Referrals / Credit / Reports / Waitlist. Coach: Home, Scan, Availability, Bookings, Classes, Clients (+browse-clients introductions), Plans/Templates/Diet/Grocery, Packages, Hiring (jobs + invites), Earnings (+waiting payouts, PDF), Penalty pay, Profile (certs, portfolio). Gym: Home, Scan, Classes, Coaches (roster/hiring/sessions), Browse coaches, Memberships, Packages, Pending assignments, Revenue, Attendance, Tour, Penalty pay, Profile.

### UX-025 · Discovery gaps against the baseline (flag for Product Owner)
| Baseline asks for | Source shows | Note |
|---|---|---|
| Map showing gyms and independent coaches; "nearby" | No map view; no distance sort. `latitude/longitude` exist on a type (`types/index.ts:294-295`) and gym registration, but no screen reads them. GymDetail has a Google Maps link only | Missing screen |
| 360° gym tours | Screens exist; blocked on R2; client gym areas refused by OwnershipGuard (owner-deferred 2026-09-14), so the tour card never shows for clients | Known, blocked |
| Promo codes from gyms and coaches | Only `/admin/promo-codes` creates codes (`promoCodesApi.create` used only in `admin/PromoCodes.tsx`) | Missing for coach/gym, or baseline "where implemented" |
| Classes across gyms / weekly class discovery | No dedicated screen; only the "has classes" filter on the gyms tab and per-gym timetables | Partial |
| Recommendations by city + goals | "Recommended" rail on Explore coaches tab (`Explore.tsx:241-245`, `coachesApi.recommend`) | Present |
| Notifications for coach/gym | Toasts from polling; the bell exists on client Home only (UX_RULES rule 10) — coach/gym have no inbox to re-read a missed toast | Gap |
- Severity: MEDIUM (map, notifications inbox) / INFO (rest) · Launch: Product Owner decision · Confidence: High (absence verified by grep)

### UX-026 · Unsaved-changes guard gaps
- The guard (`hooks/useUnsavedChangesGuard.tsx`) covers 10 screens. Forms with real typed content but no guard: client Health workout log (multi-exercise, `client/Health.tsx`), client own Diet/Grocery editors (`client/Diet.tsx`, `client/Grocery.tsx`), coach private session notes (`coach/ClientDetail.tsx`), working hours (`components/WorkingHoursEditor.tsx` via `coach/Availability.tsx`), create forms in `coach/Packages.tsx`, `gym/Classes.tsx`, `gym/Memberships.tsx`, `gym/Packages.tsx`, `gym/Positions.tsx`, penalty appeal (`components/PenaltyChargesList.tsx`), rating/report text (`PostSessionPrompt`, `ClassRatingPopup`, `CardRating`).
- Severity: LOW · Launch: POST-LAUNCH.

### UX-027 · Pay screen opened without its navigation state
- `client/Pay.tsx:56-60, 81-99`: `/client/pay/pending|class|penalty` reached by refresh-after-state-loss or deep link has no `pendingState`; the screen renders "EGP 0.00" and Pay does nothing (no branch matches, no message). · Severity: LOW · Fix: if `isPending && !pendingState`, show an ErrorBanner with a link back to the flow.

---

## I. Design-system documents

### UX-028 · MASTER.md / UX_RULES.md are out of step with the code
- `design-system/fitlink/MASTER.md` still carries the generated orange/green palette, Lora + Raleway, `.btn-primary #22C55E`, dark `.card #1F2937`, and a checklist demanding 768/1024/1440 layouts — all overridden by its own top table but not removed, so a new contributor reads contradictions. "Destructive `#EF4444` red-500" is listed, while the actual destructive fill is `--color-danger-fill #DC2626` and red-500 text is 3.76:1. Theme override says "Light shell" although dark mode is an owner-kept feature.
- `UX_RULES.md` has no rule for: confirmation of destructive/irreversible actions, double-submit/idempotency, network timeout/offline, touch-target size, i18n of every string incl. toasts, token-only colours. Its "77 enrichment catches" figure is stale (UX-010).
- Proposed extensions (same file, not a parallel system): 11 Confirm irreversible actions (ConfirmModal, destructive tone, state the consequence and amount); 12 Money writes are idempotent and disabled in flight; 13 Every request has a timeout and a translated offline/timeout message; 14 Targets ≥44 px; 15 No literal user-facing strings outside `pages/admin` (enforced by script); 16 Only defined tokens (enforced by script); 17 A failed load never renders an empty state.
- Severity: LOW · Launch: POST-LAUNCH.

### UX-029 · Repo hygiene (INFO)
- Empty stray directory literally named `src/{api,types,context,components,layouts,router}` (created 2026-06-25 by an unexpanded brace, untracked since empty); untracked `scripts/__pycache__/`. · Severity: INFO.

---

## Needs live verification (could not be checked statically)
1. UX-002 end-to-end: what the stubbed card path actually records when the UI showed 0 (backend + signed-in client).
2. Real touch-target sizes (UX-013) — the class heuristic cannot see `py-2 -my-2` hit-area extensions; re-run `tools/ui-audit-harness.js` at a 44 px threshold.
3. Screen-reader behaviour (VoiceOver iOS / TalkBack) on ConfirmBooking, Pay, Scanner, Dialogs; Arabic TTS of mixed strings.
4. Contrast/labels on the five money screens the harness excluded (Pay, ClassPay, PackagePay, ConfirmBooking, BookingConfirmed) — needs a stubbed navigation state.
5. Timeout/offline behaviour on a throttled mobile network (UX-007); session-expiry mid-form (UX-008).
6. Dark-mode appearance of `border-ink-200` glare (UX-016) — screenshot confirmation.
7. Arabic truncation of long strings in fixed-width pills/chips at 320 px for state-dependent copy not rendered during the 09-14 passes.
8. Native (Capacitor) behaviour: safe areas, back gesture, fonts offline — no native build exists yet.

## Summary — counts by severity
| Severity | Count | IDs |
|---|---|---|
| CRITICAL | 0 | — |
| HIGH | 2 | UX-001, UX-002 |
| MEDIUM | 14 | UX-003, UX-004, UX-005 (cert delete), UX-007, UX-009, UX-010, UX-011, UX-012, UX-016, UX-019, UX-021, UX-025, UX-006 (low-med), UX-020 (low-med) |
| LOW | 12 | UX-008, UX-013, UX-014, UX-015, UX-017, UX-018, UX-022, UX-023, UX-024, UX-026, UX-027, UX-028 |
| INFO | 1 | UX-029 |

Launch criticality: BLOCKER 0 · PRE-LAUNCH 11 (UX-001, 002, 003 partial, 004, 007, 009*, 010 partial, 011, 019 partial, 021*, 025*) — * = Product Owner decision · POST-LAUNCH the rest.
