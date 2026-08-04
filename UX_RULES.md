# FitLink UI/UX Rules

The binding UI/UX rules for the FitLink frontend, plus an audit of how the
current code measures against each one (verified 2026-08-03 against branch
`frontend`, 150 files under `src/`).

Status key: ✅ pass · ⚠️ partial · ❌ fail

---

## 1. Loading feedback must match the expected wait

*(New — from the uploaded reference.)*

Pick the indicator by how long the operation is expected to take. The point is
that a spinner shown for 300ms reads as a flicker/bug, and a bare spinner still
turning at 8 seconds reads as a hang.

| Expected duration | What to show |
| --- | --- |
| under 1 second | **Nothing.** No spinner — let it land. |
| 2–5 seconds | **Plain spinner** (or skeleton, per rule 2). |
| 5–6 seconds | **Spinner with static text** — "Loading your bookings…" |
| up to 10 seconds | **Spinner with changing text** — messages that advance as work progresses. |
| over 10 seconds | Out of scope for a spinner. Use determinate progress, or run it in the background and notify on completion. |

Corollaries:
- The 1–2 second band is the judgement zone: prefer no spinner if the call is
  usually sub-second and only occasionally slower, otherwise show one.
- Never show a spinner for under ~300ms even if the call *sometimes* takes
  longer — delay the spinner's appearance instead of the response.
- Changing text must reflect real stages, not fake reassurance.

**Audit: ✅ done.** `Spinner` now takes `delayMs`, `label`, `messages` (advancing,
holding on the last), plus `size`/`tone`/`inline`. The two remaining spinners in
the app are the auth gates (`ProtectedRoute`, `auth/Welcome`), which now run
`delayMs={300}` with a caption — a fast session restore flashes nothing at all.

---

## 2. Skeleton screens for pages

Full page loads render the page's own shape (cards, rows, header) in grey, not a
centred spinner. Applies to any route-level load.

**Audit: ✅ done.** `src/components/Skeleton.tsx` provides `Skeleton`,
`SkeletonText`, `SkeletonCard`, `SkeletonList`, `SkeletonStats`, `SkeletonPage`.
All 57 page-level spinner gates are converted: list pages to `SkeletonList`,
dashboards to `SkeletonStats`, and every converted gate keeps its `TopHeader`
(and back button) mounted through the load.

---

## 3. Inline spinners for small actions over 1 second

A button, row, or card action that takes over a second shows its spinner *in
place* — in the button, next to the row — never by blanking the page. The
control stays visible and disabled.

**Audit: ✅ done.** `Spinner` gained `inline`, and `Button` gained `loading` — a
ring inside the control (white on a filled button), auto-disabled, `aria-busy`.
Rolled out to all 44 in-flight buttons. Three keep `disabled` without a spinner
on purpose: a modal's ghost *Cancel* (a spinner there reads as cancelling being
the thing in progress) and two secondary actions whose primary sibling already
carries one.

---

## 4. Clear error messages for every user error

Every failure a user can cause or notice gets a specific, human message —
what went wrong and what to do. No silent failures, no raw status codes, no
`alert()`.

**Audit: ✅ done.**
- Good: `ApiError` carries the backend's own `message` through
  (`src/api/client.ts`), and `ErrorBanner` is used in 47 places — it now also
  takes `onRetry`.
- **Fixed:** all 21 pages whose *primary* load had no rejection handler at all
  (`api().then(setX).finally(…)` — an unhandled rejection rendering as "you have
  nothing here") now surface the backend message with a working Try again.
- **Left as-is on purpose:** the 77 `.catch(() => {})` sites are enrichment
  fetches — coach names for a list, a filter's specialty options, portfolio
  photos. Failing those quietly *is* the graceful degradation rule 9 asks for.
- The last `alert()` is gone — the certificate-preview fallback in
  `admin/Coaches.tsx` now uses an error toast. No `alert()` remains in `src/`.

---

## 5. Registration cannot be submitted incomplete

Required fields are visibly marked, invalid/empty required fields are
highlighted, and the submit button stays grey and disabled until every required
field is filled. Never rely on the browser's native validation bubble.

**Audit: ✅ done.** `Fields.tsx` marks required fields with an asterisk (plus an
`sr-only` "(required)"), takes a per-field `error` that turns the control red and
announces via `role="alert"`, and `PasswordField` matches. `lib/form.ts` provides
`allFilled()`, and all three registration forms gate on it — the submit button
stays `ink-300`/`not-allowed` until every required field is filled, so the native
validation bubble is never reached.

RegisterCoach's gate also covers its branching gym question (affiliated yes/no,
then a specific gym or a typed-in name). Its post-submit guards were kept as a
backstop, since a disabled submit button doesn't stop every browser from
submitting on Enter from inside a field.

---

## 6. Blocking errors that can't be fixed on this page get a modal with a jump-to-fix button

If the user cannot continue until something is fixed *elsewhere*, show a modal
that names the problem and carries a button routing straight to where it's
fixed. Not a passive red line under a dead button.

**Audit: ✅ done.** `ErrorModal` takes `fix={{ label, to }}` and is wired to the
one error that genuinely qualifies: the US-22b guard blocking booking and class
registration while a late-cancellation fee is unpaid. That fee is settled on My
Credit, so the modal routes there. Detected in `src/lib/blockingErrors.ts`
(HTTP 409 + message prefix, since the API has no error codes) on all three
paths — `ConfirmBooking`, `GymDetail` class registration, and `ClassPay`.

Note: **insufficient credit is not this case.** The Credit page has no top-up
flow — a client's credit only accrues from refunds — so a "Top up" button would
be a lie. The real fix is a different payment method, which lives on the same
page, so it stays inline (rule 7) and now offers "Pay by card instead".

---

## 7. Errors fixable on the current page are placed inline

Same-page errors appear next to the field or control that caused them, not only
as a page-level banner.

**Audit: ✅ done.** `Fields.tsx` now has a per-field `error` slot, so a message
can sit on the control that caused it rather than only in a page-top banner that
scrolls out of view on a long form. The insufficient-credit case is the model:
the message sits in the payment section and carries its own way out ("Pay by
card instead"). Page-level `ErrorBanner`s remain where the failure really is
page-level — a load that failed — and those now carry Try again.

---

## 8. Empty states carry an action button that fills the page

An empty list is an invitation, not a dead end: icon, one line of explanation,
and a primary button that does the thing that would populate it.

**Audit: ✅ done.** `EmptyState` takes `action={{ label, to?, onClick? }}`.
27 of the 56 call sites now carry one, in three shapes: a route ("Find a
coach"), a filter reset ("Clear filters" on every search-result empty), and an
on-page jump — `CollapsibleSection` gained controlled `open`/`onOpenChange` so
"No packages yet" can open the create form above it and scroll to it, and
`focusField()` focuses an always-visible create form.

The other 29 are deliberately left terminal: admin moderation queues ("No
flagged reviews") and inbound-only lists ("No invitations yet") have no action
the viewer can take, and inventing one would be worse than the dead end.

---

## 9. Independent data loads degrade gracefully

When a page pulls from several endpoints, render each section as its data
arrives. One slow or failing call must never blank the whole page.

**Audit: ✅ done for every separable page.** `useSection` (`src/lib/useSection.ts`)
+ `<SectionBody>` give each region of a page its own request, loading state,
error and retry. Converted: `client/Health` (three regions — the weight chart no
longer waits on a per-booking workout fan-out), `client/CoachDetail` (eight
endpoints → six regions), `gym/CoachDetail`, `coach/ClientDetail`,
`coach/Clients`, `coach/Home`, `coach/Availability`, `gym/Sessions`,
`client/Credit`, `client/Perks`, `coach/Earnings`, and `client/MyBookings`
(one chain per tab, so the default Sessions tab no longer waits on class
registrations and their disputes).

Down from 27 gating `Promise.all`s to 6, and each survivor is genuinely coupled
— both values feed one derived thing, so splitting would buy nothing:
`coach/Profile` and `gym/Profile` (a form whose fields need the lookup list and
the saved values together), `coach/BookingWorkoutPlan` (the plan populates the
booking's form), `client/ConfirmBooking` (a membership filter needing the coach),
and `client/GymTour` (title and panorama are one view).

---

## 10. Every in-app action gets a short, clear success state

Confirm the action landed — a toast, an inline confirmation, or navigation to a
result screen. Short (under ~5 words where possible), specific, auto-dismissing.

**Audit: ✅ done.** `ToastProvider` + `useToast()`
live at the App level, above the router, so a toast survives the navigation that
follows many actions. All **10** hand-rolled copies are gone (the original audit
said five — that grep was truncated). Copy was shortened in passing
("Session marked as completed" → "Session completed"), and failures now use the
`error` variant instead of a green success box.

Live notifications also land here: `NotificationsContext` polls the inbox and
toasts new arrivals with the `info` variant, which gives coaches, gyms and admins
a notification surface they never had — the bell only ever existed on client Home.

Every mutation now confirms: ~60 call sites across 28 pages gained a short
success toast — profile edits, admin approve/reject across coaches, gyms, users,
reviews and both appeal queues, package/tier/position/perk/promo creation,
certificate and panorama uploads, waitlist confirmations, working hours. Booking
and class payment are the deliberate exceptions: they navigate to a confirmation
screen, which is a stronger success state than a toast.

---

## Summary

| # | Rule | Before | Now |
| --- | --- | --- | --- |
| 1 | Loading indicator matches expected duration | ❌ | ✅ |
| 2 | Skeleton screens for pages | ❌ | ✅ |
| 3 | Inline spinners for small actions >1s | ⚠️ | ✅ |
| 4 | Clear error message for every user error | ⚠️ | ✅ |
| 5 | Registration blocked until complete, submit greyed | ❌ | ✅ |
| 6 | Modal + jump-to-fix for cross-page blocking errors | ❌ | ✅ |
| 7 | Inline placement for same-page errors | ⚠️ | ✅ |
| 8 | Empty states carry an action button | ❌ | ✅ where an action exists |
| 9 | Independent loads degrade gracefully | ❌ | ✅ 27 gating fan-outs → 6 coupled ones |
| 10 | Short clear success state for every action | ⚠️ | ✅ |

### What is left

All ten rules pass. Worth keeping in view as the app grows:

- **New pages must opt in.** Nothing enforces these rules mechanically — a new
  page can still open with a bare `Promise.all` behind one spinner. `useSection`,
  `SectionBody`, `allFilled` and `useToast` are the defaults to reach for.
- **The 77 enrichment `.catch(() => {})` sites stay silent by design** (rule 4).
  If one of those ever becomes load-bearing, it needs promoting to a section.
- **`lib/blockingErrors.ts` matches on a message prefix** because the API has no
  error codes. If the backend ever gains them, that is the place to switch.
